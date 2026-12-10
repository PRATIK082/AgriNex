# AgriNex Soil Analyser Firmware (ESP32-S3 + AS7265x)

Firmware for a Wi-Fi-connected, 18-channel Vis-NIR soil spectrometer. The
ESP32-S3 owns the AS7265x triad, captures dark/white references and sample
replicates, runs quality control, stores each scan immutably and serves a small
REST + WebSocket API to the Android app over an isolated SoftAP.

> **Status: engineering prototype.** Host tests cover the portable core and the
> AS7265x register driver. This firmware has **not** been built with ESP-IDF in
> this repository's CI, flashed to a board, or validated against a known
> reference sample. Do not present its output as a laboratory measurement.

## Hardware

| Item | Notes |
|---|---|
| MCU | ESP32-S3 DevKitC-1, 8 MB flash (4 MB minimum) |
| Sensor | SparkFun AS7265x Spectral Triad, SEN-15050 |
| Bus | I2C (Qwiic), 3.3 V only, address `0x49` |
| Wiring | SDA -> GPIO8, SCL -> GPIO9, 3V3 -> 3V3, GND -> GND |
| Illumination | On-board 5700 K white, 405 nm UV and 875 nm IR LEDs |
| Power | USB 5 V; the LEDs can draw up to 100 mA per enabled bulb |

The AS7265x is a **3.3 V** device. Do not connect it to 5 V I2C. Keep the
Qwiic cable short and enable only one bulb at a time (the driver enforces this).
Add a diffuser/light seal and a fixed sample cup before trusting reflectance.

Channel allocation is interleaved and is handled in the driver:

| Device | Channels | Wavelengths (nm) |
|---|---|---|
| AS72653 | A-F | 410, 435, 460, 485, 510, 535 |
| AS72652 | G-L | 560, 585, 645, 705, 900, 940 |
| AS72651 | R-W | 610, 680, 730, 760, 810, 860 |

The scan JSON always lists the 18 channels in ascending wavelength order.

## Build

```bash
idf.py set-target esp32s3
idf.py menuconfig     # AgriNex Soil Analyser: I2C pins, AP password/channel
idf.py build
idf.py -p COMx flash monitor
```

The first build downloads the managed LittleFS component
(`joltwallet/littlefs`). ESP-IDF 5.1 or newer is expected.

Host tests (no board, no ESP-IDF):

```bash
cmake -S tests/host -B build/firmware-host
cmake --build build/firmware-host
ctest --test-dir build/firmware-host --output-on-failure
```

The host suite covers CRC/AGX1 framing, canonical JSON, SHA-256, reflectance
math, QC, the scan state machine and the AS7265x virtual-register handshake
against a fake bus. It does not prove optical or agronomic accuracy.

## Runtime

1. The device starts a WPA2 SoftAP named `AgriNex-Soil-XXXX` (last three MAC
   bytes) and advertises `_agrinex-soil._tcp` / `agrinex-soil.local`.
2. The Android app connects, reads `GET /api/v1/device`, then starts a scan.
3. The device warms up, captures dark, captures white under the chosen
   illumination, captures 1-5 sample replicates, runs QC, computes SHA-256 and
   saves the scan to LittleFS (64-scan ring).
4. Progress and the terminal event are pushed as AGX1 binary frames on
   `/ws/v1`. The full record is always available from `GET /api/v1/scans/{id}`.

### REST v1

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/device` | identity, sensor, capabilities, calibration revision |
| GET | `/api/v1/status` | state, fault, temperatures, uptime |
| GET | `/api/v1/calibration` | calibration metadata (no secrets) |
| GET | `/api/v1/diagnostics` | counters, reset reason, free heap |
| GET | `/api/v1/scans?limit=&before=` | newest-first summary ring |
| GET | `/api/v1/scans/{id}` | full immutable scan JSON |
| POST | `/api/v1/scan` | start a scan (`202` + scan id, `409` busy) |
| POST | `/api/v1/scan/{id}/abort` | abort the active scan |
| POST | `/api/v1/reference/dark` | standalone dark reference |
| POST | `/api/v1/reference/white` | standalone white reference |

The access point is isolated; there is no cloud connection and no telemetry.
Only one phone should control scans at a time. The AP password lives in
menuconfig, not in source control.

## Layout

```
components/
  agx_core/        portable C17: frames, JSON, CRC32, SHA-256, QC, state, scan
  as7265x/         portable AS7265x driver with an injectable bus
  agx_device/      ESP32 identity, I2C bring-up, NVS, JSON documents
  led_control/     bulb selection, current limit, thermal cut-off
  scan_engine/     warm-up, references, replicates, QC, checksum, storage
  agx_storage/     LittleFS immutable scan ring
  wifi_manager/    SoftAP + mDNS
  agx_http/        REST v1 + WebSocket registration
  agx_ws/          AGX1 frame broadcaster + heartbeat
main/              boot sequence
tests/host/        host unit tests
```

## Bring-up

First hardware use must follow [`docs/BRINGUP.md`](docs/BRINGUP.md): power limits,
interleaved channel verification, optical checks, failure injection and the
evidence package required before any scan is treated as a measurement.

## Scientific limits

- 18 broad bands (~20 nm FWHM) cannot replace laboratory wet chemistry.
- pH, available N/P/K, heavy metals and microbial properties are **not**
  measured by this device. The app must show them as `not_measured` with the
  laboratory method required.
- Reflectance requires a valid white reference under the same illumination and
  integration/gain settings as the sample; the engine retries saturation but
  will mark a scan invalid rather than fabricate values.
- Calibration models are versioned separately. A model trained on continuous
  spectra must be convolved to these 18 channels and validated on held-out
  sites before use (see `intelligence/soil-spectroscopy`).
