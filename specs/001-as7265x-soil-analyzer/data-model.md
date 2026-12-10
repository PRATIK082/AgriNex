# Data Model: AS7265x Wi-Fi Soil Analyser

**Version**: 1.0.0 (frozen) | **Date**: 2026-12-10

All timestamps are ISO-8601 UTC strings on the phone side and monotonic
milliseconds on the device side. All quantities carry an explicit unit. No value
is ever represented as `0` to mean "missing".

## Core Enumerations

```text
EvidenceClass  = measured | estimated | lab | derived | not_measured
Validity       = valid | invalid | saturated | low_signal | out_of_range |
                 stale | not_fitted | not_ready | out_of_domain | reference_invalid
ScanMode       = dark | white | sample
ScanState      = idle | dark | white | sample | qc | complete | aborted | error
Illumination   = white | uv | ir
ParameterCategory = sample | instrument | chemical_macro | chemical_micro |
                    chemical_other | physical | hydrological | biological |
                    water | contaminant | interpretation
```

## Device

```json
{
  "device_id": "AGX-SOIL-8F3A21",
  "hardware_revision": "EVT-1",
  "firmware_version": "0.1.0",
  "sensor": {"model": "AS7265x", "channels": 18, "wavelengths_nm": [410, 435, 460, 485, 510, 535, 560, 585, 610, 645, 680, 705, 730, 760, 810, 860, 900, 940]},
  "capabilities": {"illumination": ["white", "uv", "ir"], "softap": true, "mdns": "agrinex-soil.local", "max_replicates": 5},
  "calibration_revision": 3,
  "uptime_ms": 128400
}
```

## Reference (dark or white)

```json
{
  "reference_id": "ref-0007",
  "kind": "white",
  "captured_at_monotonic_ms": 128000,
  "integration_ms": 27.8,
  "gain": 16,
  "led_currents_ma": {"white": 50, "uv": 0, "ir": 0},
  "temperatures_c": [31.2, 30.9, 31.5],
  "raw_counts": [41211, 41890, "...18 values"],
  "validity": "valid",
  "checksum": "sha256:..."
}
```

## Scan

Immutable once `state = complete`.

```json
{
  "scan_id": "scan-01HQ...",
  "device_id": "AGX-SOIL-8F3A21",
  "sequence": 42,
  "mode": "sample",
  "state": "complete",
  "created_at_monotonic_ms": 129000,
  "received_at_utc": "2026-12-10T09:14:22Z",
  "integration_ms": 27.8,
  "gain": 16,
  "led_currents_ma": {"white": 50, "uv": 0, "ir": 0},
  "temperatures_c": [31.4, 31.0, 31.6],
  "replicates": 3,
  "dark_reference_id": "ref-0006",
  "white_reference_id": "ref-0007",
  "channels": [
    {"wavelength_nm": 410, "raw_counts": [1201, 1188, 1195], "calibrated": [0.41, 0.40, 0.41], "reflectance": [0.112, 0.110, 0.111], "validity": "valid", "snr": 41.2},
    {"wavelength_nm": 435, "...": "..."}
  ],
  "qc": {"valid_channels": 18, "saturated_channels": [], "low_signal_channels": [], "mean_snr": 38.4, "white_delta_min": 8120, "passed": true},
  "firmware_version": "0.1.0",
  "calibration_revision": 3,
  "raw_checksum": "sha256:..."
}
```

**Invariants**

- `channels` has exactly 18 entries in ascending wavelength order.
- Each `raw_counts`/`calibrated`/`reflectance` array has exactly `replicates`
  entries, or is `null` when not applicable.
- A channel with `validity != valid` has `reflectance = null`.
- `state = complete` requires a valid dark and white reference, 18 channel
  entries and `qc.passed = true` (channels may still be individually invalid but
  the count is recorded).
- `scan_id` is globally unique; `sequence` is per boot and strictly increasing.

## Sample

