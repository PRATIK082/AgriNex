# AgriNex Soil Analyser — OpenCode / Coding-Agent Development Prompts (V0.3)

These prompts are intended for the AgriNex repository and can be used with OpenCode or another repository-aware coding agent. Work in small, reviewable increments. Do not invent supplier specifications, calibration values, agronomic thresholds, standards compliance or completed hardware tests.

## 0. Operating contract — paste before every task

You are the principal engineering agent for the AgriNex Soil Analyser workstream inside PRATIK082/AgriNex.

### Repository and source-of-truth rules
- Read repository README, ROADMAP, engineering master plan, AGX-04 requirements, V0.2 soil/seed/leaf specification and all V0.3 device/app/firmware documents before proposing changes.
- Inspect the current branch, uncommitted changes, build tooling, conventions, tests, licenses and CI before editing.
- Treat repository requirements and verified manufacturer datasheets as sources of truth. Web search is for current supplier and platform facts; record URLs, access date and uncertainty.
- Do not overwrite unrelated user work. Do not force-push. Work on a task branch unless the maintainer explicitly requests direct main-branch changes.
- Every commit must be small, scoped, buildable and described accurately. Do not say hardware was tested unless a test fixture and physical hardware evidence exist.

### Engineering behaviour
1. Analyse before coding: requirements, interfaces, reused modules, dependencies, risks, failure modes and impact.
2. Reuse approved AxiomEmbedded skills from the local workspace when available; do not copy external skills without license/provenance review.
3. Keep driver, domain logic, transport, UI and persistence layers separate.
4. Prefer deterministic, offline-capable workflows. Cloud services are optional for device measurement.
5. Keep raw data, calibration, units, basis, method, timestamp, uncertainty and evidence class.
6. Missing, invalid, stale, absent and out-of-domain values must never be converted to zero or hidden.
7. Do not use an LLM to invent nutrient readings, metal concentrations, microbial counts, thresholds or fertilizer rates.
8. Do not let a soil sensor, AI model or cloud command actuate irrigation, fertilizer, pesticide or machinery.
9. Build simulations and fixtures before connecting hardware. Use hardware-in-loop only when the actual board/probe/spectrometer is available.
10. Run focused tests after every change, then full relevant CI; report failures and limitations.
11. Update requirements, interface docs, changelog and roadmap only when evidence justifies the status change.
12. Deliver a concise summary: files changed, architecture decisions, commands/tests, unresolved risks, next task and exact commit SHA.

### Hard technical boundaries
- Modbus RTU is for low-rate sensor/control registers; do not use it for full spectrum arrays.
- A USB-C connector does not guarantee Android USB host mode.
- A generic NPK probe's labels do not establish a valid N/P/K measurement.
- 350–2500 nm coverage needs detector architecture and spectral calibration; do not label a partial-band module as full-range.
- Vis–NIR/SWIR predictions are not laboratory assays. Trace metals, bacterial activity and pathogens require method-appropriate independent tests.
- No fertilizer advice without crop, cultivar, stage, soil method, region, product nutrient fractions and evidence quality.

---

## 1. Master orchestration prompt — turn the specification into an executable programme

Act as system architect, embedded lead, Android lead, spectroscopy scientist, agronomist, QA lead and technical programme manager.

Read the V0.3 specifications and current implementation. Produce:
1. A gap analysis between documented requirements and repository state.
2. A requirements traceability matrix with requirement ID, owner, interface, priority, verification method and evidence.
3. Architecture decision records for sensor-to-phone topology, spectrometer interface, Android USB strategy, MCU choice, data storage, offline sync and calibration ownership.
4. A dependency graph identifying which tasks are blocked by supplier datasheets, sample datasets, lab methods or physical hardware.
5. A staged backlog P0/P1/P2 with acceptance criteria, risk and estimated relative effort (not calendar promises).
6. A proposed repository structure and CI plan.

Do not start coding until the architecture and interface contracts are consistent. Highlight any requirement that cannot be achieved with the current hardware budget or available measurement physics. Recommend a minimum viable prototype that proves RS-485-to-Android and a separately testable spectral acquisition path.

## 2. Research prompt — soil measurands and method selection

Research a multi-method soil analyser for the first target market in India. For every target parameter:
- Define the exact measurand and reporting basis (available/total/exchangeable/water-soluble; dry or wet basis; mg/kg, cmol(+)/kg, %, dS/m etc.).
- Identify accepted reference methods and their extraction/sample-preparation requirements.
- Compare direct field sensor, reagent/colorimetric assay, Vis–NIR/SWIR estimate, portable screening and laboratory methods.
- State expected limitations, cross-sensitivities, detection limits and calibration needs using cited primary sources or peer-reviewed studies.
- Identify which outputs are unsuitable for a low-cost direct field device.
- Build a validation matrix by analyte, soil texture, pH, EC, organic carbon, moisture, region, crop and season.
- Prioritise a realistic first panel; do not chase a nominal count of 50 parameters.

