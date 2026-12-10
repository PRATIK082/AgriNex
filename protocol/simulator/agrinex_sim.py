#!/usr/bin/env python3
"""AgriNex AS7265x soil analyser device simulator.

Serves the same REST contract as the ESP32 firmware so the mobile app and
protocol tests can run without hardware. Uses only the Python standard library.

Usage:
    python agrinex_sim.py --port 8080
    python agrinex_sim.py --generate-vectors ../vectors
"""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import random
import threading
import time
import uuid
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any
from urllib.parse import urlparse

WAVELENGTHS_NM = [410, 435, 460, 485, 510, 535, 560, 585,
                  610, 645, 680, 705, 730, 760, 810, 860, 900, 940]
DEVICE_ID = "AGX-SOIL-SIM001"
FIRMWARE_VERSION = "0.1.0"
CALIBRATION_REVISION = 1


def _iso_now() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def _raw_shape(wavelength_nm: int, base: float, seed: int) -> float:
    rng = random.Random(seed + wavelength_nm)
    # Smooth soil-like continuum with a broad organic-matter dip near 600 nm
    # and an iron-oxide shoulder near 900 nm, plus sensor noise.
    continuum = base * (0.72 + 0.35 * math.exp(-((wavelength_nm - 700) ** 2) / 90000))
    dip = 1.0 - 0.18 * math.exp(-((wavelength_nm - 600) ** 2) / 2500)
    iron = 1.0 + 0.10 * math.exp(-((wavelength_nm - 900) ** 2) / 3000)
    return continuum * dip * iron * (1.0 + rng.uniform(-0.02, 0.02))


ILLUMINATION_MASKS = {
    "white": 0x01,
    "uv": 0x02,
    "ir": 0x04,
    "ambient": 0x00,
    "uv_white": 0x03,
    "uv_ir": 0x06,
    "white_ir": 0x05,
    "all": 0x07,
}


def _led_currents(illumination: str, current_ma: int) -> dict[str, int]:
    mask = ILLUMINATION_MASKS.get(illumination, 0x01)
    return {
        "white": current_ma if mask & 0x01 else 0,
        "uv": current_ma if mask & 0x02 else 0,
        "ir": current_ma if mask & 0x04 else 0,
    }


def make_reference(kind: str, seed: int, illumination: str = "white") -> dict[str, Any]:
    base = 120.0 if kind == "dark" else 52000.0
    counts = [max(0, int(_raw_shape(wl, base, seed))) for wl in WAVELENGTHS_NM]
    return {
        "reference_id": f"ref-{kind}-{seed:04d}",
        "kind": kind,
        "captured_at_monotonic_ms": seed,
        "integration_ms": 27.8,
        "gain": 16,
        "led_currents_ma": _led_currents(illumination, 0 if kind == "dark" else 50),
        "temperatures_c": [31.0, 30.8, 31.2],
        "raw_counts": counts,
        "validity": "valid",
        "checksum": "sha256:" + hashlib.sha256(json.dumps(counts).encode()).hexdigest(),
    }


