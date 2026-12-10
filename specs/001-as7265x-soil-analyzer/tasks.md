# Tasks: AS7265x Wi-Fi Soil Analyser

Legend: `[P]` can run in parallel with other `[P]` tasks in the same phase.
Owner agents: **F** firmware, **M** mobile, **A** analysis, **D** docs/QA.
Every task ends with tests passing or an explicit "not runnable locally" note.

## Phase 0 — Contracts and specs (done)

- [x] T001 Constitution v1.0.0 (local `.specify/memory/constitution.md`; the workspace stays local by owner decision)
- [x] T002 Feature spec, plan, research, data model
- [x] T003 JSON Schemas: device, scan-request, scan, parameter-record, model-manifest, error
- [x] T004 OpenAPI v1 + REST contract doc
- [x] T005 AGX1 frame codec + documented layout + hex vector
- [x] T006 Deterministic simulator + golden vectors
- [x] T007 Contract tests (14 passing)

## Phase 1 — Firmware (owner F)

- [x] T010 [P] Project skeleton: `CMakeLists.txt`, `sdkconfig.defaults`, `partitions.csv`, component layout
- [x] T011 [P] `agx_core`: CRC32, AGX1 encode/decode/resync, hex vector test
- [x] T012 [P] `agx_core`: reflectance + QC (saturation, low signal, white delta, validity)
- [x] T013 [P] `agx_core`: scan state machine (idle/warmup/capturing/complete/abort/error), duplicate-start rejection
- [x] T014 [P] `as7265x`: I2C driver (virtual registers, gain, integration, LED current, temperature, calibrated/raw reads)
- [x] T015 [P] `led_control`: white/UV/IR sequencing, duty/current limits, thermal cutoff, inter-scan cooldown
- [x] T016 [P] `scan_engine`: dark → white → N replicates, virtual channel ordering, averaging, raw retention
- [x] T017 [P] `wifi_manager`: SoftAP + mDNS `agrinex-soil.local`, station-mode stub off by default
- [x] T018 [P] `agx_http`: REST v1 handlers with schema-shaped JSON, error codes, no-store
- [x] T019 [P] `agx_ws`: AGX1 server, heartbeat, progress/completion frames
- [x] T020 [P] `agx_storage`: NVS calibration/identity, LittleFS scan ring buffer, checksums
- [x] T021 [P] `agx_diag`: counters, fault codes, LED hours, I2C/Wi-Fi error stats (implemented in `agx_device` diagnostics)
- [x] T022 [P] `main`: boot, watchdog, power-on self-test, safe defaults, factory reset button
- [x] T023 [P] Host tests: frame vectors, reflectance/QC edge cases, state machine, JSON writer
- [ ] T024 Board docs: pinmap, power budget, thermal, enclosure/optical geometry, bring-up checklist (wiring/optics in README and `docs/BRINGUP.md`; measured power budget pending)
- [x] T025 [P] `tools/modbus_simulator` not required for this sensor; skip (documented)

**Status 2026-12-10:** source complete; host tests and ESP-IDF compile are CI-only
because no local C toolchain was available. No hardware has been tested.

**Acceptance**: `ctest` green; firmware compiles with ESP-IDF 5.x (or documented
unavailability); no fabricated values; LED thermal guard covered by tests.

## Phase 2 — Android app (owner M)

- [x] T030 [P] Gradle project: Kotlin 2.1, Compose, SDK 35, min 29, version catalog
- [x] T031 [P] Design system: theme, tokens, evidence-class badges, dark mode
- [x] T032 [P] Navigation: Home, Device, Scan, Spectrum, History, Report, Settings
- [x] T033 [P] Networking: OkHttp REST client, kotlinx.serialization models mirroring schemas
- [x] T034 [P] AGX1 WebSocket client with sequence/dedup/resync, JVM tests
- [ ] T035 [P] Device discovery: manual IP fallback and connection state machine done; mDNS `_agrinex-soil._tcp` not implemented
- [x] T036 [P] Room: Device, Sample, Scan, Channel, ParameterRecord, LabResult + migrations
- [x] T037 [P] Scan flow: context form, dark/white prompts, progress, retry/abort, offline queue
- [x] T038 [P] Spectrum screen: 18-point chart, dark/white overlays, raw/reflectance toggle, CSV export
- [x] T039 [P] Analysis: load model manifest, PLSR inference, domain check, uncertainty display
- [x] T040 [P] Parameter catalogue UI: measured / estimated / lab / not_measured sections with reasons
- [x] T041 [P] PDF report: provenance, spectra, QC, parameter table, limitations, lab appendix
- [ ] T042 [P] Export: spectrum CSV and PDF done; combined JSON bundle not implemented
- [ ] T043 [P] Settings: language (en/hi) and device address done; units and data-retention controls pending
- [ ] T044 [P] Unit tests: frame codec, reflectance and domain gating done (28 tests); PDF content assertions pending
- [ ] T045 Accessibility + offline/permission-denied/detach states: offline and honest error states done; accessibility audit pending

