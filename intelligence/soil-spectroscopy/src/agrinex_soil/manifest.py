"""Protocol-compliant model manifests with artifact hash verification.

The manifest is the contract between the research package and the Android
inference/report path: ``protocol/schemas/model-manifest.json``.  This module
does not invent a parallel schema.  It builds, validates and verifies manifests
against that frozen contract.
"""

from __future__ import annotations

import hashlib
import json
import os
import re
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Mapping, Sequence

from .channels import CHANNEL_CENTERS_NM

MANIFEST_VERSION = "1.0.0"
_SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
_ALLOWED_DOMAIN_METHODS = {"mahalanobis", "pca_knn", "pls_leverage", "range"}
_ALLOWED_METRIC_KEYS = {"r2", "rmse", "bias", "rpd", "n_test"}
_MISSING_MARKERS = {"", "unknown", "none", "n/a", "na", "null", "?"}


class ManifestValidationError(ValueError):
    """Raised when a model manifest does not satisfy the frozen schema."""

    def __init__(self, errors: Sequence[str]) -> None:
        self.errors = list(errors)
        super().__init__(
            "model manifest is invalid:\n- " + "\n- ".join(self.errors)
        )


def _utc_now() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def default_schema_path() -> Path:
    """Locate ``protocol/schemas/model-manifest.json`` in a source checkout.

    ``AGRINEX_MODEL_MANIFEST_SCHEMA`` overrides the location, which is required
    when the package is installed outside the repository.  The schema is not
    duplicated inside the Python package because the protocol contract is the
    single source of truth.
    """
    override = os.environ.get("AGRINEX_MODEL_MANIFEST_SCHEMA")
    if override:
        return Path(override)
    repo_root = Path(__file__).resolve().parents[4]
    return repo_root / "protocol" / "schemas" / "model-manifest.json"


def load_schema(schema_path: str | Path | None = None) -> dict[str, Any]:
    """Load the frozen model-manifest JSON Schema."""
    path = Path(schema_path) if schema_path is not None else default_schema_path()
    if not path.is_file():
        raise FileNotFoundError(
            f"model manifest schema not found at {path}. Pass schema_path=... "
            "or set AGRINEX_MODEL_MANIFEST_SCHEMA."
        )
    return json.loads(path.read_text(encoding="utf-8"))


def sha256_file(path: str | Path) -> str:
    """Return the lowercase SHA-256 hex digest of a file."""
    file_path = Path(path)
    if not file_path.is_file():
        raise FileNotFoundError(f"artifact not found: {file_path}")
    digest = hashlib.sha256()
    with file_path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def sha256_bytes(data: bytes) -> str:
    """Return the lowercase SHA-256 hex digest of bytes."""
    return hashlib.sha256(data).hexdigest()


def _require_text(value: Any, *, name: str) -> str:
    if not isinstance(value, str):
        raise ValueError(f"{name} must be a string")
    text = value.strip()
    if text.lower() in _MISSING_MARKERS:
        raise ValueError(f"{name} must not be empty or a placeholder")
    return text


def _finite_number(value: Any, *, name: str) -> float:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise ValueError(f"{name} must be a number")
    number = float(value)
    if not (number == number) or number in (float("inf"), float("-inf")):
        raise ValueError(f"{name} must be finite")
    return number


def _normalise_datasets(datasets: Sequence[Mapping[str, Any]]) -> list[dict[str, str]]:
    if not datasets:
        raise ValueError("at least one training dataset is required")
    normalised: list[dict[str, str]] = []
    for index, dataset in enumerate(datasets):
        if not isinstance(dataset, Mapping):
            raise ValueError(f"training.datasets[{index}] must be an object")
        entry = {
            "name": _require_text(dataset.get("name"), name=f"datasets[{index}].name"),
            "license": _require_text(
                dataset.get("license"), name=f"datasets[{index}].license"
            ),
            "version": _require_text(
                dataset.get("version"), name=f"datasets[{index}].version"
            ),
        }
        url = dataset.get("url")
        if url is not None:
            entry["url"] = _require_text(url, name=f"datasets[{index}].url")
        normalised.append(entry)
    return normalised