```json
{
  "sample_id": "S-2026-12-10-001",
  "farm_id": "farm-01",
  "field_id": "field-03",
  "collected_at_utc": "2026-12-10T08:40:00Z",
  "depth_cm": 15,
  "preparation": "air_dried_2mm_sieved",
  "moisture_state": "air_dry",
  "location": {"lat": 18.5204, "lon": 73.8567, "accuracy_m": 8},
  "operator": "RK",
  "notes": "black cotton soil, previous crop cotton",
  "photo_uris": ["content://..."],
  "scan_ids": ["scan-01HQ..."],
  "lab_result_ids": [],
  "status": "captured"
}
```

## Parameter Record

```json
{
  "record_id": "pr-...",
  "sample_id": "S-2026-12-10-001",
  "parameter_id": "soil_organic_carbon",
  "category": "chemical_other",
  "state": "estimated",
  "value": 0.62,
  "unit": "%",
  "basis": "dry_weight",
  "method": "Vis-NIR 18-band PLSR (model soc-osl-v1)",
  "evidence_class": "estimated",
  "uncertainty": {"type": "interval", "level": 0.9, "low": 0.44, "high": 0.81},
  "model_id": "soc-osl-v1",
  "domain_status": "in_domain",
  "qc": {"scan_id": "scan-01HQ...", "valid_channels": 18, "passed": true},
  "limitations": "Estimate only; not a laboratory determination.",
  "created_at_utc": "2026-12-10T09:16:00Z"
}
```

Rules:

- `state = not_measured` ⇒ `value = null`, `method` names the required method.
- `state = estimated` ⇒ `model_id`, `uncertainty`, `domain_status` required.
- `state = lab` ⇒ `lab_result_id` required and `method` names the reference method.
- `state = derived` ⇒ `inputs` lists parameter IDs and formulas.
- `state = measured` ⇒ `device_id` + `scan_id` required.

## Model Manifest

```json
{
  "manifest_version": "1.0.0",
  "model_id": "soc-osl-v1",
  "model_version": "1.0.0",
  "target": {"parameter_id": "soil_organic_carbon", "unit": "%", "basis": "dry_weight"},
  "sensor": {"model": "AS7265x", "channels": 18, "wavelengths_nm": [410, "...", 940]},
  "preprocessing": ["dark_subtract", "white_normalise", "snv", "sg1_5_2"],
  "algorithm": "plsr",
  "training": {"datasets": [{"name": "OSSL", "license": "...", "version": "..."}], "simulation": "as7265x_response_v1", "n_samples": 1200, "split": "grouped_by_site"},
  "metrics": {"r2": 0.71, "rmse": 0.18, "bias": -0.01, "rpd": 1.9, "n_test": 240},
  "domain": {"method": "mahalanobis", "threshold": 3.2, "coverage_train": 0.95},
  "artifacts": {"coefficients": "soc-osl-v1.json", "sha256": "..."},
  "limitations": ["Site-specific calibration; not valid for all Indian soils."],
  "created_at_utc": "2026-12-10T00:00:00Z"
}
```

**Invariants**: a model without `metrics`, `domain` and `limitations` is invalid
and must not run. `artifacts.sha256` is verified before loading.

## Relationships

```text
Farm 1─* Field 1─* Sample 1─* Scan
Sample 1─* ParameterRecord
Sample 1─* LabResult
Scan   *─1 Reference (dark)
Scan   *─1 Reference (white)
ParameterRecord *─1 ModelManifest
Report 1─1 Sample (immutable snapshot)
```

## Storage Mapping

| Entity | Phone (Room) | Device (NVS/LittleFS) |
|---|---|---|
| Device | `devices` | factory config |
| Calibration | `calibrations` | NVS (versioned, checksummed) |
| Reference | `references` | LittleFS ring |
| Scan | `scans` + `scan_channels` | LittleFS ring (last 64) |
| Sample | `samples` | — |
| ParameterRecord | `parameter_records` | — |
| ModelManifest | `model_manifests` | — |
| LabResult | `lab_results` | — |
| Report | `reports` | — |

Raw scan JSON files are written once, content-addressed by SHA-256, and never
rewritten. Room rows reference the file hash.
