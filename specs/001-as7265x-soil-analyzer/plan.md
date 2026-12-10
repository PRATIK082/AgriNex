# Implementation Plan: AS7265x Wi-Fi Soil Analyser

**Branch**: `feat/as7265x-esp32-wifi-soil-analyzer` | **Date**: 2026-12-10 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/001-as7265x-soil-analyzer/spec.md`

## Summary

Build a complete product slice: an ESP32-S3 + AS7265x 18-channel (410–940 nm)
spectral soil analyser that streams scans over a local Wi-Fi API to an offline-first
Android app which stores provenance, runs honest on-device analysis and exports a
full PDF soil report.

The technical approach is contract-first: freeze the protocol, data model and model
manifest, then implement firmware, transport, mobile, analysis and reports in
parallel with disjoint write scopes.

## Technical Context

**Firmware**: ESP-IDF 5.x, C17, CMake/CTest, ESP32-S3 (8 MB flash, PSRAM optional).
**Sensor link**: I2C at 0x49 (AS72651 master; AS72652/53 internal).
**Connectivity**: WPA2 SoftAP + mDNS `agrinex-soil.local`, REST v1 + WebSocket,
AGX1 binary frames (magic/version/type/flags/seq/length/JSON payload/CRC32; CBOR reserved).
**Mobile**: Kotlin 2.1, Jetpack Compose, Room, DataStore, WorkManager, OkHttp,
kotlinx.serialization, CameraX + ML Kit for QR, LiteRT for exported models,
PDFBox-Android for reports. Min SDK 29, target 35.
**Analysis**: Python 3.12, numpy/pandas/scipy, PLSR baseline (own implementation
or scikit-learn), OSSL channel-convolution simulation, manifest-driven export.
**Testing**: host unit tests (C + Kotlin + Python), protocol golden vectors,
simulator-based E2E, PDF snapshot hashes, HIL checklist.
**Target platform**: Android 10+; device powered by USB 5 V.
**Project type**: embedded firmware + mobile app + offline analysis package.
**Performance goals**: scan < 60 s; PDF < 10 s; app ready < 5 s; streaming
≥ 10 scans/min over local Wi-Fi.
**Constraints**: no internet dependency; 3.3 V sensor logic; ≤ 100 mA per LED
channel; deterministic reports; immutable raw data.
**Scale**: single device ↔ single controlling phone; multiple devices supported
by discovery; scan volume tens per day per device.

## Constitution Check

| Principle | Gate | Status |
|---|---|---|
| I. Evidence over assertion | Evidence class on every value; abstention path | PASS (design) |
| II. Provenance mandatory | Raw counts, calibration IDs, device identity, hashes | PASS (design) |
| III. Offline-first / privacy | SoftAP, local storage, no telemetry | PASS (design) |
| IV. Safety / honesty | No actuation; lab-method catalogue; explicit limitations | PASS (design) |
| V. Testable boundaries | Host-testable C core; shared vectors; deterministic PDF | PASS (design) |
| VI. Open-source hygiene | License manifest for deps/datasets; SBOM | PASS (planned) |
| VII. Small increments | One workstream per scope, small commits | PASS (planned) |

No violations requiring justification. External dependency: soil laboratory for
paired calibration data (Gate G4) — documented, not hidden.

## Project Structure

### Documentation (this feature)

```
specs/001-as7265x-soil-analyzer/
├── spec.md
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── tasks.md
├── contracts/
│   ├── rest-v1.md
│   ├── websocket-agx1.md
│   └── model-manifest.md
└── checklists/
    └── requirements.md
