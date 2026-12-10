# AGX1 binary frame

**Status**: frozen v1 | **Applies to**: device ↔ phone WebSocket and service
discovery frames.

## Layout

| Offset | Size | Field | Notes |
|---|---|---|---|
| 0 | 4 | `magic` | ASCII `AGX1` |
| 4 | 1 | `version` | `1` |
| 5 | 1 | `msg_type` | see table |
| 6 | 2 | `flags` | bit 0 = CBOR payload (reserved, must be 0 in v1) |
| 8 | 4 | `sequence` | big-endian unsigned, wraps at 2³² |
| 12 | 4 | `payload_len` | big-endian unsigned, ≤ 1 MiB |
| 16 | N | `payload` | UTF-8 canonical JSON object (sorted keys) |
| 16+N | 4 | `crc32` | IEEE 802.3 over header+payload |

All multi-byte integers are big-endian. CRC is `zlib.crc32` (same polynomial as
the C `crc32()` used in firmware).

## Message types

| Name | Value | Direction |
|---|---|---|
| `hello` | `0x01` | phone → device |
| `device_info` | `0x02` | device → phone |
| `status` | `0x03` | device → phone |
| `scan_start` | `0x10` | phone → device |
| `scan_progress` | `0x11` | device → phone |
| `scan_complete` | `0x12` | device → phone |
| `scan_abort` | `0x13` | phone → device |
| `reference_capture` | `0x20` | both |
| `heartbeat` | `0x7E` | both |
| `error` | `0x7F` | device → phone |

## Rules

- Sequence numbers are per connection and strictly increasing (wrapping is
  allowed). Receivers discard duplicates and detect gaps.
- Payloads MUST be JSON objects; arrays are wrapped in a named field.
- Unknown message types are ignored with a diagnostic counter increment.
- A receiver must resynchronise by discarding bytes until `AGX1` is found if the
  magic does not match; a CRC failure drops the frame and increments
  `crc_errors`.
- Maximum frame size 1 MiB; spectrum payloads are far below this.

## Reference vector

`protocol/vectors/frame-hex.txt` contains a hex-encoded `scan_progress` frame.
`protocol/tests/test_frames.py` verifies encode/decode and CRC behaviour, and the
firmware host tests consume the same hex vector.
