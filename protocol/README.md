# AgriNex soil analyser protocol package

This directory is the single source of truth for the device ↔ phone contract.
Firmware, the Android app and the analysis service MUST consume these schemas
and vectors; generated code is never hand-edited.

## Contents

| Path | Purpose |
|---|---|
| `schemas/` | JSON Schema 2020-12 definitions for REST payloads and stored records |
| `openapi/agrinex-soil-v1.yaml` | HTTP API exposed by the ESP32 SoftAP |
| `binary/AGX1.md` | Binary frame used for high-rate WebSocket messages |
| `frames.py` | Reference AGX1 codec (Python, stdlib only) |
| `simulator/agrinex_sim.py` | Offline REST simulator and fixture generator |
| `vectors/` | Canonical payloads shared by firmware tests, app tests and CI |
| `tests/` | Contract tests that validate vectors against schemas |

## Quick start

```bash
python -m pip install -r requirements-dev.txt
python -m pytest tests -q
python simulator/agrinex_sim.py --generate-vectors
python simulator/agrinex_sim.py --port 8000
```

## Versioning

- Schema versions follow `MAJOR.MINOR.PATCH` inside each document.
- Breaking changes bump MAJOR and require a new `/api/v2` prefix.
- The `scan_id` format is `scan-<sequence>-<8 hex>`; `checksum` is a SHA-256
  over the canonical scan JSON without the `checksum` field.
- Never change a published field meaning; add a new optional field instead.

## Scientific contract

The schemas encode the constitution: every value carries an evidence class,
unit/basis, validity and provenance. A missing or invalid value is `null` plus
a reason — never `0`, never silently dropped. The 18 AS7265x bands are
`estimated` evidence at best and must never be presented as laboratory assays.
