# AgriNex Soil Analyser — Android App & API Specification (V0.3)

**Status:** product/software requirements; no production app or hardware is claimed to exist.  
**Primary client:** Android phone/tablet connected to a field instrument over USB-C/OTG.  
**Operating mode:** offline-first, live acquisition, provenance-first reporting.

## 1. Product decision

Build a dedicated **AgriNex Soil Analyser** Android app. General serial/Modbus apps are useful during engineering bring-up but cannot deliver the complete AgriNex workflow, sample traceability, spectroscopy visualisation, model quality, lab pairing, crop-specific reports and subscription controls.

### 1.1 Useful apps for initial hardware checks

| App | Best use during prototype | Limitation for AgriNex |
|---|---|---|
| Modbus RTU Tool | Define register address/name/format/unit and poll a USB-RS485 probe live | A commissioning tool; no AgriNex sample, calibration or agronomy model |
| Thingsup Terminal | USB serial, Modbus RTU and protocol diagnostics | Not a complete soil sample and spectral analysis application |
| eModbus Lite | Quick Modbus RTU connection check with common USB serial adapters | Basic field test; verify hardware compatibility before relying on it |
| Serial USB Terminal | Raw serial diagnostics, terminal output and simple firmware debugging | It does not decode an unknown vendor Modbus map or interpret soil science |

These are optional diagnostic tools, not dependencies. Check the current Play Store listing, privacy policy and Android/adapter compatibility before installing them on a production field device.

## 2. User journeys

### 2.1 Connect and verify

1. User opens Device Centre and chooses USB device scan.
2. Android enumerates connected USB devices and the app requests USB permission.
3. App identifies supported adapter/spectrometer by USB descriptors and known protocol profile.
4. User selects device profile or imports a signed profile supplied by AgriNex/vendor.
5. App checks communication parameters, device serial, firmware, calibration status, voltage/health and capabilities.
6. App performs a read-only identity/health transaction.
7. Connection status indicates connected, polling, degraded, timed-out or disconnected. Do not show a green "connected" state merely because USB is physically inserted.

The setup flow must let the operator see port, chip/driver, baud, parity, data bits, stop bits, timeout, Modbus slave ID and profile version. Manual overrides should be recorded in the session.

### 2.2 Run a soil sample

1. Select/create farm, field, zone and sampling location.
2. Create sample ID; optionally print/scan QR code.
3. Record depth, sample method, date/time, operator, soil condition and preparation.
4. Run probe test; show live pH, EC, temperature, moisture and supported ion channels.
5. Run optical scan; enforce dark/white reference and capture repeat spectra.
6. Run chemical cartridge workflow where present: reagent lot/expiry, extraction ratio, timing, blank, standard and result.
7. Attach lab result or create a pending lab request.
8. Validate QC; show missing, stale, invalid, estimated and out-of-domain data distinctly.
9. Save session offline and sync when the network is available.
10. Generate report and only then expose recommendations supported by the current evidence.

## 3. Proposed app navigation and screens

- **Home:** recent samples, field/farm selection, device state, pending sync, alerts and latest results.
- **Device Centre:** USB device list, sensor profile, connection configuration, firmware/calibration and diagnostics.
- **Live Monitor:** numeric readings, units, quality flags, timestamps, trends and Modbus transaction log.
- **Spectrum Lab:** wavelength vs raw counts/reflectance/absorbance-like transform; dark/white/sample overlay; selected wavelength cursor; spectral region selector; saturation/bad-pixel markers; replicate comparison; export CSV/JSON.
- **Sample Workspace:** map/location, depth, preparation, chain of custody, image attachments, probe/spectral/assay/lab evidence.
- **Soil Report:** SHC-aligned panel plus extended sections, units/methods, evidence classes, uncertainty, lab comparison and sampling advice.
- **Nutrition Plan:** crop, cultivar, growth stage, soil/tissue evidence, recommendation rationale, product nutrient conversion, application timing/method, assumptions and expert approval.
- **History & Map:** past samples, spatial layers, time comparisons and trend graph.
- **Sync & Export:** pending uploads, conflict resolution, data export, report PDF, share sheet.
- **Account & Packages:** roles, entitlements, plan limits, data export and billing integration.

## 4. Live data and spectrum visualisation

### 4.1 Live dashboard

Each value card must show:
- Parameter and value.
- Unit and measurement basis.
- Evidence class (direct sensor, rapid assay, spectral estimate, lab, derived).
- Timestamp and age of reading.
- Device/sensor ID and QC state.
- Calibration status and warning when overdue.
- Min/max/nominal range only when crop/soil/method context supports it.

Refresh rate is configurable per sensor. Do not poll a Modbus device faster than its specified conversion/update cycle. Show the age of the last valid sample, not just a continuously changing animation.

### 4.2 Spectrum graph

