"""Contract tests: shared vectors MUST validate against the published schemas."""

from __future__ import annotations

import json
from pathlib import Path

import pytest
from jsonschema import Draft202012Validator, ValidationError

ROOT = Path(__file__).resolve().parents[1]
SCHEMAS = ROOT / "schemas"
VECTORS = ROOT / "vectors"


def load(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def validator(name: str) -> Draft202012Validator:
    schema = load(SCHEMAS / name)
    Draft202012Validator.check_schema(schema)
    return Draft202012Validator(schema)


@pytest.mark.parametrize(
    "vector,schema",
    [
        ("device.json", "device.json"),
        ("sample-scan.json", "scan.json"),
        ("scan-request.json", "scan-request.json"),
    ],
)
def test_vector_matches_schema(vector: str, schema: str) -> None:
    validator(schema).validate(load(VECTORS / vector))


def test_scan_has_eighteen_ordered_channels() -> None:
    scan = load(VECTORS / "sample-scan.json")
    channels = scan["channels"]
    assert len(channels) == 18
    wavelengths = [c["wavelength_nm"] for c in channels]
    assert wavelengths == sorted(wavelengths)
    assert wavelengths[0] == 410
    assert wavelengths[-1] == 940


def test_estimated_parameter_requires_model_and_uncertainty() -> None:
    schema = validator("parameter-record.json")
    base = {
        "record_id": "rec-0001",
        "sample_id": "sample-0001",
        "parameter_id": "soil_organic_carbon",
        "display_name": "Soil organic carbon",
        "category": "chemical_macro",
        "unit": "g/kg",
        "basis": "dry soil",
        "state": "estimated",
        "evidence_class": "estimated",
        "value": 12.4,
        "uncertainty": {"type": "sd", "sd": 3.1},
        "model_id": "soc-plsr-v1",
        "method": "vis_nir_plsr",
        "domain_status": "in_domain",
        "created_at_utc": "2026-12-10T10:00:00Z",
    }
    schema.validate(base)
    for missing in ("model_id", "uncertainty", "domain_status"):
        broken = dict(base)
        broken.pop(missing)
        with pytest.raises(ValidationError):
            schema.validate(broken)


def test_not_measured_parameter_must_be_null() -> None:
    schema = validator("parameter-record.json")
    record = {
        "record_id": "rec-0002",
        "sample_id": "sample-0001",
        "parameter_id": "soil_available_phosphorus",
        "display_name": "Available phosphorus",
        "category": "chemical_macro",
        "unit": "mg/kg",
        "basis": "dry soil",
        "state": "not_measured",
        "evidence_class": "not_measured",
        "value": None,
        "method": "none",
        "reason": "no validated 18-band model",
        "created_at_utc": "2026-12-10T10:00:00Z",
    }
    schema.validate(record)
    bad = dict(record, value=0)
    with pytest.raises(ValidationError):
        schema.validate(bad)


def test_error_codes_are_documented() -> None:
    schema = validator("error.json")
    schema.validate({"code": "NOT_READY", "message": "warm-up in progress"})
    with pytest.raises(ValidationError):
        schema.validate({"code": "SOMETHING_ELSE", "message": "x"})