**Acceptance**: `./gradlew testDebugUnitTest` green (when SDK available); every
estimate shows model_id + uncertainty; invalid values render as "not measured".

## Phase 3 — Analysis package (owner A)

- [x] T050 [P] Package skeleton `intelligence/soil-spectroscopy` (pyproject, src layout)
- [x] T051 [P] `channels`: 18 centres/FWHM, Gaussian response, convolution of continuous spectra
- [x] T052 [P] `ossl`: loader for OSSL/ICRAF CSV exports, column mapping, licence/provenance metadata
- [x] T053 [P] `simulate`: continuous → 18-band simulation, noise model, missing-band handling
- [x] T054 [P] `preprocess`: Savitzky–Golay, SNV, MSC, outlier flags (no leakage across splits)
- [x] T055 [P] `plsr`: NIPALS implementation, cross-validation, per-target model export
- [x] T056 [P] `evaluate`: R², RMSE, bias, RPD, residual plots data, subgroup errors, coverage
- [x] T057 [P] `manifest`: emit `model-manifest.json`, checksum coefficients, limitations text
- [x] T058 [P] `cli`: simulate, train, evaluate, export; deterministic seeds
- [x] T059 [P] Tests: convolution identity, PLSR on synthetic linear data, manifest schema, domain gate (51 passing)
- [x] T060 [P] Docs: how to obtain OSSL data, licence review, retraining, acceptance thresholds
- [ ] T061 Baseline experiment: SOC + clay + pH models on simulated 18-band data with honest metrics (SOC clean/noisy runs done; clay/pH pending)

**Acceptance**: `pytest` green; no model claims beyond tested domain; metrics and
training data licences embedded in every manifest.

## Phase 4 — Documentation and parameter catalogue (owner D)

- [x] T070 [P] `docs/v0.3/soil-parameters/CATALOG.md`: 60+ parameters, unit/basis, method, evidence class, device role
- [x] T071 [P] `docs/v0.3/soil-parameters/METHODS.md`: reference methods (SHC, ISRIC, ISO/EPA), citations
- [x] T072 [P] `docs/v0.3/AS7265X_DEVICE_GUIDE.md`: optics, calibration, sample prep, limitations
- [x] T073 [P] `docs/v0.3/CALIBRATION_PROTOCOL.md`: dark/white cadence, lab pairing, transfer, drift
- [x] T074 [P] Update README/ROADMAP links to spec 001 and branch status
- [x] T075 [P] Checklist `checklists/requirements.md` and traceability to FR/SC
- [x] T076 [P] Test strategy: unit/host/SIL/E2E/HIL matrix and release gates (`docs/v0.3/SOIL_ANALYZER_TEST_MATRIX.md`)

## Phase 5 — Integration, CI and release (owner D + all)

- [x] T080 CI workflow: protocol tests, analysis tests, firmware host tests (ubuntu), Android build (optional job)
- [x] T081 End-to-end simulator test script `tools/e2e_sim.py`: scan → validate → report inputs
- [ ] T082 Root `AGENTS.md` note for multi-agent scopes (if not present)
- [ ] T083 Security/privacy review: SoftAP threat model, no telemetry, data-at-rest
- [ ] T084 Licence/SBOM manifest for OSSL, Kotlin deps, Espressif components
- [x] T085 Final audit: `guard-audit.sh`, conventional commits, PR text, no agent files tracked

## Matrix and batch tasks (AMENDMENT-001)

- [x] T086 [F] Eight illumination states, multi-bulb control, ambient and JSON label
- [x] T087 [P] Protocol illumination enum, simulator states, regenerated vectors
- [x] T088 [M] Batch capture (10–15 samples x 8 states), matrix aggregation, 18x8 view, deterministic PDF
- [ ] T089 [A] Derived-feature Python parity and calibration study plan
- [ ] T090 [D] Update user guide with batch workflow and matrix limits

## Explicit non-goals for this increment

Heavy-metal quantification, microbial counts, universal NPK claims, fertilizer
prescription, 350–2500 nm coverage, cloud sync, iOS, BLE provisioning.
