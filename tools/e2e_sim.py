"""End-to-end simulator check: device -> scan -> schema validation -> report input.

Runs the stdlib simulator in a subprocess, drives the same REST flow the Android
app uses, validates every payload against the published schemas, and writes a
fixture bundle under build/e2e for app/report tests.

    python tools/e2e_sim.py
"""

from __future__ import annotations

import json
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SCHEMAS = ROOT / "protocol" / "schemas"
OUT = ROOT / "build" / "e2e"
BASE = "http://127.0.0.1:8765/api/v1"


def get(path: str) -> dict:
    with urllib.request.urlopen(BASE + path, timeout=5) as response:
        return json.loads(response.read().decode("utf-8"))


def post(path: str, body: dict) -> dict:
    data = json.dumps(body).encode("utf-8")
    request = urllib.request.Request(BASE + path, data=data, method="POST", headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=10) as response:
        return json.loads(response.read().decode("utf-8"))


def validate(name: str, payload: dict) -> None:
    from jsonschema import Draft202012Validator

    schema = json.loads((SCHEMAS / name).read_text(encoding="utf-8"))
    validator = Draft202012Validator(schema)
    errors = sorted(validator.iter_errors(payload), key=lambda e: e.path)
    if errors:
        raise SystemExit(f"{name} validation failed: {errors[0].message}")


def wait_for_device(deadline: float) -> dict:
    last: Exception | None = None
    while time.time() < deadline:
        try:
            return get("/device")
        except (urllib.error.URLError, ConnectionError, TimeoutError) as exc:  # noqa: PERF203
            last = exc
            time.sleep(0.2)
    raise SystemExit(f"simulator did not start: {last}")


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    process = subprocess.Popen(
        [sys.executable, str(ROOT / "protocol" / "simulator" / "agrinex_sim.py"), "--port", "8765"],
        cwd=ROOT,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.STDOUT,
    )
    try:
        device = wait_for_device(time.time() + 10)
        validate("device.json", device)
        print(f"device: {device['device_id']} fw={device['firmware_version']}")

        request = {
            "replicates": 3,
            "mode": "sample",
            "illumination": "white",
            "led_current_ma": 25,
            "integration_ms": 140,
            "gain": 16,
            "capture_dark": True,
            "capture_white": True,
            "sample_id": "sample-e2e-001",
        }
        started = post("/scan", request)
        scan_id = started["scan_id"]
        scan = get(f"/scans/{scan_id}")
        validate("scan.json", scan)
        assert scan["state"] == "complete", scan["state"]
        assert len(scan["channels"]) == 18
        assert scan["qc"]["valid_channels"] > 0
        print(f"scan: {scan_id} channels={len(scan['channels'])} qc_passed={scan['qc']['passed']}")

        record = {
            "record_id": "rec-e2e-001",
            "sample_id": "sample-e2e-001",
            "parameter_id": "soil_organic_carbon",
            "display_name": "Soil organic carbon",
            "category": "chemical_macro",
            "unit": "g/kg",
            "basis": "dry soil",
            "state": "estimated",
            "evidence_class": "estimated",
            "value": 11.8,
            "uncertainty": {"type": "sd", "sd": 3.4},
            "model_id": "soc-simulated-18band-v0",
            "method": "vis_nir_plsr",
            "domain_status": "in_domain",
            "created_at_utc": scan["received_at_utc"],
            "limitations": "Simulated fixture only; not a laboratory result.",
            "inputs": [scan_id],
        }
        validate("parameter-record.json", record)

        bundle = {"device": device, "request": request, "scan": scan, "record": record}
        (OUT / "bundle.json").write_text(json.dumps(bundle, indent=2), encoding="utf-8")
        (OUT / "sample-scan.json").write_text(json.dumps(scan, indent=2), encoding="utf-8")
        print(f"wrote {OUT / 'bundle.json'}")
        return 0
    finally:
        process.terminate()
        try:
            process.wait(timeout=5)
        except subprocess.TimeoutExpired:
            process.kill()


if __name__ == "__main__":
    raise SystemExit(main())
