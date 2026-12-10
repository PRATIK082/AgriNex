# Requirements Checklist — AS7265x Wi-Fi Soil Analyser (001)

**Date:** 2026-12-10
**Scope:** traceability for FR-001…FR-015, NFR-001…NFR-006 and SC-001…SC-008.
**Status of this review:** source and document inspection only.

> **Honesty statement.** In this review the firmware was **not compiled**, the
> Android app was **not built**, and **no hardware was tested**. The only
> automated checks run locally were the Python suites:
>
> - `protocol/tests`: **14 passed**
> - `intelligence/soil-spectroscopy/tests`: **51 passed**
>
> Everything else below is based on reading source, schemas and CI configuration.
> A path or a test file existing is not evidence that it builds, runs on target,
> or meets the requirement in the field.

## Status vocabulary

| Status | Meaning |
|---|---|
| **Implemented (code, unbuilt)** | Source exists and was inspected; not compiled or executed in this review. |
| **Partial (code, unbuilt)** | Some source exists, but a required integration, UI, transport or test is missing. |
| **Specified only** | Contracts, schemas or prose exist; no working implementation. |
| **Pending hardware** | Cannot be verified without a device, reference materials or a laboratory. |
| **Not met** | The end-to-end success criterion is not satisfied by the current repository. |

## Functional requirements

