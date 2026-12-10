# REST contract v1 (device SoftAP)

Base URL: `http://agrinex-soil.local/api/v1`
Machine-readable source: `protocol/openapi/agrinex-soil-v1.yaml`.
Every error body uses `protocol/schemas/error.json`.

## Endpoints

| Method | Path | Purpose |
|---|---|---|
| GET | `/device` | Identity, firmware, sensor, capabilities, calibration revision |
| GET | `/status` | State machine state, temperature, uptime, last scan, fault |
| GET | `/calibration` | Calibration records (dark/white timestamps, coefficients) |
| GET | `/scans?limit=&before=` | Stored scan metadata, newest first |
| GET | `/scans/{scan_id}` | Full scan (channels, references, QC) |
| GET | `/diagnostics` | Counters, LED hours, I2C errors, Wi-Fi RSSI |
| POST | `/scan` | Start a scan (`scan-request.json`) → 202 + `scan_id` |
| POST | `/scan/{scan_id}/abort` | Abort a running scan |
| POST | `/reference/dark` | Capture dark reference |
| POST | `/reference/white` | Capture white reference |

## Rules

- All timestamps are UTC ISO-8601 with `Z`.
- `POST /scan` returns `409 BUSY` if a scan is active, `503 NOT_READY` during warm-up.
- A scan not marked `complete` is never returned as complete; missing references
  force `qc.passed=false` and `reflectance=null`.
- The device stores at most 64 scans (oldest evicted only after phone sync; the
  app confirms deletion via `DELETE /scans/{id}` — v1.1, not required for MVP).
- Responses are UTF-8 JSON, no compression, `Cache-Control: no-store`.
- The API is unauthenticated on the isolated device SoftAP; it must never be
  exposed to a wider network in v1. Document this in the app's connection screen.

## Scan lifecycle

```
POST /scan -> 202 {scan_id}
GET /scans/{id} -> state=capturing (progress)
GET /scans/{id} -> state=complete, qc, channels[18]
```

WebSocket `/ws/v1` pushes the same scan object as an AGX1 `scan_complete`
frame; the phone MUST tolerate both paths and deduplicate by `scan_id`.
