# AS7265x Device Guide (V0.3)

**Status:** draft for review; engineering guide for the AgriNex soil analyser head
**Date:** 2026-12-10
**Applies to:** SparkFun Triad Spectroscopy Sensor SEN-15050 (AS72651 + AS72652 + AS72653)
**Companion documents:** [`CALIBRATION_PROTOCOL.md`](CALIBRATION_PROTOCOL.md),
[`soil-parameters/CATALOG.md`](soil-parameters/CATALOG.md),
[`soil-parameters/METHODS.md`](soil-parameters/METHODS.md),
[`SOIL_ANALYSER_FIRMWARE_AND_PROTOCOL.md`](SOIL_ANALYSER_FIRMWARE_AND_PROTOCOL.md)

> **What this device is.** A three-chip, 18-band filter photometer covering 410-940 nm.
> It is not a scanning spectrometer, not a chemical analyser and not a substitute for a
> soil laboratory. It produces a reproducible reflectance profile that can support
> *estimates* of a few soil properties after local calibration, and a provenance-rich
> scan that can be paired with laboratory results.

## 1. Sensor architecture

The AS7265x triad contains three six-channel sensors with fixed interference filters:

- **AS72651** is the master. It owns the host I2C interface and proxies register access
  to the other two devices.
- **AS72652** and **AS72653** are satellites on a dedicated internal bus.
- The host sees a single I2C target at **0x49** (7-bit) and a virtual register map.
  Device selection is through register `0x4F`; firmware must not assume the satellites
  have independent host addresses.
- The board carries a white (5700 K), UV (405 nm) and IR (875 nm) LED, each with a
  software-controlled driver.
- The triad firmware is loaded from an on-board EEPROM at power-on. Allow at least
  1 s after power-up before treating an I2C NACK as a hard fault.

The host-visible register order is **not** wavelength order. The firmware must build an
explicit 18-element channel table and sort by wavelength before plotting, storing or
modelling. Never rely on the getter letter alone.

## 2. The 18 channels

Channel centres below follow the AS7265x datasheet allocation. The SparkFun tutorial
labels the three devices "AS72651 (UV), AS72652 (VIS), AS72653 (NIR)", while the
SparkFun library constants are `AS72651_NIR`, `AS72652_VISIBLE`, `AS72653_UV`. Both
labellings are loose: the actual allocation is mixed. **Treat the datasheet channel
centres as authoritative and verify the mapping on the bench at bring-up.**

| Index | Centre (nm) | Device | Channel | Host getter | Notes |
|---:|---:|---|---|---|---|
| 0 | 410 | AS72653 | A | `getA()` | UV/blue edge; strong noise risk |
| 1 | 435 | AS72653 | B | `getB()` | blue |
| 2 | 460 | AS72653 | C | `getC()` | blue |
| 3 | 485 | AS72653 | D | `getD()` | blue/cyan |
| 4 | 510 | AS72653 | E | `getE()` | cyan/green |
| 5 | 535 | AS72653 | F | `getF()` | green |
| 6 | 560 | AS72652 | G | `getG()` | green |
| 7 | 585 | AS72652 | H | `getH()` | yellow |
| 8 | 610 | AS72651 | R | `getR()` | orange/red |
| 9 | 645 | AS72652 | I | `getI()` | red |
| 10 | 680 | AS72651 | S | `getS()` | red |
| 11 | 705 | AS72652 | J | `getJ()` | far red |
| 12 | 730 | AS72651 | T | `getT()` | far red |
| 13 | 760 | AS72651 | U | `getU()` | far red |
| 14 | 810 | AS72651 | V | `getV()` | NIR; white LED output falling |
| 15 | 860 | AS72651 | W | `getW()` | NIR; weak white-LED output |
| 16 | 900 | AS72652 | K | `getK()` | NIR; weak white-LED output |
| 17 | 940 | AS72652 | L | `getL()` | NIR; water-band edge, weak |

Nominal filter width is about **20 nm FWHM**. This is broad compared with laboratory
spectrometers and is the main reason the device cannot resolve narrow absorption
features or individual minerals.

### 2.1 Channel response functions

