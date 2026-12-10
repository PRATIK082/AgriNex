"""Loader for OSSL / ICRAF soil-spectroscopy CSV exports.

The loader is deliberately conservative:

* every target must resolve to an explicit unit and basis, otherwise loading
  fails with a message rather than guessing;
* every data set must carry a licence and version, because the constitution
  requires provenance before training;
* missing values are dropped transparently (and counted) or rejected, never
  imputed silently;
* wavelength and wavenumber axes are detected, converted and sorted, with the
  conversion recorded in metadata.

No OSSL data is bundled with this package.  Download instructions and licence
obligations are in ``README.md`` and ``docs/EXPERIMENT.md``.
"""

from __future__ import annotations

import csv
import hashlib
import json
import re
from dataclasses import dataclass, field
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Iterable, Mapping

import numpy as np

_PLACEHOLDERS = {"", "unknown", "none", "n/a", "na", "null", "?", "tbd"}
_MISSING_TOKENS = {"", "na", "nan", "null", "none", "n/a", "?"}
_NUMERIC_TOKEN_RE = re.compile(r"(?<!\d)(\d{2,5}(?:\.\d+)?)(?!\d)")
_HEADER_CLEAN_RE = re.compile(r"[^a-z0-9]+")
_INVALID_HEADER_CHARS = re.compile(r"[\x00-\x1f]")


class OSSLError(ValueError):
    """Base error for OSSL loading problems."""


class OSSLFormatError(OSSLError):
    """Raised when a CSV cannot be interpreted without scientific guessing."""


class OSSLMetadataError(OSSLError):
    """Raised when mandatory dataset provenance is missing."""


def _utc_now() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def _require_metadata_text(value: Any, *, name: str) -> str:
    if not isinstance(value, str):
        raise OSSLMetadataError(f"{name} is required and must be a string")
    text = value.strip()
    if text.lower() in _PLACEHOLDERS:
        raise OSSLMetadataError(
            f"{name} is required; refusing to load a data set without it"
        )
    return text


def _require_spec_text(value: Any, *, name: str) -> str:
    if not isinstance(value, str):
        raise OSSLFormatError(f"{name} must be a string")
    text = value.strip()
    if text.lower() in _PLACEHOLDERS:
        raise OSSLFormatError(
            f"{name} is missing; supply an explicit unit and basis"
        )
    return text


@dataclass(frozen=True)
class TargetSpec:
    """Unit, basis and reference method for one target property."""

    parameter_id: str
    unit: str
    basis: str
    reference_method: str | None = None
    label: str | None = None
    inferred: bool = False

    def __post_init__(self) -> None:
        _require_spec_text(self.parameter_id, name="target parameter_id")
        _require_spec_text(self.unit, name="target unit")
        _require_spec_text(self.basis, name="target basis")
        if self.reference_method is not None:
            _require_spec_text(self.reference_method, name="target reference_method")
        if self.label is not None:
            _require_spec_text(self.label, name="target label")

    def as_dict(self) -> dict[str, Any]:
        return {
            "parameter_id": self.parameter_id,
            "unit": self.unit,
            "basis": self.basis,
            "reference_method": self.reference_method,
            "label": self.label,
            "inferred": bool(self.inferred),
        }


#: Canonical targets with their standard OSSL/ICRAF reporting conventions.
KNOWN_TARGETS: dict[str, TargetSpec] = {
    "oc": TargetSpec(
        parameter_id="soil_organic_carbon",
        unit="%",
        basis="dry_weight",
        reference_method="dry combustion or Walkley-Black",
        label="Organic carbon",
    ),
    "clay": TargetSpec(
        parameter_id="clay",
        unit="%",
        basis="dry_weight",
        reference_method="sedimentation / hydrometer",
        label="Clay",
    ),
    "ph": TargetSpec(
        parameter_id="ph",
        unit="pH",
        basis="water_suspension_1:2.5",
        reference_method="electrode, 1:2.5 soil:water",
        label="pH (1:2.5 H2O)",
    ),
}

