# Bring-Up Checklist (G1 gate)

This checklist is for the first physical AgriNex Soil Analyser built from the
`as7265x-soil-analyzer` firmware. It is deliberately strict: a scan that has not
passed these checks is a bench artefact, not a measurement.

Record for every run: board serial, firmware version, sensor serial (if
readable), operator, date/time UTC, ambient temperature, supply voltage and the
reference standard used.

## 1. Safety and power

- [ ] 3.3 V logic only; AS7265x has no 5 V tolerance.
- [ ] Bench supply current limit set to 300 mA before first power-on.
- [ ] Polarised connector verified; no reverse insertion possible.
- [ ] ESP32-S3 and sensor share ground; I2C pull-ups present (Qwiic board has them).
- [ ] LEDs disconnected or current-limited during first boot.
- [ ] Enclosure has no exposed mains, sharp edges or liquid path to electronics.

## 2. Electrical bring-up

- [ ] 3.3 V rail within 3.2-3.4 V at the sensor connector under load.
- [ ] Boot current < 250 mA with LEDs off; record idle current.
- [ ] I2C scan sees `0x49`; no other unexpected device.
- [ ] `GET /api/v1/status` reports `sensor_present: true`.
- [ ] Hardware version and firmware version in `GET /api/v1/device` match the board.
- [ ] Sensor EEPROM boot wait (1.2 s) confirmed; probe retries succeed on cold boot.
- [ ] Brown-out during Wi-Fi association does not reset the device (repeat 10x).

## 3. Optical and thermal

- [ ] Dark scan with the window covered returns near-zero counts.
- [ ] White reference scan with the supplied standard is not saturated at
      integration 140 ms, gain 16, white LED 50 mA.
- [ ] Saturation path halves integration and reduces gain as designed; the
      reported settings explain the result.
- [ ] Low-signal path increases integration up to 711 ms; result is flagged
      `LOW_SIGNAL`, not silently zero.
- [ ] LED white/UV/IR are mutually exclusive; only the requested channel shows
      non-zero `led_currents_ma`.
- [ ] Thermal guard turns illumination off at the configured limit; recovery
      requires cooling and a new scan.
- [ ] Enclosure temperature rise after 10 consecutive scans is recorded and
      below the design limit.

## 4. Channel mapping

The AS7265x allocation is interleaved. Verify on hardware, not by assumption:

| Logical slot | Wavelength | Physical device | Register block |
|---|---|---|---|
| 0-5 | 410-535 nm | AS72653 | A-F |
| 6, 7 | 560, 585 nm | AS72652 | G, H |
| 8 | 610 nm | AS72651 | R |
| 9 | 645 nm | AS72652 | I |
| 10 | 680 nm | AS72651 | S |
| 11 | 705 nm | AS72652 | J |
| 12-15 | 730-810 nm | AS72651 | T-W |
| 16, 17 | 900, 940 nm | AS72652 | K, L |

- [ ] A narrow-band source or monochromator confirms each slot's label.
- [ ] 900 nm and 940 nm respond on AS72652, not AS72651.
- [ ] Raw slots are MSB-first; a known bright source gives plausible counts.
- [ ] Calibrated values from the sensor's factory coefficients are recorded but
      never treated as reflectance without dark/white correction.

## 5. Acquisition workflow

- [ ] Warm-up covers at least 1200 ms before the first scan.
- [ ] Dark reference captures with all LEDs off.
- [ ] White reference captures under the same illumination as the sample.
- [ ] A change of integration, gain or current invalidates the cached reference.
- [ ] 1-5 replicates produce per-replicate arrays, not just an average.
- [ ] Abort between stages stops LEDs and returns `aborted`.
- [ ] A second scan request during an active scan returns `409 BUSY`.
- [ ] Completed scan is written to LittleFS and survives a power cycle.
- [ ] Ring buffer keeps the newest 64 scans and reports the correct count.
- [ ] Checksum in the stored JSON verifies after export.

## 6. Network and API

- [ ] SoftAP SSID matches `AgriNex-Soil-XXXX` and uses WPA2.
- [ ] `agrinex-soil.local` resolves over mDNS from Android and desktop.
- [ ] REST endpoints return schema-valid JSON (`protocol/tests` vectors).
- [ ] WebSocket `/ws/v1` sends DEVICE_INFO on connect and events during a scan.
- [ ] Phone disconnect mid-scan does not lose the completed scan.
- [ ] Two phones: second client can read but cannot start a concurrent scan.
- [ ] All responses are `Cache-Control: no-store`.

## 7. Failure injection

- [ ] Sensor unplugged at boot: API still starts, status says `sensor_present: false`.
- [ ] Sensor unplugged during scan: scan ends `error`, LEDs off, no partial scan
      marked complete.
- [ ] I2C NACK / timeout is counted in diagnostics.
- [ ] Wi-Fi client detach mid-frame is recovered; sequence gap is visible.
- [ ] Low supply (3.0 V) produces a safe failure, not corrupted calibration.
- [ ] Watchdog reset reason is recorded after an induced hang (bench only).

## 8. Evidence package

- [ ] Photos of the setup, including probe-to-cup geometry and light sealing.
- [ ] Raw JSON for dark, white and at least three soil samples.
- [ ] Repeatability: 10 scans of the same cup, coefficient of variation per channel.
- [ ] Paired laboratory result for at least one sample, with method and units.
- [ ] Signed statement of what passed, what failed and what remains unverified.

Passing G1 proves the instrument acquires honest, traceable signals. It does not
prove agronomic accuracy; that requires the paired calibration study in
`docs/v0.3/CALIBRATION_PROTOCOL.md`.