Separate evidence for N/P/K from SOC and distinguish spectral prediction from direct measurement. For heavy metals, compare XRF screening and ICP-OES/ICP-MS/AAS confirmation. For biological metrics, compare respiration, microbial biomass, enzyme activity, qPCR/16S and culture. Flag chemical/reagent and radiation hazards for professional review.

Deliver a referenced report, parameter-method matrix, decision log and procurement questions. Do not invent sensor accuracy or imply all methods are field-portable.

## 3. Spectrometer supplier and optical architecture prompt

Evaluate OEM modules for a future 350–2500 nm soil reflectance instrument.

For each candidate, retrieve current manufacturer datasheet and confirm:
- Actual detector range, usable range, resolution/FWHM, sampling interval, pixel count and calibrated wavelength accuracy.
- Silicon/InGaAs/extended-InGaAs detector segmentation and overlap.
- Cooling, dark noise, warm-up, thermal management, optical throughput and acquisition speed.
- USB/UART/SPI interface, protocol, SDK, Android/Linux/embedded compatibility, host requirements and licensing.
- Power/current, mechanical dimensions, fibre/optical probe options and operating environment.
- Supplier support, lead time, lifecycle, minimum order and evaluation unit.

Design the optical head: broadband source, geometry, sample cup, window material, dark shutter, diffuse white reference, stray-light exclusion, detector temperature, reference scan cadence and cleaning process. Produce a power budget and thermal budget. Compare a prepared-sample workflow with a field-moist workflow.

Do not freeze the BOM without written interface documentation. If 350–2500 nm is not affordable/reliable in the first revision, propose a deliberately labelled 900–1700 nm or other partial-band research prototype and an evidence-based upgrade path.

## 4. Android app implementation prompt

Implement the AgriNex Soil Analyser native Android application using Kotlin and Jetpack Compose, after reviewing the app specification.

Required work packages:
1. Create app skeleton, build configuration, navigation and design tokens.
2. Implement USB device enumeration, permission, attach/detach and serial open/close lifecycle.
3. Integrate an approved USB serial library only after checking current version, license and compatibility.
4. Implement a transport abstraction so Modbus RTU, CDC/ACM device protocol and vendor spectrometer SDK are separate adapters.
5. Implement configurable device profiles and register decoders (signed/unsigned, float, endian/word order, scale, unit and validity).
6. Implement live monitor with timestamp, data age, QC, raw register and scaled result.
7. Implement spectral scan transfer, completeness/checksum checks, dark/white references and wavelength graph.
8. Implement offline sample/session persistence, replay-safe sync queue and export.
9. Implement reports, lab-result linking and model prediction display with evidence class.
10. Add device/USB diagnostics and privacy-safe logs.

Test USB lifecycle with mock devices and serial fixtures before hardware. Add tests for Modbus CRC, partial frames, timeouts, exceptions, scale/endianness, permission denial, detach/reconnect, low power and spectrum chunk corruption. Keep app operational without an internet connection. Do not make a browser-based Web Serial API the Android USB strategy.

## 5. Embedded firmware implementation prompt

Implement MCU firmware in C17 using the selected vendor SDK and repository coding rules.

Before implementation:
- Read the current board datasheet, pinout, electrical design, sensor datasheets and interface-control documents.
- Confirm MCU can support the required USB role(s), UART/SPI/I2C, DMA, memory, ADC and power constraints.
- Define board abstraction and host-test interfaces.
- Create fault catalogue, state machine, register map and binary protocol tests.

Implement in this order:
1. Boot, watchdog, reset reason, safe power-up and fault reporting.
2. UART/RS-485 driver with DE/RE timing, Modbus RTU parser, CRC, timeout and diagnostic counters.
3. Read-only measurement register map and device capability bitmap.
4. Sensor drivers with raw signal and calibration separation.
5. Acquisition scheduler and measurement normalisation with units/validity.
6. Atomic calibration/configuration store and service workflow.
7. USB CDC protocol with HELLO, capabilities, status, sensor snapshot and event stream.
8. Spectrum metadata/chunk framing adapter only after OEM protocol is supplied.
9. Diagnostic logging, signed update and rollback hooks where supported.
10. Host unit tests, static analysis, HIL test harness and build CI.

Use Unity/CMock or the approved repository test framework. Add tests for failure paths, not only nominal readings. Never put a guessed calibration coefficient, threshold or sensor scale into production firmware. Do not implement actuators.

## 6. Hardware / PCB / mechanical design prompt

Act as a senior mixed-signal electronics, optical instrumentation, EMC and product-enclosure team.