| ID | How it is verified | Current status | Evidence |
|---|---|---|---|
| FR-001 | C host test (`test_as7265x.c`); code review; HIL bring-up at gate G1 | **Partial (code, unbuilt).** The portable driver reads 18 slots from three devices at `0x49` and probes hardware version plus satellite-present bits. No boot/main integration exists, and the device-type register (`0x41`) is not checked. | `hardware/firmware/as7265x-soil-analyzer/components/as7265x/src/as7265x.c`, `.../include/as7265x.h`, `.../tests/host/test_as7265x.c` |
| FR-002 | C host test for bulb/current sequencing; bench current and thermal measurement (not done) | **Partial (code, unbuilt).** White/UV/IR selection, current limits and a thermal cut-off exist in the ESP-IDF layer; the `agx_core` scan engine that would call them does not exist. | `hardware/firmware/as7265x-soil-analyzer/components/led_control/`, `.../components/as7265x/src/as7265x.c` |
| FR-003 | C host tests `test_spectral.c` and `test_qc.c`; bench dark/white capture (not done) | **Partial (code, unbuilt).** The reflectance formula and QC rules (white-delta threshold, saturation, low signal, out-of-range) are implemented in portable C; dark → white → sample capture orchestration is absent. | `.../components/agx_core/src/agx_spectral.c`, `.../src/agx_qc.c`, `.../tests/host/test_spectral.c`, `.../test_qc.c` |
| FR-004 | C host JSON test; protocol schema validation (`scan.json`); transport test (none) | **Partial (code, unbuilt).** The scan record and canonical JSON include raw counts, calibrated values, temperatures, gain, integration and firmware identity. No REST/WebSocket transmit path exists, and storage is not host-tested. | `.../components/agx_core/include/agx_core/agx_scan.h`, `.../src/agx_scan.c`, `protocol/schemas/scan.json`, `.../tests/host/test_json.c` |
| FR-005 | Protocol contract tests (14 passed); OpenAPI review; firmware server test (none) | **Specified only** for the firmware. The protocol package defines REST, WebSocket/AGX1 and schemas; there is no Wi-Fi manager, HTTP server or WebSocket server component in the firmware tree. | `protocol/README.md`, `protocol/openapi/agrinex-soil-v1.yaml`, `protocol/binary/AGX1.md`, `protocol/frames.py`, `protocol/tests/test_frames.py` |
| FR-006 | Code review; ESP-IDF integration test (none); host test (none) | **Partial (code, unbuilt).** A SPIFFS-backed immutable-scan store and index ring exist, but are not integrated into an application or exercised by host tests. | `hardware/firmware/as7265x-soil-analyzer/components/agx_storage/include/agx_storage.h`, `.../src/agx_storage.c` |
| FR-007 | Android unit/UI test (none); simulator E2E does not exercise the app | **Specified only** for discovery/QR. A connection state machine and local-host policy exist, but there is no mDNS/QR implementation and no UI. | `platform/mobile/android/apps/soil-analyzer/app/src/main/kotlin/com/agrinex/soil/core/net/DeviceConnection.kt`, `.../LocalHostPolicy.kt`; `app/src/main/AndroidManifest.xml` |
| FR-008 | Android UI/instrumentation test (none); manual workflow (not run) | **Specified only.** Room entities for samples/scans exist; there is no sample form, scan capture screen or QC presentation. | `.../core/data/db/Entities.kt`, `.../Daos.kt`; spec §User Story 3 |
| FR-009 | Android unit/instrumentation test (none); airplane-mode manual test (not run) | **Partial (code, unbuilt).** Room entities/DAOs and a content-addressed raw-scan store exist; no app UI or migration test proves the offline provenance workflow. | `.../core/data/RawScanStore.kt`, `.../core/data/SoilRepository.kt`, `.../core/data/db/` |
| FR-010 | UI/chart test (none); UI review (no chart code) | **Specified only.** The protocol schema fixes exactly 18 channels, but no plotting code exists to verify “no interpolation”. | `protocol/schemas/scan.json`, spec §User Story 2 |
| FR-011 | Python pytest (51 passed locally); Android unit tests (none); manifest validation review | **Implemented in code (Python tested locally; Android unbuilt).** Python applies manifest-driven PLSR, uncertainty and a Mahalanobis/range domain gate with abstention. Kotlin mirrors manifest validation, PLSR inference and domain checks. The only Android model asset is explicitly a synthetic demo. | `intelligence/soil-spectroscopy/src/agrinex_soil/plsr.py`, `.../domain.py`, `.../manifest.py`; `platform/mobile/android/apps/soil-analyzer/app/src/main/kotlin/com/agrinex/soil/core/analysis/SoilAnalyzer.kt`, `.../ModelValidator.kt` |
| FR-012 | Deterministic PDF snapshot test (none); PDF benchmark (none) | **Specified only.** No PDF library, report module or PDF test exists. The catalogue and report requirements are documents only. | `docs/v0.3/soil-parameters/CATALOG.md`, spec §User Story 5 |
| FR-013 | Export unit test (none); round-trip replay (none) | **Specified only.** There is no CSV/JSON export implementation in the app or analysis package beyond internal run artifacts. | spec §User Story 6, `protocol/schemas/` |
| FR-014 | Python domain/abstention tests (passed); C QC tests (not compiled); Android analyzer review | **Partial (code, unbuilt).** The C core suppresses invalid reflectance, the Python domain gate abstains, and the Kotlin analyzer emits `not_measured` with a reason. There is no end-to-end property test across all missing/invalid/saturated/out-of-domain inputs. | `.../components/agx_core/src/agx_spectral.c`, `.../agx_qc.c`, `.../tests/host/test_spectral.c`; `intelligence/soil-spectroscopy/tests/test_domain.py`; `.../core/analysis/SoilAnalyzer.kt` |
| FR-015 | Airplane-mode E2E test (none); architecture review | **Specified only.** The design is local-first, but neither the device server nor the app workflow exists to demonstrate operation without internet. | spec §Assumptions, `.../core/net/LocalHostPolicy.kt`, `protocol/simulator/agrinex_sim.py` |

## Non-functional requirements

