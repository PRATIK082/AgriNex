# Requirements Checklist — AS7265x Wi-Fi Soil Analyser (001)

**Date:** 2026-12-10 (updated after firmware and Android completion)
**Scope:** traceability for FR-001…FR-015, NFR-001…NFR-006 and SC-001…SC-008.

> **Honesty statement.** The following layers were executed locally:
>
> - `protocol/tests`: **14 passed**
> - `intelligence/soil-spectroscopy/tests`: **51 passed**
> - firmware host tests under WSL gcc 13 / CMake 3.28: **ctest 1/1 passed**
> - Android `:app:testDebugUnitTest`: **28 passed**, `:app:assembleDebug` passed
>
> **No physical board, AS7265x sensor, SoftAP link or paired laboratory sample**
> has been tested. All five CI jobs passed on 2026-12-10 (run `48607413101`),
> including the ESP-IDF ESP32-S3 target build; that proves compilation, not
> device behaviour. A path or a test file existing is not
> evidence that the requirement is met in the field.

## Status vocabulary

| Status | Meaning |
|---|---|
| **Implemented (tested layer)** | Source exists and its named automated layer ran successfully; hardware is still unverified. |
| **Partial** | Main path exists, but a required integration, UI, transport or test is missing. |
| **Specified only** | Contracts, schemas or prose exist; no working implementation. |
| **Pending hardware** | Cannot be verified without a device, reference materials or a laboratory. |
| **Not met** | The end-to-end success criterion is not satisfied by the current repository. |

## Functional requirements

| ID | How it is verified | Current status | Evidence |
|---|---|---|---|
| FR-001 | C host test (`test_as7265x.c`); HIL bring-up at G1 | **Implemented (host-tested).** The driver probes hardware version and satellite-present bits, reads 18 slots and applies the datasheet-interleaved mapping. Device-type register `0x41` is not checked. | `components/as7265x/src/as7265x.c`, `.../tests/host/test_as7265x.c` |
| FR-002 | C host test for bulb/current sequencing; bench current/thermal measurement (not done) | **Implemented (host-tested driver, HIL pending).** White/UV/IR exclusivity, 12–100 mA steps, 50 °C warning and 60 °C cut-off are implemented; thermal behaviour is not measured. | `components/led_control/`, `components/as7265x/src/as7265x.c` |
| FR-003 | Host tests `test_spectral.c`, `test_qc.c`; bench dark/white capture (not done) | **Implemented (host-tested).** Dark → white (same illumination) → sample orchestration, saturation/darkness retries, reflectance guards and QC run in the scan engine. | `components/scan_engine/`, `components/agx_core/src/agx_spectral.c`, `.../agx_qc.c` |
| FR-004 | Host JSON tests; schema validation; transport review | **Implemented (host-tested).** Scan JSON carries raw counts, calibrated values, temperatures, gain, integration, firmware identity and checksum; invalid values are null with a reason. | `components/agx_core/src/agx_scan.c`, `protocol/schemas/scan.json`, `.../tests/host/test_json.c` |
| FR-005 | Protocol tests (14 passed); target build (CI, unverified); device run (none) | **Implemented (contract-tested, target build unverified).** WPA2 SoftAP, mDNS advertisement, REST v1 and `/ws/v1` AGX1 exist in firmware. The ESP-IDF image has not been built locally. | `components/wifi_manager/`, `components/agx_http/`, `components/agx_ws/`, `protocol/openapi/agrinex-soil-v1.yaml` |
| FR-006 | Code review; target build (CI, unverified); host test (none) | **Implemented (target-only code).** LittleFS ring of 64 scans with an index, rebuild and newest-first listing; it cannot run in the host test harness. | `components/agx_storage/` |
| FR-007 | Android JVM tests; device discovery (not run) | **Partial.** Manual address, local-host policy and an honest connection state machine exist. mDNS and QR discovery are not implemented. | `core/net/DeviceConnection.kt`, `.../LocalHostPolicy.kt`, `ui/screens/DeviceScreen.kt` |
| FR-008 | Android JVM tests; UI/instrumentation (none) | **Implemented (JVM-tested, UI unverified).** Sample form, scan capture, progress, QC timeline and Room persistence exist; no instrumentation test. | `ui/screens/NewSampleScreen.kt`, `.../ScanScreen.kt`, `core/data/db/` |
| FR-009 | Android JVM tests; airplane-mode manual test (not run) | **Implemented (JVM-tested).** Room plus a SHA-256 content-addressed raw-scan store preserve provenance across restart; a migration/instrumentation test is missing. | `core/data/RawScanStore.kt`, `.../SoilRepository.kt`, `core/data/db/` |
| FR-010 | Code review; UI test (none) | **Implemented (built, not UI-tested).** The spectrum screen draws exactly 18 points with no interpolation and a raw/reflectance toggle. | `ui/components/SpectrumChart.kt`, `ui/screens/SpectrumScreen.kt` |
| FR-011 | Python pytest (51 passed); Android JVM tests (28 passed) | **Implemented (tested).** Manifest-driven PLSR, 90% uncertainty, Mahalanobis/range domain gate and abstention exist in both Python and Kotlin. The only shipped Android model is a synthetic demo. | `intelligence/soil-spectroscopy/src/agrinex_soil/`, `core/analysis/` |
| FR-012 | PDF code review; snapshot test (none) | **Implemented (built, not snapshot-tested).** Native A4 `PdfDocument` includes provenance, QC, 18-band chart, every parameter record, limitations and raw appendix; no timestamp or random ID is added. | `report/SoilReportGenerator.kt`, `ui/screens/ReportScreen.kt` |
| FR-013 | Code review; round-trip replay (none) | **Partial.** Spectrum CSV and PDF export exist; a combined scan + sample + model JSON bundle is not implemented. | `export/CsvExporter.kt` |
| FR-014 | Python, C host and Kotlin tests | **Implemented (tested in layers).** Invalid, saturated, low-signal, out-of-domain and missing-model paths produce null values with explicit reasons; no system-wide property test. | `components/agx_core/src/agx_qc.c`, `tests/test_domain.py`, `core/analysis/SoilAnalyzer.kt` |
| FR-015 | Architecture review; airplane-mode E2E (none) | **Partial.** The app and device have no cloud dependency and enforce local hosts, but a full airplane-mode workflow has not been exercised. | `core/net/LocalHostPolicy.kt`, `core/data/`, `protocol/simulator/agrinex_sim.py` |