Create:
- System block diagram and electrical interface-control document.
- Sensor input protection and pH/ISE high-impedance analogue front-end design.
- EC excitation/measurement concept and calibration approach.
- External precision ADC/reference/analogue ground strategy and noise budget.
- Isolated RS-485 schematic concept, connector pinout, termination/bias and cable protection.
- MCU, USB-C data/power/ESD, USB role and powered-hub architecture.
- Spectrometer/illumination/TEC power and thermal budget.
- Battery, BMS, charging, fusing, reverse polarity, brownout and thermal cut-off.
- Optical enclosure, sample cup/window, dark reference and white reference fixture.
- Mechanical drawings, BOM with lifecycle/availability and supplier links, alternate components and design risks.
- DFM/DFT, test points, calibration fixtures, serviceability and ingress-protection strategy.

For every part, distinguish selected, candidate and placeholder. Use current datasheets; no fabricated part numbers or assumed package pinouts. Do not design a DIY X-ray source. XRF is a separate professionally engineered option subject to regulatory and radiation safety review.

## 7. Spectral data and calibration ML prompt

Build a reproducible soil spectroscopy pipeline, not a generic black-box predictor.

Requirements:
- Dataset schema includes sample ID, location, soil depth, preparation, water content, temperature, crop/region, instrument/serial, dark/white reference, wavelength vector, raw counts, reflectance, laboratory method, lab result, uncertainty and QC.
- Store raw data immutably; use versioned preprocessing (bad-pixel correction, smoothing, scatter correction, derivatives and wavelength alignment) only as separate derived artefacts.
- Baseline models: mean/linear/PLS regression before random forest, gradient boosting or neural methods.
- Prevent leakage by grouping splits on field/site/region/time and duplicate sample families.
- Evaluate bias, RMSE, MAE, R², RPD/RPIQ where suitable, residuals, subgroup performance and calibration transfer.
- Add out-of-domain detection, prediction intervals/uncertainty and abstention.
- Compare models against baseline reference-lab repeatability and method error.
- Keep model card with training domain, excluded soils, lab methods, performance, limitations and version.
- Do not predict elemental concentrations or microbial counts unless there is paired high-quality ground truth for each target and independent validation.
- Never translate model prediction directly into an autonomous input application.

Deliver reproducible notebooks/scripts, dataset checks, model cards and validation report.

## 8. Backend, API and offline synchronisation prompt

Implement the versioned OpenAPI 3.1 API and offline-first ingestion described in the app specification.

Requirements:
- Tenant identity comes from authenticated claims, never from an untrusted client-supplied tenant ID.
- Every sample, observation, spectrum, lab result and calibration has stable IDs and provenance.
- Batch sync is idempotent and supports partial success with per-event errors.
- Spectral binary objects use signed upload/download URLs, size limits, checksums and immutable object references.
- Result updates use immutable revisions and supersedes links.
- Validate units, measurand, method, basis, ranges and evidence classes.
- Apply role-based access for grower, agronomist, lab operator, technician and administrator.
- Audit changes to device profiles, calibration and report approvals.
- Provide export and retention policies; do not delete historical results merely because a subscription ends.

Include API contract tests, tenant-isolation tests, migration tests, security checks and mobile offline replay tests.

## 9. Verification and release-gate prompt

Act as independent test and validation lead. Create a verification matrix covering:
- Requirements and software traceability.
- Android/USB adapter/phone compatibility.
- Modbus conformance and fault injection.
- Firmware unit/host/HIL tests.
- Spectral range, wavelength accuracy, resolution, signal-to-noise, dark/white correction, stitching, repeatability and drift.
- Sensor accuracy, repeatability, response time and environmental influences.
- Laboratory paired samples, reference materials, blanks, duplicates and chain of custody.
- ML external validation and out-of-domain performance.
- Agronomy recommendation review and crop/soil/regional applicability.
- Security, privacy, backup, update and rollback.

Classify every test as not run, simulated, bench, HIL, laboratory, field pilot or independently validated. Never upgrade a status without evidence. A CI pass does not prove sensor accuracy or hardware safety.

## 10. Resume prompt — continue from the repository checkpoint

Resume the AgriNex Soil Analyser programme from the current Git state. First inspect branch/main, latest commit, working tree and the V0.3 documents. Do not ask the maintainer to repeat known requirements.

Current design checkpoint:
- Native Android app, USB host/OTG and live Modbus RTU over USB-RS485.
- Separate high-bandwidth spectrum acquisition path.
- Long-term 350–2500 nm target, likely silicon VNIR + InGaAs SWIR channels.
- Hybrid direct sensors, rapid assays, spectral model estimates, optional separate XRF screening and laboratory/biological methods.
- No one-sensor/all-parameters claim; no spectral-only claim for metals or bacteria.
- First implementation should prove a documented third-party RS-485 probe on Android before custom PCB.
- Keep AgriNex sample ID/provenance/calibration/result contracts consistent with V0.2 Soil, Seed, Leaf & Plant Intelligence.

Identify the highest-priority next task that is unblocked, implement only that increment, run its available tests, update docs and commit on a feature branch. Report any physical hardware, supplier SDK, reference lab or sample dataset that is still required.
