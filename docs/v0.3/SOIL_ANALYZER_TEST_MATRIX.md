# Soil Analyser Test Matrix

What each test layer proves, and what it explicitly does not prove. The
instrument is only as trustworthy as the weakest layer that has actually run.

| Layer | Runs on | Proves | Does not prove |
|---|---|---|---|
| L0 Protocol contract | Python, any OS | Schemas, AGX1 frames, vectors and simulator agree | Firmware or app behaviour |
| L1 Portable core | Host compiler | CRC, JSON, QC, state machine, frame codec, AS7265x register logic | ESP32 integration |
| L2 ESP-IDF build | CI (ESP32-S3 target) | The application compiles and links for the target | Boot, I2C or Wi-Fi on hardware |
| L3 Simulator E2E | Python | REST flow, scan lifecycle and schema-valid output | Real spectra or optics |
| L4 Android JVM | Gradle/JVM | Protocol parsing, dedupe, PLSR, domain gate, report content | Compose rendering, USB/Wi-Fi on device |
| L5 Instrumented Android | Emulator/device | Navigation, persistence, permissions, PDF rendering | Sensor accuracy |
| L6 Hardware-in-the-loop | Real board + sensor | I2C, LEDs, thermal guard, Wi-Fi, storage, recovery | Agronomic accuracy |
| L7 Scientific validation | Paired lab study | Bias, RMSE, R², domain coverage for named soils | Universal validity |

## L0 - protocol contract

- `python -m pytest protocol/tests -q` (14 tests).
- Device, scan-request, scan, parameter-record and error vectors validate.
- 18 channels are ordered 410-940 nm with no duplicates.
- AGX1 golden hex frame decodes; CRC corruption and truncation are rejected.
- Simulator emits a complete scan with valid QC.

## L1 - portable firmware core

`ctest` in `hardware/firmware/as7265x-soil-analyzer/tests/host`:

- CRC32 and SHA-256 known vectors.
- Frame round-trip, canonical JSON, resync after garbage, partial frame.
- Reflectance guards: zero denominator, saturation, low signal, invalid
  reference never yields a number.
- QC aggregation and channel validity propagation.
- Scan state machine: duplicate start, abort, error, completion.
- AS7265x fake bus: probe, gain, integration, LED exclusivity, MSB-first raw
  order, interleaved channel mapping, temperature sign, I/O failure.

The fake bus models registers, not optics. A passing L1 run is not evidence that
the sensor responds correctly.

## L2 - target build

CI job `firmware-idf` builds with ESP-IDF 5.3 for `esp32s3`. It catches missing
includes, component dependencies, partition errors and API drift. It cannot
catch a wrong pin, a brown-out or a mislabelled channel.

## L3 - simulator end-to-end

`python tools/e2e_sim.py`:

- Starts the simulator, fetches device identity.
- Starts a scan, polls until complete.
- Asserts 18 channels, `qc.passed`, valid references and checksum.
- Validates an estimated parameter record with model id, uncertainty and domain.
- Writes a reproducible bundle under `build/e2e/`.

## L4 - Android JVM

`gradle :app:testDebugUnitTest`:

- AGX1 decode, CRC rejection, duplicate sequence suppression.
- REST model parsing against protocol vectors.
- Reflectance/preprocessing edge cases (NaN, zero white, saturated).
- PLSR inference against checked-in coefficients.
- Domain gate abstains outside the training range.
- PDF section builder includes every catalogue parameter exactly once and
  renders `not_measured` without a value.

JVM tests do not render Compose and do not open a socket.

## L5 - instrumented Android

On an emulator or device:

- First-run permission denial and recovery.
- mDNS discovery, manual IP fallback and honest disconnected state.
- Process death during scan; completed scan is fetched from the device ring.
- Rotation and backgrounding do not duplicate a scan request.
- PDF opens in a viewer and text is selectable.
- Airplane mode: full local workflow still works.

## L6 - hardware-in-the-loop

Follow `hardware/firmware/as7265x-soil-analyzer/docs/BRINGUP.md`. Minimum:

- Cold boot, sensor absent, sensor present.
- I2C NACK, disconnect mid-scan, recovery.
- White saturation retry and low-signal extension.
- Thermal cut-off and recovery.
- Wi-Fi client detach mid-frame; sequence gap visible.
- Power cycle preserves the scan ring and calibration revision.
- 10-scan repeatability on the same cup.

## L7 - scientific validation

Only after L6 passes:

- Paired device/lab samples across the target region, texture and pH range.
- Split by site or field, never by random spectra from the same sample.
- Report R², RMSE, MAE, bias, RPD, residual structure, subgroup errors and
  out-of-domain rate with confidence intervals.
- Test on a held-out site before publishing a model manifest.
- Re-run after any hardware, optics or firmware change.

## Release gates

| Gate | Evidence |
|---|---|
| G0 Contracts frozen | L0 green, schemas versioned |
| G1 Bench signal | L1, L2 and L6 bring-up checklist signed |
| G2 App workflow | L3, L4 and L5 (at least emulator) |
| G3 Field study | L7 report linked from the model manifest |
| G4 Release | privacy review, SBOM, reproducible build, rollback plan |

## Known gaps (2026-12-10)

- L1 passes locally under WSL gcc 13.3 and CMake 3.28; L2 passes in CI (run `48607413101`).
- L4 passes locally (28 tests) and in CI; L5 has not run.
- L6 has never run; no physical board or sensor is attached.
- L7 has no paired field data; checked-in runs are synthetic SOC fixtures.
- All five CI jobs passed on 2026-12-10 (run `48607413101`); the Android and target-build jobs prove compilation and tests only.
