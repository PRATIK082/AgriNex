# Research: AS7265x Wi-Fi Soil Analyser

**Date**: 2026-12-10 | **Status**: Complete for v1 planning

This document records the research that constrains the design. Claims that
affect the product carry a source and an access date.

## 1. Sensor: AS7265x Triad (SparkFun SEN-15050)

### Facts

| Property | Value |
|---|---|
| Chips | AS72651 (master, 610–860 nm), AS72652 (visible), AS72653 (NIR) |
| Host interface | I2C, default address `0x49`; alternate UART after jumper mods |
| Channels | 18 discrete, ~20 nm FWHM |
| Channel centres | 410, 435, 460, 485, 510, 535, 560, 585, 610, 645, 680, 705, 730, 760, 810, 860, 900, 940 nm |
| Detector range | 372–966 nm (product page) |
| Illumination | 5700 K white, 405 nm UV, 875 nm IR LEDs; 12.5–100 mA each |
| Gain | 1–64× |
| Integration | 2.78–711 ms |
| Output | raw counts + factory-calibrated values |
| Temperature | per-chip |
| Logic | 3.3 V only |
| Firmware | loaded into sensors from on-board EEPROM at power-up |

**Sources**: SparkFun product page and `Qwiic_Spectral_Sensor_AS7265X` repo
(datasheets, Eagle files); AMS AS7265x datasheet; SparkFun Arduino library API
(`begin`, `takeMeasurements`, `getCalibratedA..W`, `setGain`,
`setIntegrationCycles`, `enableBulb`). Accessed 2026-12-10.

### Consequences for this project

- The device is an **18-band multispectral sensor**, not a continuous
  spectrometer. It cannot resolve absorption features narrower than ~20 nm and
  cannot reproduce OSSL models trained on hundreds/thousands of bands.
- The master chip hides the internal bus; the ESP32 talks only to `0x49`.
- The on-board LEDs are usable for a first enclosed-cup design. External
  illuminators are possible but current-limited to 100 mA unless a MOSFET is
  added.
- Raw counts must be stored because factory calibration is not a substitute for
  a per-session dark/white reference.

## 2. Soil spectroscopy science (OSSL)

### Facts

- Soil Spectroscopy for Global Good publishes the Open Soil Spectral Library
  (OSSL): Vis–NIR–MIR spectra paired with wet-lab chemistry from multiple
  continents, plus `ossl-chemometrics`, `ossl-models`, `predictive-soilspec-training`
  and the OSSL manual.
- OSSL paper: PLOS ONE 2024, doi `10.1371/journal.pone.0296545`; data Zenodo
  doi `10.5281/zenodo.5759693`.
- Standard modelling families: PLSR, Cubist, random forest, memory-based
  learning; preprocessing: Savitzky–Golay derivatives, SNV, continuum removal.
- Reported performance is strongly property- and dataset-dependent. SOC and
  clay are the most reliable Vis–NIR targets; available N/P/K, micronutrients
  and metals are weak or unreliable without local calibration.

### Consequences

- Applying an OSSL model directly to 18 bands is invalid.
- The legitimate approach is to convolve OSSL spectra with the AS7265x channel
  response functions, simulate the 18-band sensor, retrain reduced models and
  report the performance loss.
- Every shipped model needs a manifest with training data, metrics and an
  applicability domain. Out-of-domain samples must abstain.

## 3. Soil parameter reality (India Soil Health Card + international methods)

### Core panel and method families

| Parameter | Method reality | 18-band device role |
|---|---|---|
| pH | electrode / 1:2.5 suspension | not measured (use probe/lab) |
| EC | conductivity cell | not measured (use probe/lab) |
| Organic carbon | Walkley–Black or dry combustion | **estimate candidate** |
| Available N | alkaline permanganate / Kjeldahl (total N ≠ available N) | not measured (lab) |
| Available P | Olsen / Bray extraction + colorimetry | not measured (lab) |
| Available K | ammonium acetate + flame photometry | not measured (lab) |
| S | turbidimetric / ICP | not measured (lab) |
| Zn, Fe, Cu, Mn, B | DTPA/AB-DTPA/hot-water extraction + ICP/AAS | not measured (lab) |
| Ca, Mg, Na, CEC | ammonium acetate / ICP | not measured (lab) |
| Heavy metals | acid digestion + ICP-OES/MS or XRF screening | out of scope |
| Texture | hydrometer/sedimentation | clay proxy estimate only |
| Moisture | gravimetric / TDR | estimate candidate, must declare basis |
| Microbial biomass/enzymes | incubation/extraction/assay | out of scope |
| Pathogens | culture/qPCR | out of scope |