Required graph features:
- X axis: wavelength in nm; Y axis: raw counts, relative reflectance, or derived absorbance-like value with the selected representation clearly labelled.
- Full-resolution line data; no display smoothing that changes stored raw data.
- Overlay sample replicates and dark/white/reference curves.
- Region toggles: VNIR, SWIR1, SWIR2 and full supported range.
- Cursor readout with wavelength and measured signal.
- Bad detector elements, saturated channels and stitched detector boundaries visibly marked.
- Scan metadata and calibration identity displayed beside the graph.
- CSV export with wavelength/value pairs; JSON export includes metadata and provenance.
- Raw detector values retained even when preprocessing or model features are used.

Do not label a graph as 350–2500 nm when the actual module only covers 900–1700 or 900–2550 nm. Missing ranges must appear as gaps, not interpolated fabricated data.

## 5. Android implementation architecture

### Recommended implementation

- Native Android application in Kotlin.
- Jetpack Compose UI and Navigation.
- USB device access through Android USB Host API and UsbManager.
- Evaluate mik3y/usb-serial-for-android for adapters (FTDI, PL2303, CP210x, CH34x and CDC/ACM families); review exact dependency version and LGPL obligations before distribution.
- Separate protocol layer for Modbus RTU, AgriNex USB CDC and spectrometer-vendor SDK.
- Room database for local sample/session/result/event storage.
- DataStore for user settings and device connection profiles.
- WorkManager for durable sync, uploads, report generation and retryable tasks.
- Kotlin coroutines/Flow for continuous serial data, lifecycle cancellation and reactive UI.
- A maintained chart component for long spectral vectors; benchmark rendering at the instrument's full channel count.
- Dependency injection and structured logging. Avoid leaking raw soil coordinates or farmer information into telemetry.

A React Native or Flutter front end can be considered only if the team proves reliable native USB host integration. The critical path is native USB permission, serial lifecycle, high-volume spectrum transfer and background recovery; do not choose a cross-platform stack before validating those.

### USB host behaviour

- Declare USB host feature in the app manifest.
- Enumerate devices on launch and attach/detach events.
- Request explicit permission before opening.
- Handle permission denied, device detached mid-frame, cable bounce, timeout, adapter reset, phone sleep, low battery and app process recreation.
- Close endpoints/serial ports on lifecycle teardown.
- Use a foreground service only for a legitimate active acquisition session and explain its notification to the user.
- Reconnect only through a bounded retry policy; never repeat a write command automatically after an uncertain timeout.
- Provide a read-only default commissioning profile. Configuration writes require an explicit confirmation and audit event.

## 6. Communication profiles

### 6.1 Modbus RTU profile

Per device model, store:
- Vendor/model, device identity and firmware range.
- USB adapter support list.
- Baud rate, parity, data bits, stop bits, slave ID.
- Register start address, quantity, function code and read-only/write classification.
- Register type: signed/unsigned 16-bit, 32-bit, IEEE-754 float, scaled integer or bitfield.
- Byte order and word order.
- Scale factor, offset, unit, valid range, precision and update period.
- Exception codes, timeout/retry policy and expected response size.
- Datasheet URL, register-map revision, profile signature and approval status.

Use Modbus input registers for read-only measurements where the instrument map supports them. Function code 04 is commonly used for input registers and function code 03 for holding registers; address offsets and data encoding must follow the device manual. Never infer that a register is pH or NPK from its numeric value.

### 6.2 Spectrometer profile

Store:
- Manufacturer/model, serial, firmware and SDK version.
- USB class/endpoints or vendor protocol.
- Wavelength calibration table / polynomial version.
- Number of channels, spectral range, resolution and sampling interval.
- Integration time, averaging count, trigger, gain, detector temperature and lamp state.
- Dark and white reference IDs/time.
- Detector segments and stitching correction version.
- Raw format, checksum, timeout and maximum frame/chunk size.

Use a separate high-throughput binary or vendor SDK transfer channel. Modbus is for low-rate measurements/control and diagnostics, not full spectral vectors.

## 7. Local data model and provenance

Minimum local entities:
- Farm, Field, Zone, SamplingPoint.
- SoilSample, SamplePreparation, SampleEvent, ChainOfCustody.
- Device, DeviceSession, Sensor, Calibration, DeviceDiagnostic.
- SensorObservation, SpectralScan, SpectralSegment, ReferenceScan.
- AssayRun, ReagentLot, AssayResult.
- LabOrder, LabResult, LabMethod, Laboratory.
- ModelPrediction, ModelCardReference, QualityAssessment.
- NutritionPlan, RecommendationEvidence, Approval.
- SyncOperation, AuditEvent, Attachment.

Use immutable result revisions. Corrected values create a new result revision with a reason and supersedes reference; do not rewrite history.

A common measurement envelope must include:
- observation_id, sample_id, field_id, device_id, sensor_id;
- measurand, value, unit, basis, method_id;
- evidence_class, timestamp_utc, latitude/longitude/CRS and depth;
- calibration_id, firmware_version, raw_payload_uri/checksum;
- uncertainty, detection_limit, quantification_limit where applicable;
- quality_status, quality_flags, replicate_count and provenance links.

Do not store zero for missing or failed readings. Use null plus a machine-readable reason.