| ID | How it is verified | Current status | Evidence |
|---|---|---|---|
| NFR-001 | Bench timing of a 3-replicate scan (not run) | **Pending hardware.** No scan engine exists to time. | `specs/001-as7265x-soil-analyzer/plan.md` (performance goals), spec NFR-001 |
| NFR-002 | Protocol frame tests (14 passed locally); C frame tests (not compiled); loss/corruption fault injection (not run) | **Partial (code, unbuilt).** AGX1 framing and CRC32 are implemented and protocol-tested. Firmware-side retry/resync counters and the WebSocket transport are not implemented. | `protocol/binary/AGX1.md`, `protocol/frames.py`, `protocol/tests/test_frames.py`, `.../components/agx_core/src/agx_frame.c`, `.../tests/host/test_frames.c` |
| NFR-003 | Host CMake/CTest target; CI `firmware-host` job | **Partial (code, unbuilt).** A host CMake project builds `agx_core` + `as7265x` and eight test translation units. It was **not compiled in this review**, and the CI run result is not recorded in the repository. The ESP-IDF application itself has no root `CMakeLists.txt`. | `hardware/firmware/as7265x-soil-analyzer/tests/host/CMakeLists.txt`, `.github/workflows/soil-analyzer-ci.yml` |
| NFR-004 | Instrumented cold-start measurement on a mid-range phone (not run) | **Pending hardware.** There is no `MainActivity` or device-ready screen to measure. | `platform/mobile/android/apps/soil-analyzer/app/src/main/AndroidManifest.xml` (references a missing `.MainActivity`) |
| NFR-005 | PDF generation benchmark (not run) | **Specified only.** No PDF generation code exists. | spec NFR-005 |
| NFR-006 | Log/telemetry audit and static scan (not performed) | **Specified only / unverified.** The manifest declares Wi-Fi permissions but no analytics SDK; there is no logging/telemetry implementation to audit end-to-end. | `platform/mobile/android/apps/soil-analyzer/app/src/main/AndroidManifest.xml`, spec NFR-006 |

## Success criteria

| ID | How it is verified | Current status | Evidence |
|---|---|---|---|
| SC-001 | Automated UI test asserting evidence class, unit/basis and QC on every displayed value | **Not met.** `ParameterRecord` carries the fields, but there is no UI or UI test. | `.../core/protocol/AnalysisModels.kt`, `docs/v0.3/soil-parameters/CATALOG.md` |
| SC-002 | Property-based tests over missing, invalid, saturated and out-of-domain inputs | **Partial.** Targeted Python and C unit tests exist; no property-based or system-wide test exists. | `intelligence/soil-spectroscopy/tests/test_domain.py`, `.../tests/host/test_qc.c`, spec SC-002 |
| SC-003 | CI E2E: simulator → app → PDF | **Not met.** The CI workflow runs protocol tests, `tools/e2e_sim.py`, analysis tests, firmware host tests and an Android build. `e2e_sim.py` stops at simulator payloads; it does not run the app or produce a PDF. | `.github/workflows/soil-analyzer-ci.yml`, `tools/e2e_sim.py` |
| SC-004 | Device → app → stored JSON comparison of all 18 raw channels | **Pending hardware.** Protocol vectors and schemas exist; no device or app capture path was exercised. | `protocol/vectors/sample-scan.json`, `protocol/tests/test_contract.py` |
| SC-005 | Published evaluation report with held-out metrics and domain statistics for every shipped model | **Partial.** The two Python runs contain held-out metrics and domain summaries, but they are synthetic. The Android demo model embeds synthetic metrics and is not derived from a run report. No real-data model is shipped. | `intelligence/soil-spectroscopy/runs/synthetic-clean-oc/evaluation.json`, `.../synthetic-noisy-oc/evaluation.json`, `.../assets/models/soc-demo-v1.manifest.json` |
| SC-006 | Mid-scan disconnect test asserting no stored `complete` scan | **Not met.** A scan state machine exists, but there is no transport or disconnect fault-injection test. | `.../components/agx_core/src/agx_state.c`, `.../tests/host/test_state.c`, spec SC-006 |
| SC-007 | Byte-identical PDFs compared by SHA-256 | **Not met.** No PDF implementation exists. | spec SC-007 |
| SC-008 | Full sample workflow in airplane mode | **Not met.** No UI/Navigation workflow exists. | spec SC-008 |

## Release gates G0–G5