_ALIASES: dict[str, str] = {
    # organic carbon
    "oc": "oc",
    "oc_perc": "oc",
    "oc_pct": "oc",
    "oc_percent": "oc",
    "soc": "oc",
    "soc_perc": "oc",
    "soc_pct": "oc",
    "organic_carbon": "oc",
    "organic_carbon_perc": "oc",
    "organic_carbon_pct": "oc",
    "total_organic_carbon": "oc",
    "toc": "oc",
    # clay
    "clay": "clay",
    "clay_perc": "clay",
    "clay_pct": "clay",
    "clay_percent": "clay",
    "clay_content": "clay",
    # pH must not be guessed: water and CaCl2 bases differ.
    "ph_h2o": "ph",
    "ph_water": "ph",
    "phw": "ph",
    "ph_1_2_5": "ph",
    "ph_12_5": "ph",
    # Bare "ph" is only accepted when an explicit unit/basis spec is supplied;
    # the ambiguity check below enforces that condition.
    "ph": "ph",
}

_AMBIGUOUS_TARGETS: dict[str, str] = {
    "ph": (
        "column 'pH' does not state whether it is a water or CaCl2 "
        "suspension; pass target_specs={'ph': {...unit, basis...}} or use "
        "an explicit pH_H2O / pH_CaCl2 column with a declared basis"
    )
}

_ID_ALIASES: dict[str, tuple[str, ...]] = {
    "scan_id": ("scan_id", "sample_id", "scanid", "sampleid", "scan", "id"),
    "dataset": ("dataset", "dataset_name", "dataset_id", "dataset_code"),
    "group": ("group", "group_id", "site", "site_id", "site_name", "location"),
}


def _normalise_header(header: str) -> str:
    cleaned = _HEADER_CLEAN_RE.sub("_", header.strip().lower()).strip("_")
    return cleaned


def _parse_spectral_number(header: str) -> float | None:
    matches = _NUMERIC_TOKEN_RE.findall(header)
    candidates = [float(value) for value in matches if 200.0 <= float(value) <= 100000.0]
    if not candidates:
        return None
    return candidates[-1]


def _detect_spectral_unit(
    values: np.ndarray,
    *,
    descending: bool,
    header_hint: str,
) -> str:
    text = header_hint.lower()
    if "wavenumber" in text or "cm-1" in text or "cm^-1" in text or "wn" in text:
        return "wavenumber"
    if "wavelength" in text or "wl" in text:
        return "wavelength"
    low = float(np.min(values))
    high = float(np.max(values))
    if high > 5000.0:
        if descending:
            return "wavenumber"
        if low >= 2500.0:
            # Mid-infrared spectra exported in nanometres (2500-25000 nm).
            return "wavelength"
        return "wavenumber"
    if high > 2600.0 and low < 2000.0:
        return "wavenumber"
    if high <= 4100.0 and low < 2000.0 and descending:
        return "wavenumber"
    return "wavelength"


def _to_wavelengths_nm(
    values: np.ndarray,
    *,
    unit: str,
) -> np.ndarray:
    if unit == "wavelength":
        wavelengths = values.astype(float, copy=True)
    elif unit == "wavenumber":
        if np.any(values <= 0):
            raise OSSLFormatError("wavenumber values must be positive")
        wavelengths = 1.0e7 / values.astype(float)
    else:
        raise OSSLFormatError("spectral_unit must be 'wavelength' or 'wavenumber'")
    if not np.all(np.isfinite(wavelengths)) or np.any(wavelengths <= 0):
        raise OSSLFormatError("spectral axis produced non-positive wavelengths")
    return wavelengths


def _find_header(
    headers: list[str],
    normalised: dict[str, str],
    aliases: Iterable[str],
) -> str | None:
    for alias in aliases:
        for header in headers:
            if normalised[header] == alias:
                return header
    return None


def _normalise_target_specs(
    target_specs: Mapping[str, TargetSpec | Mapping[str, Any]] | None,
) -> dict[str, TargetSpec]:
    result: dict[str, TargetSpec] = {}
    if target_specs is None:
        return result
    for name, spec in target_specs.items():
        key = str(name).strip()
        if not key:
            raise OSSLFormatError("target_specs contains an empty target name")
        if isinstance(spec, TargetSpec):
            result[key] = spec
            continue
        if not isinstance(spec, Mapping):
            raise OSSLFormatError(
                f"target_specs[{key!r}] must be a TargetSpec or mapping"
            )
        unit = spec.get("unit")
        basis = spec.get("basis")
        if unit is None or basis is None:
            raise OSSLFormatError(
                f"target_specs[{key!r}] must declare both unit and basis; "
                "the loader will not infer them"
            )
        result[key] = TargetSpec(
            parameter_id=str(spec.get("parameter_id") or key),
            unit=str(unit),
            basis=str(basis),
            reference_method=(
                None
                if spec.get("reference_method") is None
                else str(spec.get("reference_method"))
            ),
            label=None if spec.get("label") is None else str(spec.get("label")),
            inferred=bool(spec.get("inferred", False)),
        )
    return result