## Non-functional requirements

| ID | How it is verified | Current status | Evidence |
|---|---|---|---|
| NFR-001 | Bench timing of a 3-replicate scan (not run) | **Pending hardware.** The scan engine is sequenced and timed internally, but no device measurement exists. | `components/scan_engine/src/agx_scan_engine.c` |
| NFR-002 | Protocol and host frame tests; fault injection (not run) | **Implemented in layers.** AGX1 CRC, sequence dedupe, resync, bounded WebSocket queue and heartbeat exist; no packet-loss injection on hardware. | `protocol/frames.py`, `components/agx_core/src/agx_frame.c`, `components/agx_ws/` |
| NFR-003 | Local WSL gcc/CMake ctest; CI `firmware-host` and `firmware-idf` jobs | **Implemented (host tests and target build pass).** One CTest target covers nine test translation units; the ESP-IDF application builds for `esp32s3` in CI run `48607413101`. | `hardware/firmware/as7265x-soil-analyzer/tests/host/`, `.github/workflows/soil-analyzer-ci.yml` |
| NFR-004 | Cold-start measurement (not run) | **Pending hardware.** `MainActivity` and navigation exist; cold start was not measured. | `MainActivity.kt`, `ui/AgriNexRoot.kt` |
| NFR-005 | PDF benchmark (not run) | **Pending measurement.** PDF generation exists; the under-10-second target is unverified. | `report/SoilReportGenerator.kt` |
| NFR-006 | Manifest and log audit | **Partial.** No analytics SDK and no upload path; a full static log/telemetry audit has not been performed. | `app/src/main/AndroidManifest.xml`, `core/net/` |

## Success criteria