For OSSL-style simulation, convolve each continuous OSSL spectrum with the measured
AS7265x response function for each channel. If measured response curves are not
available, a Gaussian approximation with 20 nm FWHM is acceptable for a first pass, but
it must be labelled as an approximation in the model manifest. The difference between
the approximation and the measured response is part of the model uncertainty.

### 2.2 Wavelength order is a firmware invariant

The app and analysis engine expect an ascending 410 → 940 nm array of exactly 18
channels. Firmware must:

1. read all 18 raw registers;
2. map each register to its datasheet centre;
3. sort ascending by centre;
4. store the centre with each channel (`wavelength_nm`);
5. reject a scan if any centre is missing or duplicated.

This is a contract requirement, not a display preference. It is also how a wrong
device-label assumption is caught before it reaches a model.

## 3. Electrical interface

| Item | Value / requirement |
|---|---|
| Supply | 3.3 V nominal. Do not use 5 V logic or a 5 V supply. |
| Host I2C address | `0x49` (7-bit) |
| Device select | Virtual register `0x4F`; master/satellite selection |
| Device type | `0x41` expected; hardware version `0x40`, firmware example `0x0C` (verify on the unit) |
| Logic levels | 3.3 V; the ESP32-S3 is compatible |
| Bus speed | 100 kHz safe default; 400 kHz only after signal-integrity checks |
| Pull-ups | Check for duplicated pull-ups when adding a Qwiic board to a custom bus |
| Cable | Keep short (< 30 cm) inside the enclosure; route away from the LED return currents |
| Decoupling | 100 nF at the sensor header plus bulk capacitance at the 3.3 V regulator |

The sensor current is small compared with the LEDs. Budget the **LED driver** and the
**Wi-Fi radio**, not the sensor die:

| Load | Typical / peak | Note |
|---|---|---|
| AS7265x triad | ~15 mA (3 × low-mA) | Quiescent; verify against the current datasheet |
| One LED at 100 mA | 100 mA | White, UV or IR; current accuracy is roughly ±30% |
| All three LEDs at 100 mA | 300 mA | Only for a deliberate multi-illumination mode |
| ESP32-S3 Wi-Fi | ~350 mA peak | Bursts during association/transmit |
| Regulator headroom | ≥ 1 A recommended | 5 V input, 3.3 V rail, thermal margin |

Do not run the LEDs at 100 mA continuously. They heat the sensor, drift the dark current
and shorten LED life. Use the lowest current that gives an acceptable white-reference
signal, and record the commanded current with every scan.

## 4. Optical head and cup geometry

The v1 sample presentation is a fixed, enclosed cup. Geometry is part of the
measurement, not a mechanical afterthought.

### 4.1 Recommended geometry

- Matte-black enclosure, light-tight when the lid is closed.
- Cup internal diameter 30-50 mm, fill depth 10-15 mm, with a fixed fill line.
- Sensor window at a fixed distance from the soil surface (target 15-25 mm; fix it in
  the mechanical drawing and never change it without recalibration).
- A black baffle between the LEDs and the sensor window to reduce direct stray light
  and specular glare.
- A flat, level soil surface. Strike off the surface with a straight edge; do not
  compact it.
- A removable, cleanable cup or liner. Soil dust is abrasive and will scratch optics.
- No ambient light path. A lid switch or magnetic interlock is preferred so a scan
  cannot start with the lid open.

The board's LEDs and sensors are coplanar, so a perfectly horizontal sample can send
specular reflection back into the sensor. A matte surface, a black baffle and a fixed
gap are the minimum mitigation. Characterise the residual specular component with a
glossy tile before trusting a model.

### 4.2 White reference

- Use a matte, stable white reference that fits the same cup and presents the same
  geometry as the sample. PTFE or a matte ceramic tile is preferred.
- Do not use office paper: optical brighteners fluoresce under UV and are not stable.
- Handle the reference by its edge only. Clean with the recommended method; do not
  abrasively polish it.
- Store it covered and protected from dust and sunlight.
- Record the reference serial number and reflectance certificate (if any) in the
  device record.

### 4.3 Dark reference