```

### Source Code (repository root)

```
protocol/
├── README.md
├── openapi/agrinex-soil-v1.yaml
├── schemas/*.json
├── binary/AGX1.md
├── vectors/*.json
├── simulator/agrinex_sim.py
└── tests/test_contract.py

hardware/firmware/as7265x-soil-analyzer/
├── CMakeLists.txt
├── sdkconfig.defaults
├── components/
│   ├── agx_core/        # portable C: channel model, reflectance, QC, state machine
│   ├── as7265x/         # I2C driver, register map, self-test
│   ├── scan_engine/     # dark/white/sample orchestration
│   ├── led_control/     # white/UV/IR + thermal guard
│   ├── wifi_manager/
│   ├── agx_http/
│   ├── agx_ws/
│   ├── agx_device/       # identity, I2C bring-up, NVS, diagnostics
│   ├── agx_storage/      # LittleFS scan ring
│   └── wifi_manager/     # SoftAP + mDNS
├── main/
└── tests/host/

platform/mobile/android/apps/soil-analyzer/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle/libs.versions.toml
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/sensor_profiles.json
│       └── kotlin/com/agrinex/soil/
│           ├── AgriNexApp.kt
│           ├── MainActivity.kt
│           ├── core/protocol/
│           ├── core/data/
│           ├── core/analysis/
│           ├── core/report/
│           └── feature/{device,capture,sample,analysis,report,history}/

intelligence/soil-spectroscopy/
├── pyproject.toml
├── README.md
├── src/agrinex_soil/
│   ├── channels.py
│   ├── ossl.py
│   ├── simulate.py
│   ├── preprocess.py
│   ├── plsr.py
│   ├── evaluate.py
│   ├── manifest.py
│   └── cli.py
├── data/README.md
└── tests/

docs/v0.3/soil-parameters/
├── catalog.csv
├── CATALOG.md
├── METHODS.md
└── REPORT_SPEC.md
```

**Structure Decision**: the firmware and app are separate products with a shared
protocol package. The analysis package is the research/export bridge. Docs carry
the scientific catalogue used by both UI and report.

## Complexity Tracking

| Decision | Why | Simpler alternative rejected |
|---|---|---|
| AGX1 binary frames over JSON-only | spectra are arrays; CRC + sequence needed for loss detection | JSON-only loses integrity guarantees |
| Separate protocol package | firmware and app must share one contract | duplicated constants drift |
| Host-testable C core | no hardware on CI; deterministic tests | on-target-only tests are slow/fragile |
| OSSL band simulation | only legitimate way to use OSSL with 18 bands | applying OSSL models directly is scientifically invalid |
| Deterministic native PDF | one code path for offline reports; no web view or cloud renderer | HTML-to-PDF adds a browser dependency and non-determinism |

## Phase Plan

| Phase | Scope | Exit gate |
|---|---|---|
| P0 | Contracts, constitution, spec, plan, tasks, ADRs | G0 frozen |
| P1 | Firmware sensor bring-up + host tests | sensor identified (HIL) |
| P2 | Scan engine + QC + references | G1 repeatability |
| P3 | Wi-Fi API + simulator + vectors | protocol tests pass |
| P4 | Mobile connect + live spectrum + storage | simulator E2E |
| P5 | Sample workspace + PDF v1 | G2 CI E2E |
| P6 | Analysis engine + OSSL simulation + model manifest | G3 model report |
| P7 | Full parameter catalogue + PDF v2 | report review |
| P8 | Lab-paired validation + field pilot | G4/G5 (external) |
| P9 | Convergence, docs, release | release checklist |

## Risks

| Risk | Mitigation |
|---|---|
| 18 bands over-claim soil properties | evidence classes, OSSL simulation, abstention, lab panel |
| No ground-truth lab data | surface as external blocker; validate pipeline only |
| Illumination/reference instability | enclosed cup, fixed geometry, dark/white per scan, G1 |
| Sensor-to-sensor drift | white reference, temperature metadata, transfer study |
| Wi-Fi flakiness | ring buffer, resend, CRC, foreground service |
| Licensing of datasets | dataset manifest, no redistribution without permission |
| Agent write conflicts | contract freeze + disjoint directories |