| ID | How it is verified | Current status | Evidence |
|---|---|---|---|
| SC-001 | Automated UI assertion on evidence class, unit/basis and QC | **Partial.** Every record model carries the fields and the UI renders them; no automated UI test. | `core/protocol/AnalysisModels.kt`, `ui/screens/AnalysisScreen.kt` |
| SC-002 | Property-based tests over invalid inputs | **Partial.** Targeted Python, C and Kotlin tests exist; no property-based system test. | `tests/test_domain.py`, `tests/host/test_qc.c`, `core/analysis/` |
| SC-003 | CI E2E: simulator → app → PDF | **Not met.** CI runs protocol, simulator, analysis, firmware and Android build jobs, but no job launches the app or generates a PDF. | `.github/workflows/soil-analyzer-ci.yml`, `tools/e2e_sim.py` |
| SC-004 | Device → app stored JSON comparison of 18 channels | **Pending hardware.** Schema, vectors and app decoding are tested; no device capture exists. | `protocol/vectors/sample-scan.json`, `core/protocol/ScanModels.kt` |
| SC-005 | Published held-out evaluation for every shipped model | **Partial.** Two synthetic Python runs publish metrics and domain summaries; the Android demo model is synthetic and not validated. | `intelligence/soil-spectroscopy/runs/`, `assets/models/soc-demo-v1.manifest.json` |
| SC-006 | Mid-scan disconnect asserts no complete scan | **Partial.** The state machine and app fetch-on-reconnect logic exist; no disconnect fault-injection test. | `components/agx_core/src/agx_state.c`, `core/net/DeviceConnection.kt` |
| SC-007 | Byte-identical PDFs compared by SHA-256 | **Partial.** The generator adds no timestamp or random ID, but no snapshot test compares hashes. | `report/SoilReportGenerator.kt` |
| SC-008 | Full sample workflow in airplane mode | **Partial.** UI and offline storage exist; not exercised in airplane mode. | `ui/`, `core/data/` |

## Release gates G0–G5

| Gate | Definition | Evidence available | Status |
|---|---|---|---|
| **G0** | Contracts, spec, plan and tasks frozen | Schemas, OpenAPI, AGX1 layout, golden vectors, 14 protocol tests, spec package | **Evidenced; formal sign-off not recorded.** |
| **G1** | Sensor identified and scan repeatability on hardware | Host-tested driver and the `docs/BRINGUP.md` checklist | **Open.** No board, sensor or repeatability dataset. |
| **G2** | CI end-to-end simulator → app → PDF | Protocol E2E, Android build and JVM tests | **Open.** No instrumentation or PDF E2E. |
| **G3** | Model evaluation with held-out metrics and domain statistics | Two synthetic Python runs with metrics, manifests and dataset cards | **Open for real data.** Only synthetic pipeline validation. |
| **G4** | Paired laboratory validation | None | **Open / external dependency.** |
| **G5** | Field pilot | None | **Open / external dependency.** |

## Known unverified claims

1. **“The ESP-IDF image builds.”** Evidenced by CI run `48607413101` for
   ESP32-S3. It has never been flashed or booted.
2. **“The firmware host tests pass.”** They pass locally under WSL gcc/CMake
   and in CI. They prove portable logic, not optics or timing.
3. **“The Android app builds and its tests pass.”** This is evidenced locally
   and in CI: compile, 28 JVM tests and debug APK passed. It does not prove
   runtime behaviour on a phone.
4. **“CI is green.”** All five jobs passed in run `48607413101`. Green means
   protocol, analysis, host tests, target build and Android build; it does not
   include a device, instrumented UI test or PDF snapshot.
5. **“All 18 channels are mapped correctly.”** The interleaved mapping now
   matches the datasheet and the host test asserts it. Optical alignment and
   labelling must still be confirmed at G1.
6. **“A scan completes in under 60 s.”** No device timing exists.
7. **“Cold start is under 5 s” / “PDF is under 10 s.”** Code exists; neither was
   measured.
8. **“Models estimate organic carbon, clay or pH.”** The only executed models
   use synthetic targets; clean-run R² = 1.0 is a construction artefact. The
   Android demo model is explicitly not validated.
9. **“Reports are deterministic.”** By construction they omit timestamps, but
   no byte-identical comparison exists.
10. **“The simulator E2E covers the app and report.”** It validates simulator
    payloads only.
11. **“The system works offline.”** No airplane-mode workflow has been run.
12. **“Discovery is implemented.”** Only manual IP entry exists; mDNS/QR are
    missing.
13. **“The 18x8 matrix measures pH, nutrients, metals or microbes.”** The
    matrix is an instrument fingerprint of raw counts under eight LED states.
    Only derived ratios and brightness indices are computed; laboratory
    parameters are listed as not measured, with min/max “not established”
    unless a validated source exists.
