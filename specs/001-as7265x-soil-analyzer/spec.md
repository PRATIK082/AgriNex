# Feature Specification: AS7265x Wi-Fi Soil Analyser

**Feature Branch**: `feat/as7265x-esp32-wifi-soil-analyzer`

**Created**: 2026-12-10

**Status**: Draft — ready for review

**Input**: "ESP32 connected over I2C to the AS7265x 18-channel 410–940 nm spectroscopy sensor. ESP32 collects the data over Wi-Fi and the mobile app collects this data, runs the complete analysis using the soil spectroscopy methods/datasets referenced in the soilspectroscopy repositories, and generates a PDF report of all soil parameters."

## User Scenarios & Testing *(mandatory)*

### User Story 1 — Connect to the device (Priority: P1)

An agronomist powers on the AgriNex Soil Analyser. The ESP32 starts a local
Wi-Fi access point. The app discovers the device by QR code or mDNS, connects to
`agrinex-soil.local`, and shows identity, firmware version, sensor health,
calibration revision and current state.

**Why this priority**: nothing can be captured without a verified connection.

**Independent Test**: Use the protocol simulator (no hardware) and a real device;
the app must show the same identity/status fields and an honest disconnected
state when the device disappears.

**Acceptance Scenarios**:

1. **Given** a powered device, **When** the user scans the QR code, **Then** the
   app joins the AP and shows device identity and status within 10 s.
2. **Given** a connected app, **When** the device is switched off, **Then** the
   app shows `Disconnected` within 5 s and no stale value is presented as live.
3. **Given** a device with a missing sensor, **When** the app connects, **Then**
   the status shows `NOT_FITTED` and scanning is blocked.

---

### User Story 2 — Capture a spectrum (Priority: P1)

The user prepares a soil sample, places it in the optical cup and starts a scan.
The device captures dark reference, white reference and N sample replicates,
flags saturated/bad channels, and streams progress to the app.

**Why this priority**: the spectrum is the primary product of the device.

**Independent Test**: Run the simulator, stream a recorded 18-channel scan and
verify the app graph, QC flags and stored raw data.

**Acceptance Scenarios**:

1. **Given** a ready device, **When** a scan starts, **Then** the app shows
   `dark → white → sample` progress and per-replicate QC.
2. **Given** a white reference that saturates a channel, **When** the scan runs,
   **Then** the device lowers integration/gain, retries, and marks the channel
   `SATURATED` if it still cannot acquire a valid signal.
3. **Given** a mid-scan Wi-Fi disconnect, **When** the app reconnects, **Then**
   the complete scan can be fetched from the device ring buffer; a partial scan
   is never stored as complete.
4. **Given** a completed scan, **When** the app plots it, **Then** exactly 18
   channel points from 410 to 940 nm are shown with no interpolation.

---

### User Story 3 — Store a sample with provenance (Priority: P1)

The user records farm, field, sample ID, depth, preparation, GPS, photo and
notes. The app stores the sample, scans, references and QC offline.

**Independent Test**: Create a sample in airplane mode, kill and reopen the app,
and verify every field and raw file hash survives.

**Acceptance Scenarios**:

1. **Given** no internet, **When** a sample is saved, **Then** all data is stored
   locally and the sample appears in history.
2. **Given** a stored sample, **When** the user opens it, **Then** device ID,
   calibration revision, timestamps and raw-file hashes are visible.
3. **Given** a sample with a missing required field, **When** the user saves,
   **Then** the app blocks completion and explains what is missing.

---

### User Story 4 — Analyse soil parameters (Priority: P2)

The analysis engine preprocesses the spectrum, applies validated models, and
produces parameter records with uncertainty and applicability-domain status.
Parameters without a valid method are shown as `not_measured` with the reason.

**Independent Test**: Feed golden spectra with known expected outputs and
out-of-domain spectra that must abstain.

**Acceptance Scenarios**:

1. **Given** an in-domain spectrum, **When** analysis runs, **Then** each
   supported parameter shows value, unit/basis, uncertainty, model ID and
   evidence class `estimated`.
2. **Given** an out-of-domain spectrum, **When** analysis runs, **Then** the
   model abstains and the UI states `Outside model domain`.
3. **Given** a parameter with no model, **When** the report is generated,
   **Then** it appears as `not_measured` with the required method (e.g. lab
   extraction + ICP-OES).
4. **Given** an invalid white reference, **When** analysis runs, **Then** no
   reflectance-based parameter is produced.

---

### User Story 5 — Generate and share a PDF report (Priority: P2)

The user previews and exports a complete soil report containing site data,
spectrum QC, chemical/physical/biological sections, lab comparisons, limitations
and a raw-data appendix.

**Independent Test**: Generate the same report twice and compare SHA-256; the
files must be identical.

**Acceptance Scenarios**:

1. **Given** a completed sample, **When** the user exports, **Then** the PDF
   contains every catalogue parameter in its correct evidence state.
2. **Given** a report with estimates only, **When** it is shared, **Then** it
   never claims laboratory certainty and lists the methods still required.
3. **Given** a sample with lab results attached, **When** the report is built,
   **Then** measured vs reference values and deltas are shown.

---

### User Story 6 — Export raw data for research (Priority: P3)

A researcher exports CSV/JSON containing raw counts, calibrated values,
references, metadata and model manifests for OSSL-style reprocessing.

**Independent Test**: Re-import the JSON into the Python analysis package and
reproduce the stored parameter values.

**Acceptance Scenarios**:

1. **Given** a stored scan, **When** exported, **Then** all 18 channels ×
   replicates and all metadata are present.
2. **Given** an exported bundle, **When** replayed in the Python package, **Then**
   the same model output is produced bit-for-bit within documented tolerance.