def _normalise_metrics(metrics: Mapping[str, Any]) -> dict[str, Any]:
    unknown = set(metrics) - _ALLOWED_METRIC_KEYS
    if unknown:
        raise ValueError(
            "unsupported metric keys for the frozen manifest: "
            + ", ".join(sorted(unknown))
        )
    for required in ("r2", "rmse", "bias", "n_test"):
        if required not in metrics:
            raise ValueError(f"metrics.{required} is required")
    r2 = _finite_number(metrics["r2"], name="metrics.r2")
    if r2 > 1.0:
        raise ValueError("metrics.r2 must be <= 1")
    rmse = _finite_number(metrics["rmse"], name="metrics.rmse")
    if rmse < 0:
        raise ValueError("metrics.rmse must be >= 0")
    bias = _finite_number(metrics["bias"], name="metrics.bias")
    n_test = metrics["n_test"]
    if isinstance(n_test, bool) or int(n_test) != n_test or int(n_test) < 1:
        raise ValueError("metrics.n_test must be a positive integer")
    rpd_value = metrics.get("rpd")
    rpd = None if rpd_value is None else _finite_number(rpd_value, name="metrics.rpd")
    return {
        "r2": float(r2),
        "rmse": float(rmse),
        "bias": float(bias),
        "rpd": rpd,
        "n_test": int(n_test),
    }


def _normalise_domain(domain: Mapping[str, Any]) -> dict[str, Any]:
    method = _require_text(domain.get("method"), name="domain.method")
    if method not in _ALLOWED_DOMAIN_METHODS:
        raise ValueError(
            f"domain.method must be one of {sorted(_ALLOWED_DOMAIN_METHODS)}"
        )
    threshold = _finite_number(domain.get("threshold"), name="domain.threshold")
    if threshold < 0:
        raise ValueError("domain.threshold must be >= 0")
    result: dict[str, Any] = {"method": method, "threshold": float(threshold)}
    if "coverage_train" in domain and domain["coverage_train"] is not None:
        coverage = _finite_number(
            domain["coverage_train"], name="domain.coverage_train"
        )
        if not 0.0 <= coverage <= 1.0:
            raise ValueError("domain.coverage_train must be in [0, 1]")
        result["coverage_train"] = float(coverage)
    return result