**Sources**: Soil Health Card scheme documentation; USDA/NRCS and FAO soil
testing guidance; OSSL target lists. Accessed 2026-12-10.

### Consequences

- The report must separate chemical/physical/biological panels with explicit
  `not_measured` rows and required methods.
- The first release should ship only models that pass evaluation; a short honest
  list beats a 50-parameter façade.
- No fertilizer recommendation without crop, cultivar, stage, region and
  evidence quality.

## 4. Mobile and connectivity research

- Android USB host is irrelevant for this design: the device is a Wi-Fi AP and
  the phone is a client. This removes the USB-C OTG complexity of the RS-485
  baseline.
- Local-only networking: SoftAP + mDNS is the simplest reliable path on Android.
  Android 12+ requires `NEARBY_WIFI_DEVICES` for some Wi-Fi APIs; joining a
  user-selected network via `WifiNetworkSpecifier` prompts the user and is
  exempt from location permission on modern versions.
- WebSocket + REST over the AP is sufficient for 18 integers × replicates at
  low rate; no binary streaming optimization needed in v1.
- `usb-serial-for-android` is **not** needed for this product; the previous
  RS-485 baseline remains a separate app.
- PDF: PDFBox-Android (Apache 2.0) gives deterministic layout and selectable
  text on Android; the platform `PdfDocument` is a fallback.

**Sources**: Android developer documentation (WifiNetworkSpecifier, mDNS/
NsdManager, foreground service types); OkHttp docs; PDFBox-Android repo.
Accessed 2026-12-10.

## 5. spec-kit research

- `github/spec-kit` (MIT) provides Spec-Driven Development commands.
- This repository was initialised with `specify init . --integration opencode`
  (specify-cli 1.5.1.dev0, installed with `uv tool install`).
- Artifacts live in `.specify/` (constitution, templates, scripts) and
  `specs/NNN-feature/` (spec, plan, research, data model, contracts, tasks).
- The flow used here: constitution → specify → plan → tasks; implementation is
  executed by parallel agents against frozen contracts.

## 6. Multi-agent and skills research

- OpenCode supports subagents with isolated context and per-agent tool scopes.
  Workstreams must have disjoint write directories to avoid conflicts.
- Candidate skills reviewed:
  - skills.sh catalog: embedded/firmware, testing, documentation and
    architecture skills.
  - AxiomEmbedded (`PRATIK082/AxiomEmbedded/tree/main/skills`): embedded
    engineering workflows (bring-up, protocol, verification).
- Selected skills and MCP servers are recorded in
  `specs/001-as7265x-soil-analyzer/agent-orchestration.md` and the local
  `.opencode/` configuration.

## 7. Decisions (ADRs)

| ID | Decision | Alternatives |
|---|---|---|
| ADR-001 | ESP32-S3 + ESP-IDF 5.x | Arduino/PlatformIO (rejected: weaker test/protocol structure) |
| ADR-002 | Wi-Fi SoftAP + REST/WS + AGX1 frames | BLE (later), cloud MQTT (rejected: offline) |
| ADR-003 | Kotlin/Compose single-module app with package boundaries | Flutter (rejected: native Wi-Fi/PDF maturity) |
| ADR-004 | OSSL 18-band simulation + retrained reduced models | direct OSSL model use (rejected: invalid) |
| ADR-005 | PDFBox-Android deterministic reports | platform PdfDocument (weaker layout) |
| ADR-006 | Raw counts + calibrated values + per-session references | calibrated-only (rejected: unauditable) |

## 8. Open questions / external dependencies

1. Soil laboratory partner for paired reference chemistry (Gate G4).
2. Confirmed OSSL dataset licenses for each target property before training.
3. Optical cup geometry validation on the real sensor (stray light, repeatability).
4. LED thermal behaviour in a sealed enclosure at 100 mA.
5. Whether Phone A can join the SoftAP while keeping mobile data (Android
   captive-portal behaviour varies by OEM).