- Use a black, matte, light-tight cap or a cup filled with matte black material.
- The dark capture must use the **same gain and integration** as the sample capture.
- Do not assume the dark value is zero. Dark counts rise with temperature and
  integration time.

## 5. Illumination modes

### 5.1 White LED (5700 K)

The white LED is the primary source for reflectance. It gives useful signal across the
visible channels and into the red edge. Its output falls in the far red and NIR, so the
860, 900 and 940 nm channels will often be noise-limited. That is a property of the
source, not a bug to hide with gain.

Use white-only illumination for the standard reflectance scan. Do not mix UV or IR into
the reflectance capture: the spectrum would no longer be a white-referenced reflectance
measurement.

### 5.2 UV LED (405 nm)

The UV LED can excite fluorescence in organic matter, minerals and some contaminants.
This is a **separate diagnostic mode**, not a reflectance source:

- fluorescence adds emitted light on top of reflected light, so a UV scan is not
  comparable with a white scan;
- the 405 nm LED also contributes directly to the 410 and 435 nm channels;
- UV is an eye and skin hazard; the cup must be enclosed and interlocked.

If UV fluorescence is captured, store it as a separate scan mode with its own reference
and label. Never feed a UV scan into a reflectance model trained on white-LED data.

### 5.3 IR LED (875 nm)

The IR LED is a narrow-band source at 875 nm. It is useful for checking the NIR
channels and for dark-red reflectance, but it does not replace a broadband NIR source:

- it does not fill 900 or 940 nm;
- it does not provide the 1450/1940 nm water bands;
- it is not a SWIR source.

Do not describe an IR-LED scan as "NIR spectroscopy" in the report. Call it what it is:
an 875 nm LED reflectance check.

### 5.4 LED current

The driver supports 12.5, 25, 50 and 100 mA settings. The datasheet current accuracy is
roughly ±30%, so the commanded value is not a measurement of the actual current. Record
the commanded setting and treat the LED output as an uncontrolled variable unless the
board is characterised. LED aging changes output; the white reference captures that
change only if it is re-measured on the same schedule.

Recommended default for soil: 25 mA white, 25 mA IR, 12.5 mA UV. Increase only when the
white reference is below the signal target after integration and gain adjustment.

## 6. Acquisition settings

### 6.1 Gain

The hardware supports **1×, 3.7×, 16× and 64×**. The protocol schema currently lists
`[1, 3, 16, 64]`; the `3` is a rounding of 3.7. This must be reconciled before firmware
and app are frozen. Firmware must not silently round 3.7 to 3 and then report 3 as the
hardware setting.

### 6.2 Integration time

Integration is set in cycles, approximately **2.78 ms per cycle**, with a usable range
of about 2.78-711 ms. The library uses a 2.8 ms approximation and supports 0-255 cycles.
Use the datasheet formula in firmware and store the resulting milliseconds, not just the
cycle count.

### 6.3 Auto-exposure

A deterministic auto-exposure routine is required for repeatable scans:

1. Set gain to 16× and integration to ~140 ms.
2. Capture the white reference with all three LEDs off, then with white only.
3. Find the brightest channel. Adjust integration first (coarse), then gain (fine), to
   bring the brightest white channel to **70-85% of full scale** (about 46,000-56,000
   counts for a 16-bit ADC).
4. Never accept a white capture with any channel above 95% of full scale. If the
   brightest channel is still saturated at minimum integration, the reference or the
   LED is invalid; abort with `REFERENCE_INVALID`.
5. Lock gain and integration for the dark, white and sample captures of that scan.
6. Record the final gain, integration, LED currents and per-chip temperatures.

Do not auto-expose independently for each replicate: that would mix settings within one
scan and break reproducibility.

### 6.4 Replicates

- Minimum: 3 sample replicates.
- For calibration and repeatability studies: 3 reads × 3 independent repacks.
- Store every replicate; do not store only the mean.
- Compute and store per-channel standard deviation and SNR.

### 6.5 Proposed QC thresholds

These are **proposed engineering targets** and must be ratified at gates G1/G3/G4. They
are not regulatory limits.