def build_manifest(
    *,
    model_id: str,
    model_version: str,
    target: Mapping[str, Any],
    preprocessing: Sequence[str],
    algorithm: str,
    datasets: Sequence[Mapping[str, Any]],
    simulation: str,
    n_samples: int,
    split: str,
    metrics: Mapping[str, Any],
    domain: Mapping[str, Any],
    coefficients: str,
    limitations: Sequence[str],
    artifact_sha256: str | None = None,
    artifact_path: str | Path | None = None,
    created_at_utc: str | None = None,
) -> dict[str, Any]:
    """Build a manifest that conforms to the frozen protocol schema.

    Supply either ``artifact_sha256`` or ``artifact_path`` (or both; if both,
    they must agree).  The function does not compute metrics and does not fill
    missing evaluations: callers must pass measured/held-out values or plainly
    label synthetic values as synthetic.
    """
    model_id = _require_text(model_id, name="model_id")
    if not re.fullmatch(r"[a-z0-9][a-z0-9-]{2,63}", model_id):
        raise ValueError(
            "model_id must match ^[a-z0-9][a-z0-9-]{2,63}$ "
            "(lowercase letters, digits, hyphens)"
        )
    model_version = _require_text(model_version, name="model_version")

    target_clean = {
        "parameter_id": _require_text(
            target.get("parameter_id"), name="target.parameter_id"
        ),
        "unit": _require_text(target.get("unit"), name="target.unit"),
        "basis": _require_text(target.get("basis"), name="target.basis"),
    }

    steps: list[str] = []
    for index, step in enumerate(preprocessing):
        steps.append(_require_text(step, name=f"preprocessing[{index}]"))
    if not steps:
        raise ValueError("at least one preprocessing step is required")

    algorithm = _require_text(algorithm, name="algorithm")
    dataset_entries = _normalise_datasets(datasets)
    simulation = _require_text(simulation, name="training.simulation")
    if isinstance(n_samples, bool) or int(n_samples) != n_samples or int(n_samples) < 20:
        raise ValueError("training.n_samples must be an integer >= 20")
    split = _require_text(split, name="training.split")

    metric_values = _normalise_metrics(metrics)
    domain_values = _normalise_domain(domain)
    coefficients = _require_text(coefficients, name="artifacts.coefficients")

    if artifact_sha256 is not None:
        artifact_sha256 = _require_text(
            artifact_sha256, name="artifacts.sha256"
        ).lower()
        if not _SHA256_RE.fullmatch(artifact_sha256):
            raise ValueError("artifacts.sha256 must be 64 lowercase hex characters")
    if artifact_path is not None:
        computed = sha256_file(artifact_path)
        if artifact_sha256 is not None and computed != artifact_sha256:
            raise ValueError(
                "artifacts.sha256 does not match the supplied artifact file"
            )
        artifact_sha256 = computed
    if artifact_sha256 is None:
        raise ValueError("provide artifact_path or artifact_sha256")

    limitation_values: list[str] = []
    for index, limitation in enumerate(limitations):
        limitation_values.append(
            _require_text(limitation, name=f"limitations[{index}]")
        )
    if not limitation_values:
        raise ValueError("at least one limitation is required")

    manifest: dict[str, Any] = {
        "manifest_version": MANIFEST_VERSION,
        "model_id": model_id,
        "model_version": model_version,
        "target": target_clean,
        "sensor": {
            "model": "AS7265x",
            "channels": len(CHANNEL_CENTERS_NM),
            "wavelengths_nm": [int(v) for v in CHANNEL_CENTERS_NM],
        },
        "preprocessing": steps,
        "algorithm": algorithm,
        "training": {
            "datasets": dataset_entries,
            "simulation": simulation,
            "n_samples": int(n_samples),
            "split": split,
        },
        "metrics": metric_values,
        "domain": domain_values,
        "artifacts": {
            "coefficients": coefficients,
            "sha256": artifact_sha256,
        },
        "limitations": limitation_values,
        "created_at_utc": _utc_now() if created_at_utc is None else created_at_utc,
    }
    validate_manifest(manifest)
    return manifest


def _schema_errors(manifest: Mapping[str, Any], schema: Mapping[str, Any]) -> list[str]:
    try:
        from jsonschema import Draft202012Validator, FormatChecker
        from jsonschema.exceptions import best_match
    except ImportError as exc:  # pragma: no cover - dependency is declared
        raise RuntimeError(
            "jsonschema is required to validate model manifests"
        ) from exc

    validator = Draft202012Validator(schema, format_checker=FormatChecker())
    errors = sorted(
        validator.iter_errors(manifest),
        key=lambda error: (list(error.absolute_path), error.message),
    )
    if not errors:
        return []
    best = best_match(errors)
    messages = []
    for error in errors:
        location = "/".join(str(part) for part in error.absolute_path) or "<root>"
        messages.append(f"{location}: {error.message}")
    if best is not None:
        messages.insert(
            0,
            "first failure at "
            + ("/".join(str(part) for part in best.absolute_path) or "<root>"),
        )
    return messages


