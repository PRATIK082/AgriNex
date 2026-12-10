"""AGX1 frame codec tests; the same hex vector is used by firmware host tests."""

from __future__ import annotations

import zlib
from pathlib import Path

import pytest

import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from frames import HEADER, MAGIC, FrameError, decode, encode, stream_decoder  # noqa: E402

VECTORS = Path(__file__).resolve().parents[1] / "vectors"


def test_roundtrip() -> None:
    packet = encode(0x11, 7, {"scan_id": "scan-0001-996ad8602a", "progress": 50})
    frame = decode(packet)
    assert frame.msg_type == 0x11
    assert frame.type_name == "scan_progress"
    assert frame.sequence == 7
    assert frame.payload["progress"] == 50


def test_payload_is_canonical_json() -> None:
    packet = encode(0x03, 1, {"b": 2, "a": 1})
    assert packet[16:-4] == b'{"a":1,"b":2}'


def test_crc_failure_is_detected() -> None:
    packet = bytearray(encode(0x03, 1, {"ok": True}))
    packet[-1] ^= 0xFF
    with pytest.raises(FrameError, match="crc"):
        decode(bytes(packet))


def test_truncated_frame_is_rejected() -> None:
    packet = encode(0x03, 1, {"ok": True})
    with pytest.raises(FrameError, match="length"):
        decode(packet[:-1])


def test_stream_resynchronises() -> None:
    buffer = bytearray(b"noise" + encode(0x02, 1, {"x": 1}) + encode(0x03, 2, {"x": 2}))
    frames = stream_decoder(buffer)
    assert [f.sequence for f in frames] == [1, 2]
    assert buffer == bytearray()


def test_stream_keeps_partial_frame() -> None:
    packet = encode(0x02, 1, {"x": 1})
    buffer = bytearray(packet[:-2])
    assert stream_decoder(buffer) == []
    buffer.extend(packet[-2:])
    assert len(stream_decoder(buffer)) == 1


def test_published_hex_vector() -> None:
    hex_path = VECTORS / "frame-hex.txt"
    if not hex_path.exists():
        pytest.skip("frame vector not generated")
    packet = bytes.fromhex(hex_path.read_text(encoding="ascii").strip())
    frame = decode(packet)
    assert packet[:4] == MAGIC
    assert HEADER.size + len(packet[16:-4]) + 4 == len(packet)
    assert zlib.crc32(packet[:-4]) & 0xFFFFFFFF == int.from_bytes(packet[-4:], "big")
    assert frame.msg_type == 0x11