def _lookup_spec(
    target_name: str,
    specs: Mapping[str, TargetSpec],
) -> TargetSpec | None:
    """Case-insensitive target-spec lookup with an unambiguous fallback."""
    if target_name in specs:
        return specs[target_name]
    matches = [key for key in specs if key.lower() == target_name.lower()]
    if len(matches) == 1:
        return specs[matches[0]]
    if len(matches) > 1:
        raise OSSLFormatError(
            f"target_specs has multiple case variants for {target_name!r}"
        )
    return None


@dataclass(frozen=True)
class DatasetMetadata:
    """Provenance and shape information captured at load time."""

    name: str
    licence: str
    version: str
    source_url: str | None
    retrieved_at_utc: str
    file_name: str
    file_sha256: str
    spectral_unit_input: str
    spectral_range_nm: tuple[float, float]
    n_spectral_columns: int
    target_specs: dict[str, dict[str, Any]]
    n_rows_read: int
    n_rows_loaded: int
    n_rows_dropped_missing: int
    generated_scan_ids: bool
    group_source: str
    warnings: tuple[str, ...] = ()

    def to_dict(self) -> dict[str, Any]:
        return {
            "name": self.name,
            "licence": self.licence,
            "version": self.version,
            "source_url": self.source_url,
            "retrieved_at_utc": self.retrieved_at_utc,
            "file_name": self.file_name,
            "file_sha256": self.file_sha256,
            "spectral_unit_input": self.spectral_unit_input,
            "spectral_range_nm": [
                float(self.spectral_range_nm[0]),
                float(self.spectral_range_nm[1]),
            ],
            "n_spectral_columns": int(self.n_spectral_columns),
            "target_specs": self.target_specs,
            "n_rows_read": int(self.n_rows_read),
            "n_rows_loaded": int(self.n_rows_loaded),
            "n_rows_dropped_missing": int(self.n_rows_dropped_missing),
            "generated_scan_ids": bool(self.generated_scan_ids),
            "group_source": self.group_source,
            "warnings": list(self.warnings),
        }


@dataclass
class OSSLData:
    """Loaded OSSL/ICRAF spectra, targets and provenance."""

    scan_ids: np.ndarray
    datasets: np.ndarray
    groups: np.ndarray
    wavelengths_nm: np.ndarray
    spectra: np.ndarray
    targets: dict[str, np.ndarray]
    target_specs: dict[str, TargetSpec]
    metadata: DatasetMetadata

    @property
    def n_samples(self) -> int:
        return int(self.spectra.shape[0])

    @property
    def n_wavelengths(self) -> int:
        return int(self.spectra.shape[1])

    def target(self, name: str) -> np.ndarray:
        try:
            return self.targets[name]
        except KeyError as exc:
            available = ", ".join(sorted(self.targets)) or "<none>"
            raise KeyError(f"unknown target {name!r}; available: {available}") from exc

    def target_spec(self, name: str) -> TargetSpec:
        try:
            return self.target_specs[name]
        except KeyError as exc:
            available = ", ".join(sorted(self.target_specs)) or "<none>"
            raise KeyError(
                f"no spec for target {name!r}; available: {available}"
            ) from exc

    def metadata_dict(self) -> dict[str, Any]:
        return self.metadata.to_dict()

    def write_metadata(self, path: str | Path) -> Path:
        destination = Path(path)
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_text(
            json.dumps(self.metadata.to_dict(), indent=2, sort_keys=True) + "\n",
            encoding="utf-8",
        )
        return destination