---

### Edge Cases

- Sensor absent, wrong chip ID or I2C NACK at boot → block scanning, show fault.
- White reference saturated even at minimum integration → `REFERENCE_INVALID`.
- Dark soil with signal near noise floor → `LOW_SIGNAL`, no fabricated reflectance.
- Device overheats → stop illumination, abort scan, `OVER_TEMPERATURE`.
- Phone battery optimisation kills the app mid-transfer → resume or restart; never
  store a truncated scan.
- Two phones connected at once → one control session; the second is read-only.
- Clock drift between device and phone → monotonic device time retained, phone
  wall clock recorded separately.
- Model manifest missing/expired → analysis blocked with a clear message.
- User deletes a sample referenced by a report → report keeps an immutable copy.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The firmware MUST read all 18 AS7265x channels over I2C (default
  address `0x49`) and verify the device type/version at boot.
- **FR-002**: The firmware MUST control white (5700 K), UV (405 nm) and IR
  (875 nm) illumination independently and record the current used.
- **FR-003**: The firmware MUST capture dark and white references and compute
  reflectance only when `white − dark` exceeds a documented threshold.
- **FR-004**: The firmware MUST store and transmit raw counts, calibrated values,
  per-chip temperature, gain, integration cycles and firmware identity.
- **FR-005**: The firmware MUST expose a WPA2 SoftAP, mDNS name and versioned
  REST + WebSocket API using AGX1 frames.
- **FR-006**: The firmware MUST buffer completed scans so a disconnected app can
  retrieve them later.
- **FR-007**: The mobile app MUST discover the device by QR and mDNS and display
  honest connection state.
- **FR-008**: The mobile app MUST guide sample creation, scan capture and QC.
- **FR-009**: The mobile app MUST store all data offline with provenance and
  immutable raw files.
- **FR-010**: The mobile app MUST plot the 18-channel spectrum without
  interpolation or range over-claiming.
- **FR-011**: The analysis engine MUST apply only models with a valid manifest,
  report uncertainty and enforce an applicability domain.
- **FR-012**: The mobile app MUST produce a deterministic PDF report covering all
  catalogue parameters and evidence classes.
- **FR-013**: The mobile app MUST export raw and processed data as CSV and JSON.
- **FR-014**: No component MUST fabricate, clamp or silently zero a value.
- **FR-015**: The system MUST operate without internet access.

### Non-Functional Requirements

- **NFR-001**: A single scan (3 replicates) completes in under 60 s at default
  settings.
- **NFR-002**: Protocol frames survive loss/corruption; CRC failures are retried
  and counted.
- **NFR-003**: Firmware core logic builds and unit-tests on a host.
- **NFR-004**: App cold start to device-ready screen under 5 s on a mid-range
  Android phone.
- **NFR-005**: PDF generation under 10 s for a standard sample.
- **NFR-006**: No secrets, farmer identity or coordinates in logs/telemetry.

### Key Entities

- **Device**: identity, hardware revision, firmware version, capabilities,
  calibration revision, Wi-Fi identity.
- **Calibration**: reference IDs, coefficient set, creation date, validity,
  signature/hash.
- **Reference**: dark or white capture, timestamp, temperature, integration,
  gain, raw channels, validity.
- **Scan**: immutable record of mode, device, references, replicates, QC.
- **Sample**: farm/field, sample ID, depth, preparation, GPS, operator, notes,
  photos, lab results.
- **ParameterRecord**: catalogue ID, value or state, unit/basis, method, evidence
  class, uncertainty, model ID, QC.
- **ModelManifest**: model ID/version, target, preprocessing, training data,
  metrics, applicability domain, license, hash.
- **LabResult**: parameter, value, unit, method, lab, date, certificate.
- **Report**: immutable snapshot of sample + parameter records + spectrum + hashes.

## Success Criteria *(mandatory)*

- **SC-001**: 100% of displayed parameter values carry evidence class,
  unit/basis and QC status (automated UI test).
- **SC-002**: Zero fabricated values across property-based tests over missing,
  invalid, saturated and out-of-domain inputs.
- **SC-003**: End-to-end simulator → app → PDF passes on CI.
- **SC-004**: Device → app → stored JSON reproduces all 18 raw channels exactly.
- **SC-005**: Every shipped model has a published evaluation report with
  held-out metrics and domain statistics.
- **SC-006**: Mid-scan disconnect never yields a stored `complete` scan (test).
- **SC-007**: Identical inputs produce byte-identical PDFs (SHA-256 comparison).
- **SC-008**: App completes a full sample workflow in airplane mode.

## Assumptions

- Target device: ESP32-S3 DevKitC with 8 MB flash, powered by USB or a 5 V pack.
- Sensor: SparkFun Triad Spectroscopy Sensor SEN-15050 (AS72651/52/53), 3.3 V,
  I2C address `0x49`.
- Sample presentation for v1 uses a fixed, enclosed cup geometry with the
  on-board LEDs; an external broadband illuminator is a later upgrade.
- Android 10+ is the minimum target; the phone supports Wi-Fi and QR scanning.
- Calibration ground truth requires an external soil laboratory; without paired
  lab data only the pipeline, not the models, can be validated.
- OSSL datasets are used under their recorded licenses; training data is not
  redistributed unless the license allows it.
- English is the report language for v1; localisation is a later feature.

## Out of Scope (v1)

- Quantification of heavy metals, microbial biomass/community or pathogens.
- Universal N/P/K/pH prediction from 18 bands.
- Fertilizer prescription or any actuation.
- 350–2500 nm spectrometer hardware.
- Cloud sync, user accounts, multi-tenant backend.
- BLE transport (Wi-Fi only in v1).