| Check | Proposed threshold | Action |
|---|---|---|
| Dark counts | mean < 100, max < 500 per channel | warn; investigate light leak or warm sensor |
| White delta (`W − D`) | 10,000-60,000 counts on all channels | re-expose; `LOW_SIGNAL` below 1,000 |
| Saturation | any raw count ≥ 63,000 | `SATURATED`; lower integration/gain and retry |
| White repeatability | CV ≤ 2% for channels with `W − D` > 10,000 | re-seat reference |
| Sample repeatability | CV ≤ 5% for channels with signal > 5× noise | `LOW_SIGNAL` or `REFERENCE_INVALID` |
| SNR (white) | ≥ 20 | flag channel |
| SNR (sample) | ≥ 10 | flag channel |
| Chip temperature | flag > 50 °C; abort > 60 °C | cool, reduce LED duty cycle |
| Temperature drift during scan | ≤ 5 °C | re-reference and repeat |

The exact SNR definition must be fixed in firmware. A practical definition is
`SNR = (mean_signal − mean_dark) / std(dark)` using the dark replicate frames, with the
same gain and integration. The app must display the method, not just a number.

## 7. Sample preparation

For reflectance scans of mineral soil:

1. Air-dry the sample at ≤ 40 °C, away from direct sunlight and contamination.
2. Sieve to < 2 mm; remove stones, roots and visible organic fragments.
3. Homogenise thoroughly; quarter and recombine if needed.
4. Fill the cup to the fixed fill line. Do not compact.
5. Strike off the surface flat with a straight edge.
6. Scan 3 replicates; for calibration, repack and scan 3 more.
7. Record moisture basis. A reflectance scan of field-moist soil is not comparable with
   an air-dry scan unless the model was trained for it.

For biological samples (microbial biomass, enzymes, DNA), do not air-dry or sieve the
same way. Keep them field-moist and cold, and follow the biological SOP. A reflectance
scan and a biological assay may share a sample ID, but they are different preparation
streams.

## 8. Reflectance computation

For each channel:

```text
R = (S − D) / (W − D)
```

where `S` is the sample raw count, `D` is the dark raw count and `W` is the white
reference raw count, all at the same gain and integration.

Rules:

- Compute `R` only when `W − D` exceeds the documented threshold.
- If `S < D`, report `R = 0` **with an `invalid` or `low_signal` flag**; never clamp
  silently to a plausible value.
- Do not force `R` into 0-1. A sample can be brighter than the white reference; flag it
  as `out_of_range` and investigate.
- Store raw counts, calibrated values (if used), `R`, gain, integration, LED currents,
  temperatures, firmware version and calibration revision.
- Vendor "calibrated" values are not reflectance. They may be stored as a separate
  field, but the model must be trained on the same quantity that is stored. Do not mix
  vendor-calibrated values with raw-derived reflectance.

## 9. Thermal and power budget

| Item | Budget / rule |
|---|---|
| Sensor quiescent | ~15 mA for three devices |
| White LED | 25 mA default, 100 mA maximum |
| UV LED | 12.5 mA default, 100 mA maximum; enclose |
| IR LED | 25 mA default, 100 mA maximum |
| ESP32-S3 + Wi-Fi | ~350 mA peak |
| 3.3 V regulator | ≥ 1 A, with thermal margin |
| Bulk capacitance | ≥ 470 µF at the regulator input; 100 nF at the sensor |
| Warm-up | 60 s after power-on before the first reference |
| LED duty cycle | ≤ 10% for continuous operation; rest between scans |
| Enclosure | Ventilated or thermally coupled; do not seal heat sources in still air |

The sensor die temperature is reported by the chip and must be stored per scan. It is
not soil temperature and not ambient temperature. LED self-heating and the ESP32 radio
both bias it.

## 10. Bring-up checklist

Run this on every new board and after any optical/mechanical change:

