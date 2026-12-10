"""AGX1 frame codec (reference implementation).

Frame layout (big-endian, 16-byte header):

    offset  size  field
    0       4     magic  = b"AGX1"
    4       1     version = 1
    5       1     msg_type (see MSG_TYPES)
    6       2     flags (bit0: payload is CBOR instead of UTF-8 JSON)
    8       4     sequence (wrapping)
    12      4     payload_len
    16      N     payload
    16+N    4     crc32 over header+payload (IEEE 802.3, zlib.crc32)

v1 sends UTF-8 JSON payloads; CBOR is reserved for a later revision.
"""

from __future__ import annotations

import json
import struct
import zlib
from dataclasses import dataclass
from typing import Any

MAGIC = b"AGX1"
VERSION = 1
HEADER = struct.Struct(">4sBBHII")
CRC = struct.Struct(">I")
MAX_PAYLOAD = 1_048_576

MSG_TYPES = {
    "hello": 0x01,
    "device_info": 0x02,
    "status": 0x03,
    "scan_start": 0x10,
    "scan_progress": 0x11,
    "scan_complete": 0x12,
    "scan_abort": 0x13,
    "reference_capture": 0x20,
    "error": 0x7F,
    "heartbeat": 0x7E,
}
MSG_NAMES = {v: k for k, v in MSG_TYPES.items()}


class FrameError(ValueError):
    """Raised when a frame is malformed."""


@dataclass(frozen=True)
class Frame:
    msg_type: int
    sequence: int
    payload: dict[str, Any]
    flags: int = 0

    @property
    def type_name(self) -> str:
        return MSG_NAMES.get(self.msg_type, f"0x{self.msg_type:02x}")


def encode(msg_type: int, sequence: int, payload: dict[str, Any], flags: int = 0) -> bytes:
    body = json.dumps(payload, separators=(",", ":"), sort_keys=True).encode("utf-8")
    if len(body) > MAX_PAYLOAD:
        raise FrameError(f"payload too large: {len(body)} > {MAX_PAYLOAD}")
    header = HEADER.pack(MAGIC, VERSION, msg_type, flags & 0xFFFF, sequence & 0xFFFFFFFF, len(body))
    packet = header + body
    return packet + CRC.pack(zlib.crc32(packet) & 0xFFFFFFFF)


def decode(data: bytes) -> Frame:
    if len(data) < HEADER.size + CRC.size:
        raise FrameError("frame too short")
    magic, version, msg_type, flags, sequence, length = HEADER.unpack_from(data, 0)
    if magic != MAGIC:
        raise FrameError(f"bad magic {magic!r}")
    if version != VERSION:
        raise FrameError(f"unsupported version {version}")
    if length > MAX_PAYLOAD:
        raise FrameError("payload length exceeds limit")
    expected = HEADER.size + length + CRC.size
    if len(data) != expected:
        raise FrameError(f"length mismatch: got {len(data)}, expected {expected}")
    (crc,) = CRC.unpack_from(data, HEADER.size + length)
    actual = zlib.crc32(data[: HEADER.size + length]) & 0xFFFFFFFF
    if crc != actual:
        raise FrameError(f"crc mismatch: got {crc:#010x}, expected {actual:#010x}")
    if flags & 0x0001:
        raise FrameError("CBOR payloads are not supported in protocol v1")
    try:
        payload = json.loads(data[HEADER.size : HEADER.size + length].decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise FrameError(f"invalid JSON payload: {exc}") from exc
    if not isinstance(payload, dict):
        raise FrameError("payload must be a JSON object")
    return Frame(msg_type=msg_type, sequence=sequence, payload=payload, flags=flags)


def stream_decoder(buffer: bytearray) -> list[Frame]:
    """Decode as many complete frames as possible, consuming them from buffer."""
    frames: list[Frame] = []
    while len(buffer) >= HEADER.size + CRC.size:
        magic, version, msg_type, flags, sequence, length = HEADER.unpack_from(buffer, 0)
        if magic != MAGIC or version != VERSION:
            # Drop one byte and resynchronise.
            del buffer[0]
            continue
        if length > MAX_PAYLOAD:
            del buffer[0]
            continue
        total = HEADER.size + length + CRC.size
        if len(buffer) < total:
            break
        packet = bytes(buffer[:total])
        frames.append(decode(packet))
        del buffer[:total]
    return frames