def load_ossl_csv(
    path: str | Path,
    *,
    licence: str,
    version: str,
    source_url: str | None = None,
    dataset_name: str | None = None,
    column_map: Mapping[str, str] | None = None,
    target_columns: Mapping[str, str] | None = None,
    target_specs: Mapping[str, TargetSpec | Mapping[str, Any]] | None = None,
    spectral_prefix: str | None = None,
    spectral_unit: str = "auto",
    wavelength_range_nm: tuple[float, float] | None = None,
    drop_missing: bool = True,
    strict_spectra: bool = True,
    spectra_bounds: tuple[float, float] = (-0.05, 1.5),
    strict_scan_ids: bool = True,
    max_rows: int | None = None,
    delimiter: str = ",",
    encoding: str = "utf-8-sig",
    require_targets: bool = False,
) -> OSSLData:
    """Load an OSSL/ICRAF-style CSV export.

    Parameters
    ----------
    path:
        CSV file.  The file is hashed for provenance; it is not copied.
    licence, version:
        Mandatory dataset provenance.  Empty or placeholder values fail.
    source_url:
        Optional but recorded when provided (for example the Zenodo record).
    dataset_name:
        Defaults to the file stem.
    column_map:
        Canonical-to-source overrides for ``scan_id``, ``dataset``, ``group``
        and ``target:<name>``.
    target_columns:
        Explicit target-name-to-source-column mapping.
    target_specs:
        Unit/basis overrides.  Required for columns whose unit or basis cannot
        be resolved from the known OSSL conventions.  A plain ``pH`` column is
        always ambiguous and requires this.
    spectral_prefix:
        Optional prefix that spectral headers must share before the numeric
        wavelength token is parsed.
    spectral_unit:
        ``"auto"``, ``"wavelength"`` (nm) or ``"wavenumber"`` (cm^-1).
    wavelength_range_nm:
        Optional inclusive filter after conversion to nm.
    drop_missing:
        Drop rows with missing/non-numeric targets or spectra.  Counts are
        recorded.  When false, the loader raises instead.
    strict_spectra:
        Reject spectra outside ``spectra_bounds`` instead of only warning.
    spectra_bounds:
        Plausibility bounds for fractional reflectance.
    strict_scan_ids:
        Reject duplicate scan IDs when a scan-id column exists.
    max_rows:
        Optional limit for tests or previews; recorded as truncation warning.
    require_targets:
        Fail when no chemistry target column is detected.
    """
    source = Path(path)
    if not source.is_file():
        raise OSSLFormatError(f"CSV file not found: {source}")
    licence = _require_metadata_text(licence, name="licence")
    version = _require_metadata_text(version, name="version")
    name = dataset_name.strip() if dataset_name else source.stem
    if not name or name.lower() in _PLACEHOLDERS:
        raise OSSLMetadataError("dataset_name must not be empty")
    if source_url is not None and source_url.strip().lower() in _PLACEHOLDERS:
        source_url = None
    if spectral_unit not in {"auto", "wavelength", "wavenumber"}:
        raise OSSLFormatError(
            "spectral_unit must be 'auto', 'wavelength' or 'wavenumber'"
        )
    if max_rows is not None and (int(max_rows) != max_rows or max_rows < 1):
        raise OSSLFormatError("max_rows must be a positive integer or None")
    if drop_missing not in (True, False):
        raise OSSLFormatError("drop_missing must be a boolean")
    if strict_spectra:
        low_bound, high_bound = spectra_bounds
        if not np.isfinite(low_bound) or not np.isfinite(high_bound) or low_bound >= high_bound:
            raise OSSLFormatError("spectra_bounds must be a finite (low, high) pair")
    if wavelength_range_nm is not None:
        low_wl, high_wl = wavelength_range_nm
        if not np.isfinite(low_wl) or not np.isfinite(high_wl) or low_wl >= high_wl:
            raise OSSLFormatError("wavelength_range_nm must be a finite (low, high) pair")

    digest = hashlib.sha256()
    with source.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    file_sha256 = digest.hexdigest()

    with source.open("r", encoding=encoding, newline="") as handle:
        reader = csv.DictReader(handle, delimiter=delimiter)
        headers = list(reader.fieldnames or [])
        if not headers:
            raise OSSLFormatError("CSV has no header row")
        if any(header is None for header in headers):
            raise OSSLFormatError("CSV header contains an empty name")
        if len(set(headers)) != len(headers):
            raise OSSLFormatError("CSV header contains duplicate column names")
        if any(_INVALID_HEADER_CHARS.search(header) for header in headers):
            raise OSSLFormatError("CSV header contains control characters")

        normalised = {header: _normalise_header(header) for header in headers}
        header_set = set(headers)
        used: set[str] = set()
        warnings: list[str] = []

        # -------------------------------------------------- id/dataset/group
        mapped: dict[str, str] = {}
        if column_map:
            for canonical, header in column_map.items():
                if canonical not in {"scan_id", "dataset", "group"} and not canonical.startswith(
                    "target:"
                ):
                    raise OSSLFormatError(
                        f"unsupported column_map key {canonical!r}; use scan_id, "
                        "dataset, group or target:<name>"
                    )
                if header not in header_set:
                    raise OSSLFormatError(
                        f"column_map[{canonical!r}] references missing column {header!r}"
                    )
                if canonical in mapped and mapped[canonical] != header:
                    raise OSSLFormatError(
                        f"column_map maps {canonical!r} twice to different columns"
                    )
                mapped[canonical] = header
                used.add(header)

        id_columns: dict[str, str | None] = {}
        for canonical, aliases in _ID_ALIASES.items():
            if canonical in mapped:
                id_columns[canonical] = mapped[canonical]
            else:
                id_columns[canonical] = _find_header(headers, normalised, aliases)
                if id_columns[canonical] is not None:
                    used.add(id_columns[canonical])

        # ---------------------------------------------------------- targets
        override_specs = _normalise_target_specs(target_specs)
        explicit_targets: dict[str, str] = {}
        for canonical, header in mapped.items():
            if canonical.startswith("target:"):
                target_name = canonical.split(":", 1)[1].strip()
                if not target_name:
                    raise OSSLFormatError("empty target name in column_map")
                if header not in header_set:
                    raise OSSLFormatError(
                        f"target {target_name!r} references missing column {header!r}"
                    )
                explicit_targets[target_name] = header
        if target_columns:
            for target_name, header in target_columns.items():
                target_name = str(target_name).strip()
                if not target_name:
                    raise OSSLFormatError("target_columns contains an empty target name")
                if header not in header_set:
                    raise OSSLFormatError(
                        f"target_columns[{target_name!r}] references missing "
                        f"column {header!r}"
                    )
                if target_name in explicit_targets and explicit_targets[target_name] != header:
                    raise OSSLFormatError(
                        f"target {target_name!r} maps to conflicting columns"
                    )
                explicit_targets[target_name] = header
                used.add(header)

        auto_targets: dict[str, str] = {}
        if not explicit_targets:
            alias_to_target = {alias: target for alias, target in _ALIASES.items()}
            for header in headers:
                if header in used:
                    continue
                key = normalised[header]
                if key in _AMBIGUOUS_TARGETS and key not in auto_targets:
                    if _lookup_spec(key, override_specs) is None:
                        raise OSSLFormatError(_AMBIGUOUS_TARGETS[key])
                target_name = alias_to_target.get(key)
                if target_name is None:
                    continue
                if target_name in auto_targets:
                    raise OSSLFormatError(
                        f"columns {auto_targets[target_name]!r} and {header!r} both "
                        f"map to target {target_name!r}; choose one with target_columns"
                    )
                auto_targets[target_name] = header
                used.add(header)
            target_map = auto_targets
        else:
            target_map = explicit_targets
            used.update(explicit_targets.values())

        if require_targets and not target_map:
            raise OSSLFormatError("no target chemistry columns were detected")

        resolved_specs: dict[str, TargetSpec] = {}
        for target_name, header in target_map.items():
            source_key = normalised[header]
            override = _lookup_spec(target_name, override_specs)
            if source_key == "ph" and override is None:
                raise OSSLFormatError(_AMBIGUOUS_TARGETS["ph"])
            if override is not None:
                resolved_specs[target_name] = override
            elif target_name in KNOWN_TARGETS:
                resolved_specs[target_name] = KNOWN_TARGETS[target_name]
            else:
                raise OSSLFormatError(
                    f"target {target_name!r} has no unit/basis declaration; "
                    "pass target_specs with unit and basis"
                )
        used_spec_names = {name.lower() for name in target_map}
        unused_specs = sorted(
            name for name in override_specs if name.lower() not in used_spec_names
        )
        if unused_specs:
            warnings.append(
                "target_specs supplied for unused targets: " + ", ".join(unused_specs)
            )

        # --------------------------------------------------------- spectra
        spectral_candidates: list[str] = []
        for header in headers:
            if header in used:
                continue
            candidate = header
            if spectral_prefix is not None:
                if not header.startswith(spectral_prefix):
                    continue
                candidate = header[len(spectral_prefix) :]
            if _parse_spectral_number(candidate) is None:
                continue
            spectral_candidates.append(header)
        if len(spectral_candidates) < 2:
            raise OSSLFormatError(
                "fewer than two spectral columns detected; supply wavelength- or "
                "wavenumber-named columns (for example '350' or 'scan_visnir.350_ref')"
            )

        original_values = np.array(
            [_parse_spectral_number(
                header[len(spectral_prefix) :] if spectral_prefix else header
            ) for header in spectral_candidates],
            dtype=float,
        )
        if not np.all(np.isfinite(original_values)):
            raise OSSLFormatError("could not parse every spectral column label")
        descending = bool(original_values.size > 1 and original_values[0] > original_values[-1])
        header_hint = " ".join(spectral_candidates[:3])
        detected_unit = (
            _detect_spectral_unit(
                original_values, descending=descending, header_hint=header_hint
            )
            if spectral_unit == "auto"
            else spectral_unit
        )
        wavelengths_nm = _to_wavelengths_nm(original_values, unit=detected_unit)
        order = np.argsort(wavelengths_nm, kind="stable")
        spectral_headers = [spectral_candidates[i] for i in order]
        wavelengths_nm = wavelengths_nm[order]
        if wavelengths_nm.size > 1 and np.any(np.diff(wavelengths_nm) <= 1e-9):
            raise OSSLFormatError(
                "spectral axis contains duplicate wavelengths after conversion"
            )
        if wavelength_range_nm is not None:
            low_wl, high_wl = wavelength_range_nm
            mask = (wavelengths_nm >= low_wl) & (wavelengths_nm <= high_wl)
            if mask.sum() < 2:
                raise OSSLFormatError(
                    "wavelength_range_nm leaves fewer than two spectral columns"
                )
            wavelengths_nm = wavelengths_nm[mask]
            spectral_headers = [header for header, keep in zip(spectral_headers, mask) if keep]
        if np.any((wavelengths_nm < 200.0) | (wavelengths_nm > 100000.0)):
            raise OSSLFormatError(
                "spectral axis is outside the supported 200-100000 nm range"
            )

        # ------------------------------------------------------------ rows
        scan_ids: list[str] = []
        dataset_values: list[str] = []
        group_values: list[str] = []
        target_values: dict[str, list[float]] = {name: [] for name in target_map}
        spectra_rows: list[list[float]] = []
        n_rows_read = 0
        n_dropped = 0
        truncated = False
        spectra_low = float(spectra_bounds[0])
        spectra_high = float(spectra_bounds[1])
        out_of_bounds_seen = False

        for row_number, row in enumerate(reader, start=2):
            if max_rows is not None and n_rows_read >= int(max_rows):
                truncated = True
                break
            n_rows_read += 1

            def cell(header: str) -> str:
                value = row.get(header)
                return "" if value is None else str(value).strip()

            def parse_number(header: str, *, purpose: str) -> float | None:
                token = cell(header)
                if token.lower() in _MISSING_TOKENS:
                    if drop_missing:
                        return None
                    raise OSSLFormatError(
                        f"row {row_number}: missing {purpose} in column {header!r}"
                    )
                try:
                    value = float(token)
                except ValueError as exc:
                    if drop_missing:
                        return None
                    raise OSSLFormatError(
                        f"row {row_number}: non-numeric {purpose} in column "
                        f"{header!r}: {token!r}"
                    ) from exc
                if not np.isfinite(value):
                    if drop_missing:
                        return None
                    raise OSSLFormatError(
                        f"row {row_number}: non-finite {purpose} in column {header!r}"
                    )
                return value

            parsed_targets: dict[str, float] = {}
            missing = False
            for target_name, header in target_map.items():
                value = parse_number(header, purpose=f"target {target_name!r}")
                if value is None:
                    missing = True
                    break
                parsed_targets[target_name] = value
            if missing:
                n_dropped += 1
                continue

            spectrum: list[float] = []
            for header in spectral_headers:
                value = parse_number(header, purpose="spectral value")
                if value is None:
                    missing = True
                    break
                spectrum.append(value)
            if missing:
                n_dropped += 1
                continue

            if strict_spectra:
                outside = [v for v in spectrum if v < spectra_low or v > spectra_high]
                if outside:
                    sample = ", ".join(f"{v:g}" for v in outside[:3])
                    raise OSSLFormatError(
                        f"row {row_number}: reflectance outside [{spectra_low:g}, "
                        f"{spectra_high:g}] (examples: {sample}); check whether "
                        "values are 0-100 instead of 0-1 or set strict_spectra=False"
                    )
            elif any(v < spectra_low or v > spectra_high for v in spectrum):
                out_of_bounds_seen = True

            scan_header = id_columns["scan_id"]
            if scan_header is not None:
                scan_id = cell(scan_header)
                if not scan_id:
                    if drop_missing:
                        n_dropped += 1
                        continue
                    raise OSSLFormatError(f"row {row_number}: empty scan_id")
            else:
                scan_id = f"row-{n_rows_read - 1:06d}"
            dataset_header = id_columns["dataset"]
            dataset_value = (
                cell(dataset_header) if dataset_header is not None else name
            )
            group_header = id_columns["group"]
            group_value = (
                cell(group_header)
                if group_header is not None
                else (dataset_value or name)
            )

            scan_ids.append(scan_id)
            dataset_values.append(dataset_value or name)
            group_values.append(group_value or dataset_value or name)
            for target_name, value in parsed_targets.items():
                target_values[target_name].append(value)
            spectra_rows.append(spectrum)

        if truncated:
            warnings.append(f"row reading stopped at max_rows={max_rows}")
        if out_of_bounds_seen:
            warnings.append(
                f"some spectra fall outside [{spectra_low:g}, {spectra_high:g}]; "
                "strict_spectra was disabled"
            )

    if not spectra_rows:
        raise OSSLFormatError("no usable data rows were loaded")
    if strict_scan_ids and id_columns["scan_id"] is not None:
        if len(set(scan_ids)) != len(scan_ids):
            raise OSSLFormatError(
                "duplicate scan_id values detected; scan IDs must be unique"
            )
    if id_columns["scan_id"] is None:
        warnings.append("no scan_id column found; generated row-###### identifiers")

    spectral_array = np.asarray(spectra_rows, dtype=float)
    target_arrays = {
        target_name: np.asarray(values, dtype=float)
        for target_name, values in target_values.items()
    }
    metadata = DatasetMetadata(
        name=name,
        licence=licence,
        version=version,
        source_url=None if source_url is None else source_url.strip(),
        retrieved_at_utc=_utc_now(),
        file_name=source.name,
        file_sha256=file_sha256,
        spectral_unit_input=detected_unit,
        spectral_range_nm=(float(wavelengths_nm[0]), float(wavelengths_nm[-1])),
        n_spectral_columns=int(wavelengths_nm.size),
        target_specs={
            target_name: spec.as_dict()
            for target_name, spec in resolved_specs.items()
        },
        n_rows_read=int(n_rows_read),
        n_rows_loaded=int(spectral_array.shape[0]),
        n_rows_dropped_missing=int(n_dropped),
        generated_scan_ids=id_columns["scan_id"] is None,
        group_source=(
            "group_column"
            if id_columns["group"] is not None
            else ("dataset_column" if id_columns["dataset"] is not None else "dataset_name")
        ),
        warnings=tuple(warnings),
    )
    return OSSLData(
        scan_ids=np.asarray(scan_ids, dtype=object),
        datasets=np.asarray(dataset_values, dtype=object),
        groups=np.asarray(group_values, dtype=object),
        wavelengths_nm=np.asarray(wavelengths_nm, dtype=float),
        spectra=spectral_array,
        targets=target_arrays,
        target_specs=resolved_specs,
        metadata=metadata,
    )


#: Convenience aliases.  ICRAF exports and OSSL CSV exports share this loader.
load_ossl = load_ossl_csv
load_icraf_csv = load_ossl_csv


__all__ = [
    "DatasetMetadata",
    "KNOWN_TARGETS",
    "OSSLError",
    "OSSLData",
    "OSSLFormatError",
    "OSSLMetadataError",
    "TargetSpec",
    "load_icraf_csv",
    "load_ossl",
    "load_ossl_csv",
]