- [ ] I2C ACK at `0x49`; device type reads `0x41` (or the documented value).
- [ ] Both satellites are detected (device-select register check).
- [ ] Hardware and firmware versions match the bill of materials.
- [ ] All 18 channels read; channel centres map to the datasheet table.
- [ ] LED white, UV and IR enable independently; current setting is read back.
- [ ] Dark capture with all LEDs off is below the dark threshold.
- [ ] White capture reaches 70-85% full scale without saturation.
- [ ] Repeat 10 white captures; per-channel CV is within target.
- [ ] Repeat 10 dark captures; drift is within target.
- [ ] Temperature registers respond to a warm-up and agree within a few °C.
- [ ] A known matte grey tile gives a stable, plausible reflectance shape.
- [ ] A disconnected sensor produces a fault, not a zero-filled scan.
- [ ] Ring buffer retrieves a completed scan after a simulated disconnect.

## 11. Failure modes and honest handling

| Failure | Detection | Required behaviour |
|---|---|---|
| Sensor absent / wrong ID | I2C NACK, device type mismatch | block scanning, show `NOT_FITTED` or fault |
| Satellite missing | device-select check | block scanning; do not read partial channels |
| White reference saturated | raw ≥ 63,000 after minimum integration | `REFERENCE_INVALID`; no reflectance |
| White reference too dark | `W − D` < 1,000 | `REFERENCE_INVALID`; check LED/reference |
| Dark frame leaking light | dark mean > threshold | warn; re-cap; do not subtract a bad dark |
| Sample too dark | SNR < 10 or `S − D` near noise | `LOW_SIGNAL`; no fabricated value |
| LED aging | white delta trend falls over time | schedule replacement; re-reference |
| Thermal drift | chip temperature rising > 5 °C during scan | pause, cool, repeat |
| Stray light / lid open | dark or white anomaly | abort; interlock if fitted |
| I2C bus lock-up | timeouts | reset bus, re-init sensor, log fault |

## 12. Safe use

- **UV:** 405 nm is a potential eye and skin hazard. Keep the cup enclosed, interlock
  the lid, and never look into the LED. Do not rely on a generic "low power" claim.
- **Heat:** LEDs and the ESP32 can become hot. Let the head cool before handling; do not
  cover the vents.
- **Dust:** fine soil dust is abrasive and a respiratory irritant. Use a removable cup,
  clean with a damp wipe, and avoid dry compressed air that spreads dust.
- **Electrical:** 3.3 V only. Follow lithium-battery safety rules for the pack and
  charging circuit.
- **No agronomic prescription:** a reflectance estimate is not a fertilizer, lime,
  gypsum or irrigation recommendation. The app must route decisions to a qualified
  agronomist and to laboratory confirmation where required.

## 13. Acceptance targets for the device (proposed)

These are engineering targets for G1/G2, not certified specifications:

| Target | Proposed value |
|---|---|
| Scan time (3 replicates, dark + white) | < 60 s (NFR-001) |
| White-reference repeatability | CV ≤ 2% per channel |
| Sample repeatability (same pack) | CV ≤ 5% per channel |
| Sample reproducibility (repack) | CV ≤ 10% per channel |
| Channel count | exactly 18, 410-940 nm, no interpolation |
| Saturation handling | zero accepted saturated channels in a `complete` scan |
| Dark subtraction | applied per scan at the scan's gain/integration |
| Temperature recording | all three chips, every scan |
| Data provenance | raw counts + settings + firmware + calibration revision |

If a target cannot be met, the correct response is to narrow the claimed parameter set,
not to relax the QC.

## 14. References

- AMS AS7265x datasheet:
  <https://cdn.sparkfun.com/assets/c/2/9/0/a/AS7265x_Datasheet.pdf>
- SparkFun Triad hookup guide:
  <https://learn.sparkfun.com/tutorials/spectral-triad-as7265x-hookup-guide>
- SparkFun AS7265x Arduino library (register map, device select, gain and LED API):
  <https://github.com/sparkfun/SparkFun_AS7265x_Arduino_Library>
- SparkFun Triad product page: <https://www.sparkfun.com/products/15050>
- OSSL manual: <https://soilspectroscopy.github.io/ossl-manual/>
- AgriNex method and citation register: [`soil-parameters/METHODS.md`](soil-parameters/METHODS.md)

Where the datasheet and the tutorial disagree on device labels, the datasheet channel
centres and a bench check win. Record the result in the device bring-up record.