## 8. Backend and standard API

Use a versioned REST API described by OpenAPI 3.1 and JSON Schema. Keep offline sync endpoints idempotent and tenant-authorized.

Suggested endpoints:
- POST /v1/soil-samples
- GET /v1/soil-samples/{sample_id}
- POST /v1/soil-samples/{sample_id}/observations
- POST /v1/soil-samples/{sample_id}/spectral-scans
- POST /v1/soil-samples/{sample_id}/assay-results
- POST /v1/soil-samples/{sample_id}/lab-results
- GET /v1/soil-samples/{sample_id}/report
- GET /v1/devices and GET /v1/device-profiles
- POST /v1/sync/batches
- GET /v1/models/{model_id}/card
- POST /v1/nutrition-plans and POST /v1/nutrition-plans/{plan_id}/approvals

API requirements:
- OAuth2/OIDC authentication, tenant and role authorization.
- Device registration and signed/approved device profiles.
- Idempotency key and client-generated event IDs for retry-safe sync.
- Conflict rules for immutable observations, sample metadata edits and duplicate lab results.
- Upload size/chunking, checksum, MIME validation and virus scanning for attachments.
- Rate limits, pagination, audit logs, retention/export and deletion workflows.
- Explicit API schema version and deprecation policy.
- API never accepts a model prediction as a confirmed lab result.
- Mobile app can run offline and later sync; online access is not required for basic measurement acquisition.

## 9. Reports

A PDF/JSON report should show:
- Farmer/farm/field/sample identity, GPS/depth, sample method and collection date.
- Test panel, numeric value, unit, basis, method, result date, evidence class and quality status.
- Lab name and report reference for laboratory results.
- Spectrum scan range, scan ID, calibration and model version where used.
- Spectral estimates clearly marked as estimates, with uncertainty and supported domain.
- Missing tests, pending lab results and warnings.
- Crop and stage context for any agronomic interpretation.
- Recommendation rationale, product nutrient basis, assumptions and reviewer/approval status.
- QR code to a permission-controlled report record, report version and generation date.

## 10. Subscription entitlements

Package limits are hypotheses to test in farmer, FPO, agronomist and lab interviews:
- **Starter:** manual sample records, limited fields, basic history and report export.
- **Soil Basic:** direct probe readings, core soil panel, sample QR and limited reports.
- **Grower:** spectral scans where supported, plant/crop-cycle history, repeat testing and basic crop-stage interpretation.
- **Precision:** expanded assay/lab integrations, advanced trend maps, validated region/crop models, team collaboration and API quota.
- **Lab/Enterprise:** multi-user tenancy, device fleet, LIMS integration, white-labelled reports, bulk import/export, audit and partner APIs.

Do not sell a parameter as a direct measurement unless the device/method actually supports it. Meter/API quotas should not silently delete historical results. Preserve access to safety alerts, prior results and data export under plan changes. Paid expert review must be clearly distinguished from automated recommendations.

## 11. Validation and test plan

### Android and USB
- Supported phone/OS matrix; USB host detection; permission lifecycle.
- FTDI, CP210x, CH34x, PL2303 and CDC/ACM adapter tests where supported.
- Powered/unpowered hub; low battery; multiple devices; cable disconnect; reconnection.
- Permission denied, process killed, rotation, screen lock and OS sleep.
- Continuous polling soak test and memory/CPU/battery profiling.

### Protocol
- Golden Modbus frames; CRC valid/invalid; exception codes; wrong slave ID; partial frames; byte/word order; signed/float/scaling fixtures.
- No hidden auto-write; read-only defaults.
- Spectrum chunks: loss, reorder, duplicate, checksum failure, incomplete capture, saturation, bad pixels and reference expiration.

### Agronomy and analytical validation
- Paired blind tests per analyte and method.
- Independent site/region/season holdout.
- Repeatability, reproducibility, bias, error by soil subgroup, drift and out-of-domain abstention.
- Cross-compare field-moist versus prepared sample models.
- Lab chain-of-custody, duplicate sample, blank, standard and QC checks.
- Agronomist review of recommendations. A predictive model is not validated solely by a high training-set R².

## 12. References

- Android USB host APIs: https://developer.android.com/develop/connectivity/usb/host
- USB serial library: https://github.com/mik3y/usb-serial-for-android
- Modbus specifications and implementation guides: https://www.modbus.org/modbus-specifications
- Existing diagnostics example: https://play.google.com/store/apps/details?id=com.mehmetaj.modbusrtu
- Thingsup Terminal: https://play.google.com/store/apps/details?id=io.thingsup.terminal
- eModbus Lite: https://play.google.com/store/apps/details?id=com.emodbus.app.lite
- Serial USB Terminal: https://play.google.com/store/apps/details?id=de.kai_morich.serial_usb_terminal
- AgriNex device specification: [SOIL_ANALYSER_DEVICE_AND_SPECTROMETER.md](SOIL_ANALYSER_DEVICE_AND_SPECTROMETER.md)