def make_scan(
    sequence: int,
    replicates: int = 3,
    seed: int | None = None,
    illumination: str = "white",
) -> dict[str, Any]:
    seed = sequence if seed is None else seed
    dark = make_reference("dark", 1000 + seed, illumination)
    white = make_reference("white", 2000 + seed, illumination)
    channels = []
    saturated: list[int] = []
    low_signal: list[int] = []
    snrs: list[float] = []
    for wl in WAVELENGTHS_NM:
        raw = []
        cal = []
        refl = []
        noise = random.Random(seed * 31 + wl)
        for rep in range(replicates):
            sample_count = _raw_shape(wl, 16000.0, seed + rep * 7)
            raw_count = max(0, int(sample_count))
            d = dark["raw_counts"][WAVELENGTHS_NM.index(wl)]
            w = white["raw_counts"][WAVELENGTHS_NM.index(wl)]
            delta = w - d
            r = (raw_count - d) / delta if delta > 100 else None
            raw.append(raw_count)
            cal.append(round(raw_count / 65535.0, 4))
            refl.append(None if r is None else round(max(0.0, min(1.5, r)), 4))
            snrs.append(abs(raw_count - d) / max(1.0, math.sqrt(raw_count)))
        validity = "valid"
        if any(v is None for v in refl):
            validity = "reference_invalid"
            saturated.append(wl)
        elif max(raw) >= 65535:
            validity = "saturated"
            saturated.append(wl)
        elif max(raw) < 500:
            validity = "low_signal"
            low_signal.append(wl)
        channels.append({
            "wavelength_nm": wl,
            "raw_counts": raw,
            "calibrated": cal,
            "reflectance": refl,
            "validity": validity,
            "snr": round(noise.uniform(25.0, 55.0), 2),
        })
    valid = sum(1 for c in channels if c["validity"] == "valid")
    payload = {
        "scan_id": f"scan-{seed:04d}-{uuid.uuid5(uuid.NAMESPACE_OID, str(seed)).hex[:10]}",
        "device_id": DEVICE_ID,
        "sequence": sequence,
        "mode": "sample",
        "state": "complete",
        "created_at_monotonic_ms": 100000 + sequence * 1000,
        "received_at_utc": _iso_now(),
        "integration_ms": 27.8,
        "gain": 16,
        "illumination": illumination,
        "led_currents_ma": _led_currents(illumination, 50),
        "temperatures_c": [31.2, 30.9, 31.4],
        "replicates": replicates,
        "references": {"dark": dark, "white": white},
        "channels": channels,
        "qc": {
            "valid_channels": valid,
            "saturated_channels": saturated,
            "low_signal_channels": low_signal,
            "mean_snr": round(sum(snrs) / len(snrs), 2),
            "white_delta_min": min(w - d for w, d in zip(white["raw_counts"], dark["raw_counts"])),
            "passed": valid == 18,
        },
        "firmware_version": FIRMWARE_VERSION,
        "calibration_revision": CALIBRATION_REVISION,
        "raw_checksum": "sha256:" + hashlib.sha256(
            json.dumps([c["raw_counts"] for c in channels]).encode()
        ).hexdigest(),
    }
    return payload


class Store:
    def __init__(self) -> None:
        self.lock = threading.Lock()
        self.sequence = 0
        self.scans: dict[str, dict[str, Any]] = {}
        self.state = "idle"
        self.busy = False

    def start_scan(self, request: dict[str, Any]) -> dict[str, Any]:
        with self.lock:
            if self.busy:
                raise RuntimeError("BUSY")
            self.busy = True
            self.sequence += 1
            self.state = "sample"
            time.sleep(0.2)  # simulate acquisition
            scan = make_scan(
                self.sequence,
                int(request.get("replicates", 3)),
                illumination=request.get("illumination", "white"),
            )
            self.scans[scan["scan_id"]] = scan
            self.state = "idle"
            self.busy = False
            return scan