def validate_manifest(
    manifest: Mapping[str, Any],
    schema_path: str | Path | None = None,
) -> None:
    """Validate a manifest against the frozen protocol schema.

    Raises :class:`ManifestValidationError` with all schema failures.  Artifact
    file verification is separate (:func:`verify_artifact`) because a manifest
    is often validated before its coefficient file is copied.
    """
    schema = load_schema(schema_path)
    errors = _schema_errors(manifest, schema)
    if errors:
        raise ManifestValidationError(errors)

    # Contract-critical invariants that the JSON Schema cannot express.
    sensor = manifest.get("sensor", {})
    wavelengths = sensor.get("wavelengths_nm", [])
    if list(wavelengths) != [int(v) for v in CHANNEL_CENTERS_NM]:
        raise ManifestValidationError(
            [
                "sensor/wavelengths_nm: must equal the frozen AS7265x "
                f"channel centres {list(CHANNEL_CENTERS_NM)}"
            ]
        )
    artifacts = manifest.get("artifacts", {})
    digest = artifacts.get("sha256", "")
    if not isinstance(digest, str) or not _SHA256_RE.fullmatch(digest):
        raise ManifestValidationError(
            ["artifacts/sha256: must be 64 lowercase hex characters"]
        )


def is_valid_manifest(
    manifest: Mapping[str, Any],
    schema_path: str | Path | None = None,
) -> bool:
    try:
        validate_manifest(manifest, schema_path=schema_path)
        return True
    except (ManifestValidationError, FileNotFoundError, ValueError):
        return False


def verify_artifact(
    manifest: Mapping[str, Any],
    base_dir: str | Path,
) -> Path:
    """Verify the coefficient artifact hash referenced by a manifest."""
    artifacts = manifest.get("artifacts", {})
    coefficients = artifacts.get("coefficients")
    expected = artifacts.get("sha256")
    if not isinstance(coefficients, str) or not coefficients:
        raise ManifestValidationError(["artifacts/coefficients is missing"])
    if not isinstance(expected, str) or not _SHA256_RE.fullmatch(expected):
        raise ManifestValidationError(["artifacts/sha256 is malformed"])
    path = Path(base_dir) / coefficients
    if not path.is_file():
        raise ManifestValidationError(
            [f"artifact file not found: {path}"]
        )
    actual = sha256_file(path)
    if actual != expected:
        raise ManifestValidationError(
            [
                f"artifact SHA-256 mismatch for {path.name}: "
                f"manifest={expected}, actual={actual}"
            ]
        )
    return path


def write_manifest(
    manifest: Mapping[str, Any],
    path: str | Path,
    *,
    schema_path: str | Path | None = None,
    verify_artifact_file: bool = False,
) -> Path:
    """Validate and atomically write a manifest as deterministic JSON."""
    validate_manifest(manifest, schema_path=schema_path)
    destination = Path(path)
    if verify_artifact_file:
        verify_artifact(manifest, destination.parent)
    destination.parent.mkdir(parents=True, exist_ok=True)
    payload = json.dumps(
        manifest,
        indent=2,
        sort_keys=True,
        ensure_ascii=False,
        allow_nan=False,
    ) + "\n"
    temporary = destination.with_name(destination.name + ".tmp")
    temporary.write_text(payload, encoding="utf-8", newline="\n")
    temporary.replace(destination)
    return destination


def read_manifest(path: str | Path) -> dict[str, Any]:
    """Read a manifest JSON object."""
    source = Path(path)
    data = json.loads(source.read_text(encoding="utf-8"))
    if not isinstance(data, dict):
        raise ValueError(f"manifest at {source} is not a JSON object")
    return data


def validate_manifest_file(
    path: str | Path,
    *,
    schema_path: str | Path | None = None,
    verify_artifact_file: bool = False,
) -> dict[str, Any]:
    """Read, validate and optionally hash-check a manifest file."""
    manifest = read_manifest(path)
    validate_manifest(manifest, schema_path=schema_path)
    if verify_artifact_file:
        verify_artifact(manifest, Path(path).parent)
    return manifest


__all__ = [
    "MANIFEST_VERSION",
    "ManifestValidationError",
    "build_manifest",
    "default_schema_path",
    "is_valid_manifest",
    "load_schema",
    "read_manifest",
    "sha256_bytes",
    "sha256_file",
    "validate_manifest",
    "validate_manifest_file",
    "verify_artifact",
    "write_manifest",
]