| Gate | Definition (from `plan.md` / `tasks.md`) | Evidence available | Status |
|---|---|---|---|
| **G0** | Contracts, constitution, spec, plan and tasks frozen | `spec.md`, `plan.md`, `tasks.md`, JSON Schemas, OpenAPI, AGX1 layout, golden vectors, 14 protocol tests | **Partially evidenced.** Documents and contract tests exist; no formal freeze/sign-off is recorded. |
| **G1** | Sensor identified and scan repeatability demonstrated on hardware | Portable driver and host-test sources only | **Open.** No hardware, no bench measurements, no repeatability dataset. |
| **G2** | CI end-to-end simulator → app → PDF | CI workflow and simulator E2E exist; app UI and PDF do not | **Open.** The workflow does not exercise an app or PDF. |
| **G3** | Model evaluation report with held-out metrics and domain statistics | Two synthetic Python runs with metrics, manifests and dataset cards | **Open.** Only synthetic pipeline validation; no real OSSL or field model report. |
| **G4** | Lab-paired validation with an external soil laboratory | None | **Open / external dependency.** No paired lab data exists in the repository. |
| **G5** | Field pilot | None | **Open / external dependency.** No field trial or agronomic validation. |

## Known unverified claims

The following claims appear in the repository or in feature documents but are
**not proven** by the current evidence:

1. **“Firmware builds with ESP-IDF 5.x.”** There is no root `CMakeLists.txt`
   or `sdkconfig.defaults`, and `main/` is empty; nothing was compiled in this
   review. Only a host CMake target for `agx_core` and `as7265x` is present.
2. **“Firmware host tests pass.”** Eight test translation units and a CTest
   target exist, but they were not compiled or run here; the CI job result is not
   recorded in the repository.
3. **“The Android app builds and its tests pass.”** The app has no `MainActivity`
   source despite `AndroidManifest.xml` referencing `.MainActivity`, no unit or
   instrumentation tests, and no verified Gradle build.
4. **“CI is green.”** `.github/workflows/soil-analyzer-ci.yml` is configured for
   protocol, analysis, firmware-host and Android jobs, but no run result or badge
   is stored in the repository.
5. **“All 18 channels are read and mapped correctly.”** The firmware header
   assigns slots 12–17 to AS72651 and labels them “730–940 nm”. The AS7265x
   datasheet allocation is mixed: AS72651 registers R–W are
   610/680/730/760/810/860 nm, while AS72652 registers K/L are 900/940 nm. As
   written, the firmware would mislabel the upper half of the spectrum and place
   900/940 at slots 10/11. This is a firmware defect, not a documentation typo;
   it is unverified on hardware and inconsistent with
   `docs/v0.3/AS7265X_DEVICE_GUIDE.md`. The guide's table matches the datasheet
   and should not be changed to match the firmware; fix the firmware and verify
   the mapping at G1.
6. **“A scan completes in under 60 s.”** No scan orchestration or device timing
   exists.
7. **“App cold start is under 5 s” / “PDF generation is under 10 s.”** No UI and
   no PDF code exist to measure.
8. **“Models estimate organic carbon, clay or pH.”** The only executed models are
   trained on synthetic data whose targets are affine functions of latent scores.
   The clean run’s R² = 1.0 is a construction artefact, not soil performance. No
   OSSL spectra, local calibration or paired laboratory data were used.
9. **“The Android demo model is validated.”** `soc-demo-v1.manifest.json` labels
   its coefficients as synthetic and not trained on measured soil spectra.
10. **“The simulator E2E covers the app and report.”** `tools/e2e_sim.py` drives
    the Python simulator and validates JSON payloads; it does not launch the
    Android app, run inference or generate a PDF.
11. **“Reports are deterministic.”** No PDF implementation or SHA-256 comparison
    exists.
12. **“The system works offline.”** The architecture is local-first, but no
    device server or app workflow was exercised in airplane mode.
13. **“WPA2 SoftAP, mDNS, REST and WebSocket are implemented.”** Only the
    protocol contract, Python simulator and C frame codec exist; the firmware
    Wi-Fi/HTTP/WebSocket components do not.
