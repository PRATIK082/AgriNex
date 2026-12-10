"""Protocol manifest construction and validation tests."""

from __future__ import annotations

import json
from pathlib import Path

import jsonschema
import pytest

from agrinex_soil.manifest import (
    ManifestValidationError,
    build_manifest,
    sha256_file,
    validate_manifest,
    validate_manifest_file,
    verify_artifact,
    write_manifest,
)

PROTOCOL_SCHEMAS = Path(__file__).resolve().parents[3] / "protocol" / "schemas"


def _manifest(artifact, **overrides):
    payload = dict(
        model_id="synthetic-oc-v1",
        model_version="0.1.0",
        target={
            "parameter_id": "soil_organic_carbon",
            "unit": "synthetic_%_dry_weight",
            "basis": "synthetic_linear_mixture",
        },
        preprocessing=["raw_18_band_reflectance"],
        algorithm="nipals_pls1",
        datasets=[
            {
                "name": "SYNTHETIC-AS7265X-LINEAR",
                "license": "LicenseRef-Synthetic-NotARealDataset",
                "version": "synthetic-v1",
            }
        ],
        simulation="as7265x_response_v1(noise_sd=0)",
        n_samples=120,
        split="grouped_by_site_or_dataset",
        metrics={"r2": 0.5, "rmse": 0.2, "bias": 0.0, "rpd": 1.9, "n_test": 40},
        domain={"method": "mahalanobis", "threshold": 3.1, "coverage_train": 0.95},
        coefficients="model.npz",
        artifact_path=artifact,
        limitations=["SYNTHETIC pipeline-validation data only."],
    )
    payload.update(overrides)
    return build_manifest(**payload)


def test_manifest_validates_against_frozen_protocol_schema(tmp_path) -> None:
    artifact = tmp_path / "model.npz"
    artifact.write_bytes(b"not-a-real-model")
    manifest = _manifest(artifact)
    schema_path = PROTOCOL_SCHEMAS / "model-manifest.json"
    schema = json.loads(schema_path.read_text(encoding="utf-8"))

    jsonschema.Draft202012Validator(
        schema, format_checker=jsonschema.FormatChecker()
    ).validate(manifest)
    validate_manifest(manifest, schema_path=schema_path)
    assert manifest["sensor"]["channels"] == 18
    assert manifest["sensor"]["wavelengths_nm"][0] == 410
    assert manifest["sensor"]["wavelengths_nm"][-1] == 940
    assert manifest["artifacts"]["sha256"] == sha256_file(artifact)
    assert manifest["training"]["datasets"][0]["license"].startswith("LicenseRef-Synthetic")

    manifest_path = write_manifest(
        manifest, tmp_path / "manifest.json", schema_path=schema_path
    )
    loaded = validate_manifest_file(
        manifest_path, schema_path=schema_path, verify_artifact_file=True
    )
    assert loaded["model_id"] == "synthetic-oc-v1"


def test_manifest_rejects_missing_limitations_and_bad_metrics(tmp_path) -> None:
    artifact = tmp_path / "model.npz"
    artifact.write_bytes(b"x")
    with pytest.raises(ValueError, match="limitation"):
        _manifest(artifact, limitations=[])
    with pytest.raises(ValueError, match="unsupported metric"):
        _manifest(
            artifact,
            metrics={"r2": 0.5, "rmse": 0.2, "bias": 0.0, "mae": 0.1, "n_test": 40},
        )
    with pytest.raises(ValueError, match="r2"):
        _manifest(
            artifact,
            metrics={"r2": 1.2, "rmse": 0.2, "bias": 0.0, "n_test": 40},
        )
    with pytest.raises(ValueError, match="model_id"):
        _manifest(artifact, model_id="BAD ID")


def test_manifest_rejects_missing_dataset_licence(tmp_path) -> None:
    artifact = tmp_path / "model.npz"
    artifact.write_bytes(b"x")
    with pytest.raises(ValueError, match="license"):
        _manifest(
            artifact,
            datasets=[{"name": "OSSL", "license": "", "version": "1"}],
        )


def test_artifact_hash_mismatch_is_detected(tmp_path) -> None:
    artifact = tmp_path / "model.npz"
    artifact.write_bytes(b"original")
    manifest = _manifest(artifact)
    artifact.write_bytes(b"tampered")
    with pytest.raises(ManifestValidationError, match="SHA-256 mismatch"):
        verify_artifact(manifest, tmp_path)


def test_schema_rejects_wrong_sensor_wavelengths(tmp_path) -> None:
    artifact = tmp_path / "model.npz"
    artifact.write_bytes(b"x")
    manifest = _manifest(artifact)
    manifest["sensor"]["wavelengths_nm"] = list(range(18))
    with pytest.raises(ManifestValidationError, match="wavelengths_nm"):
        validate_manifest(manifest, schema_path=PROTOCOL_SCHEMAS / "model-manifest.json")
