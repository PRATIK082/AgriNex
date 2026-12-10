# Contracts

| Contract | Source of truth | Consumers |
|---|---|---|
| REST v1 | `protocol/openapi/agrinex-soil-v1.yaml`, `rest-v1.md` | firmware HTTP server, Android client, simulator |
| WebSocket frames | `protocol/binary/AGX1.md`, `protocol/frames.py` | firmware WS server, Android client, tests |
| Scan / device / sample records | `protocol/schemas/*.json` | firmware storage, app Room DB, analysis |
| Model manifest | `protocol/schemas/model-manifest.json` | analysis export, app inference, report |
| Parameter records | `protocol/schemas/parameter-record.json` | app report, PDF, lab comparison |

Golden vectors in `protocol/vectors/` are copied into firmware and app test
fixtures; changing a vector requires updating every consumer in the same PR.