class Handler(BaseHTTPRequestHandler):
    store: Store
    server_version = "AgriNexSoilSim/1.0"

    def log_message(self, fmt: str, *args: Any) -> None:  # keep output quiet
        return

    def _send(self, status: int, payload: dict[str, Any]) -> None:
        body = json.dumps(payload).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.end_headers()
        self.wfile.write(body)

    def _error(self, status: int, code: str, message: str) -> None:
        self._send(status, {"code": code, "message": message, "detail": None, "sequence": None})

    def do_GET(self) -> None:  # noqa: N802
        path = urlparse(self.path).path
        if path == "/api/v1/device":
            self._send(200, {
                "device_id": DEVICE_ID,
                "hardware_revision": "SIM-1",
                "firmware_version": FIRMWARE_VERSION,
                "sensor": {"model": "AS7265x", "channels": 18, "wavelengths_nm": WAVELENGTHS_NM},
                "capabilities": {"illumination": ["white", "uv", "ir", "ambient", "uv_white", "uv_ir", "white_ir", "all"], "softap": True,
                                  "mdns": "agrinex-soil.local", "max_replicates": 5},
                "calibration_revision": CALIBRATION_REVISION,
                "uptime_ms": int(time.monotonic() * 1000),
            })
        elif path == "/api/v1/status":
            self._send(200, {
                "state": self.store.state,
                "fault": None,
                "temperatures_c": [31.2, 30.9, 31.4],
                "calibration_revision": CALIBRATION_REVISION,
                "wifi_clients": 1,
                "uptime_ms": int(time.monotonic() * 1000),
            })
        elif path == "/api/v1/scans":
            with self.store.lock:
                scans = [
                    {"scan_id": s["scan_id"], "sequence": s["sequence"], "state": s["state"],
                     "created_at_monotonic_ms": s["created_at_monotonic_ms"],
                     "qc_passed": s["qc"]["passed"]}
                    for s in self.store.scans.values()
                ]
            self._send(200, {"scans": scans})
        elif path.startswith("/api/v1/scans/"):
            scan_id = path.rsplit("/", 1)[-1]
            scan = self.store.scans.get(scan_id)
            if scan is None:
                self._error(404, "NOT_FOUND", "Unknown scan")
            else:
                self._send(200, scan)
        elif path == "/api/v1/diagnostics":
            self._send(200, {"resets": 0, "scan_count": self.store.sequence, "crc_errors": 0,
                             "dropped_frames": 0, "last_fault": None, "free_heap_bytes": 180000})
        else:
            self._error(404, "NOT_FOUND", f"Unknown path {path}")

    def do_POST(self) -> None:  # noqa: N802
        path = urlparse(self.path).path
        length = int(self.headers.get("Content-Length", "0"))
        body = self.rfile.read(length) if length else b"{}"
        try:
            request = json.loads(body)
        except json.JSONDecodeError:
            self._error(400, "BAD_REQUEST", "Invalid JSON")
            return
        if path == "/api/v1/scan":
            try:
                scan = self.store.start_scan(request)
            except RuntimeError:
                self._error(409, "BUSY", "A scan is already running")
                return
            self._send(202, {"scan_id": scan["scan_id"], "state": scan["state"]})
        elif path in ("/api/v1/reference/dark", "/api/v1/reference/white"):
            kind = "dark" if path.endswith("dark") else "white"
            self._send(200, make_reference(kind, int(time.monotonic()) % 100000))
        else:
            self._error(404, "NOT_FOUND", f"Unknown path {path}")


def generate_vectors(out_dir: Path) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "device.json").write_text(json.dumps({
        "device_id": DEVICE_ID,
        "hardware_revision": "SIM-1",
        "firmware_version": FIRMWARE_VERSION,
        "sensor": {"model": "AS7265x", "channels": 18, "wavelengths_nm": WAVELENGTHS_NM},
        "capabilities": {"illumination": ["white", "uv", "ir", "ambient", "uv_white", "uv_ir", "white_ir", "all"], "softap": True,
                          "mdns": "agrinex-soil.local", "max_replicates": 5},
        "calibration_revision": CALIBRATION_REVISION,
        "uptime_ms": 1000,
    }, indent=2) + "\n", encoding="utf-8")
    (out_dir / "sample-scan.json").write_text(
        json.dumps(make_scan(1, 3, seed=1), indent=2) + "\n", encoding="utf-8")
    (out_dir / "scan-request.json").write_text(json.dumps({
        "mode": "sample", "replicates": 3, "illumination": "white",
        "led_current_ma": 50, "integration_ms": 27.8, "gain": 16,
        "capture_dark": True, "capture_white": True,
        "sample_id": "S-2026-12-10-001",
    }, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote vectors to {out_dir}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=8080)
    parser.add_argument("--generate-vectors", type=Path, default=None)
    args = parser.parse_args()
    if args.generate_vectors:
        generate_vectors(args.generate_vectors)
        return
    store = Store()
    Handler.store = store
    httpd = ThreadingHTTPServer((args.host, args.port), Handler)
    print(f"AgriNex simulator listening on http://{args.host}:{args.port}")
    httpd.serve_forever()


if __name__ == "__main__":
    main()
