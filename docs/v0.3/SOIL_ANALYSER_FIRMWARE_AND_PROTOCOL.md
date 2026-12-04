# AgriNex Soil Analyser — Embedded Firmware & Device Protocol Specification (V0.3)

**Status:** implementation-ready software architecture draft; hardware interfaces remain subject to supplier selection and bench validation.  
**Firmware language:** C17 for MCU firmware; C++/Python may be used in test harnesses and host tools.  
**Primary responsibilities:** safe sensor acquisition, calibration application, device health, RS-485 communication and reliable delivery of measurements to Android.

## 1. Embedded design objectives

The firmware shall:
- Acquire only the sensors fitted and enabled in the device capability manifest.
- Preserve raw measurements, calibration identity, time, units and quality flags.
- Support an RS-485/Modbus RTU expansion interface and a separate Android-facing USB protocol.
- Expose a stable device identity, hardware revision, firmware version and capabilities.
- Detect disconnection, short/open sensor, out-of-range input, stale conversion, ADC/reference fault, power fault and over-temperature.
- Never create a fabricated zero value for a failed or absent sensor.
- Never actuate fertilizer, pesticide, irrigation or a vehicle from a soil-test result.
- Allow calibration/service functions only to authorized service workflows.
- Remain testable on a desktop host without the physical PCB.

## 2. Recommended hardware partition

### 2.1 Proof-of-concept controller

Evaluate an ESP32-S3-class MCU where USB device/CDC, UART, SPI, I2C and BLE/Wi-Fi are useful for a prototype. Evaluate STM32G4/U5-class MCUs where analogue front-end control, deterministic sampling and product lifecycle are priorities. This is a candidate shortlist, not a frozen BOM.

Do not rely on an MCU's internal ADC for high-impedance pH/ion-selective measurement without a complete error-budget study. Use an appropriate external analogue front end and ADC, guarded high-impedance layout, clean reference and protection.

### 2.2 Product architecture options

**Option A — MCU owns sensors; OEM spectrometer owns optics.** The MCU samples pH/EC/moisture/temp and optional electrochemical channels. The spectrometer module has its own USB or vendor controller. Both devices connect through a powered USB host hub to the Android phone if the vendor supports Android USB access. This is the simplest early integration.

**Option B — MCU plus spectrometer controller.** The vendor's spectrometer controller outputs scan vectors over a documented UART/SPI/USB interface. The MCU or compute companion validates framing and passes scans to Android. This is preferred where the OEM provides a stable embedded interface.

**Option C — embedded Linux companion plus safety/sensor MCU.** The Linux SOM hosts the spectrometer, manages large spectral data and exposes one stable USB interface to Android. A separate MCU owns deterministic sampling, watchdog, power/thermal supervision and hardware faults. Select this only when the spectrometer interface or data processing requires a host operating system.

A single low-cost MCU cannot be assumed to host a USB spectrometer and simultaneously behave as a USB peripheral to an Android phone. Confirm USB controller count, host/device role, PHY, memory, DMA, protocol and power before selecting the MCU.

## 3. Functional firmware architecture

Use layers with explicit interfaces:

1. **Boot and platform:** clock, reset cause, brownout, watchdog, interrupt priorities, pin mux, power rails and board revision.
2. **HAL/BSP:** ADC, GPIO, UART, SPI, I2C, USB device, timers, DMA, flash and temperature.
3. **Sensor drivers:** pH/ISE analogue front end, EC, temperature, moisture, reagent photometer and optional physical sensors.
4. **Acquisition scheduler:** sensor-specific integration/conversion time, polling cadence, warm-up, settling time and sample synchronisation.
5. **Calibration service:** coefficient validation, calibration ID, temperature compensation, offset/slope tracking, expiry and service events.
6. **Measurement normaliser:** units, scaling, valid range, uncertainty estimate and evidence class.
7. **Modbus RTU engine:** frame assembly, CRC, direction control, timeout, exception handling and bounded retries.
8. **AgriNex USB protocol:** device capabilities, commands, status events, sensor snapshot and spectrum chunk transfer.
9. **Diagnostics and event log:** fault codes, counters, reset history, calibration history and protocol trace ring buffer.
10. **Storage:** atomic configuration/calibration updates, versioning, checksum and power-loss recovery.
11. **Bootloader/update:** signed firmware image, hardware compatibility, rollback slot or recovery path, version anti-rollback policy where feasible.
12. **Safety/power supervisor:** hardware interlocks for lamp/thermal loads, current/temperature/voltage monitoring and defined safe-off state.

The spectrometer's internal acquisition firmware is controlled by its supplier. AgriNex must implement only documented interfaces and must not reverse-engineer undocumented commands for a commercial module.

## 4. RS-485 and Modbus RTU implementation

### 4.1 Bus rules

- Two-wire half-duplex RS-485.
- One bus master per physical bus at a time.
- Unique slave ID for each peripheral.
- Configurable baud/parity/data bits/stop bits, with a documented factory default.
- Switchable 120-ohm termination at the physical ends of the bus; bias network at one defined point.
- Fail-safe state when no driver is enabled.
- Transceiver direction control with transmit-complete awareness, not merely FIFO-empty.
- Receive timeout, CRC validation, exception-code support and diagnostics.
- ESD/surge and common-mode design review for field wiring.
- Galvanic isolation for field-port configuration where required by the system risk and grounding analysis.

### 4.2 Modbus implementation scope

For measurement reads use function code 04 for input registers where appropriate; use function code 03 only where the device's documented map defines measurements in holding registers. Configuration writes should be disabled by default. Modbus RTU frames include an address, function code, data and CRC; RTU framing uses inter-frame silence and the serial guide must be followed. Use the current Modbus serial/application specification, not an obsolete legacy guide.

### 4.3 Proposed AgriNex register-map draft

This map is a **proposal for AgriNex devices only**, not a claim about third-party probes. Freeze addresses and scales only after interface-control review.

| Input register offset | Name | Proposed encoding | Meaning |
|---|---|---|---|
| 0x0000 | device_status | bitfield | ready, busy, calibration_due, sensor_fault, low_battery, over_temperature |
| 0x0001 | capability_page | uint16 | page of supported-channel bitmap |
| 0x0002 | capability_bits_0 | uint16 | bit map for fitted sensor channels |
| 0x0003 | measurement_sequence | uint16 | increments after each complete acquisition cycle |
| 0x0010 | soil_ph_x100 | uint16 | pH × 100, only when channel is fitted and valid |
| 0x0011 | soil_ec_us_cm | uint16 | EC in µS/cm, method/configuration in profile |
| 0x0012 | soil_moisture_x100 | uint16 | % × 100 or other explicitly declared basis |
| 0x0013 | soil_temperature_x100 | int16 | °C × 100 |
| 0x0014 | nitrate_n_x10 | uint16 | mg/kg N × 10; only if supported by a validated channel/assay |
| 0x0015 | ammonium_n_x10 | uint16 | mg/kg N × 10; only if supported |
| 0x0016 | potassium_x10 | uint16 | mg/kg K × 10; only if supported |
| 0x0017 | result_validity | bitfield | per-channel validity flags |
| 0x0018 | sensor_age_seconds | uint16 | age of latest complete cycle |
| 0x0020 | device_fault_code | uint16 | active fault code |
| 0x0021 | calibration_revision | uint16 | active calibration revision |

Rules:
- An absent channel is identified by capability bits, not by a zero register.
- A failed reading is invalidated with validity/status bits and a reason code.
- Scale, basis, unit, extraction method and sensor model are defined in the versioned device profile.
- If a parameter needs 32-bit precision or float encoding, assign two registers and explicitly define byte and word order.
- The phone must display the raw register and decoded engineering value during commissioning.
- Do not claim that a generic NPK probe's output is agronomically valid until paired validation passes.

## 5. AgriNex USB device protocol

USB CDC-ACM is suitable for initial low-rate sensor/status communication. For bulk spectra, use the OEM vendor driver or a well-defined bulk transfer interface. The app and firmware shall negotiate protocol version and capabilities at connection time.

### 5.1 Commands

- HELLO / GET_DEVICE_INFO
- GET_CAPABILITIES
- GET_STATUS
- READ_SENSOR_SNAPSHOT
- START_SENSOR_STREAM / STOP_SENSOR_STREAM
- START_SPECTRAL_SCAN / ABORT_SCAN
- GET_SCAN_METADATA / GET_SCAN_CHUNK
- CAPTURE_DARK_REFERENCE / CAPTURE_WHITE_REFERENCE
- GET_CALIBRATION_INFO
- GET_DIAGNOSTICS
- SET_SAMPLE_CONTEXT (sample ID only; metadata remains owned by app)
- ENTER_SERVICE_MODE (restricted, explicit operator action)

Commands that change calibration, firmware, actuator state or configuration require a separate service authorization. Soil testing firmware shall not include fertilizer or pesticide application actuation commands.

### 5.2 Framing proposal

For an initial console prototype use newline-delimited JSON with a strict schema and maximum message length. For production streaming, use a binary framed protocol:

| Field | Purpose |
|---|---|
| Magic | fixed sync bytes, e.g. AGX1 |
| Protocol version | major/minor |
| Message type | command, response, event, sensor data, scan metadata or scan chunk |
| Flags | response/error/chunk/final/retry |
| Sequence ID | request/response correlation |
| Payload length | bounded byte count |
| Payload | CBOR or compact typed payload; no implicit units |
| Checksum | CRC32 for frame corruption detection |

For a spectrum, send metadata first (scan ID, wavelength table/reference, segment ID, sample integration, gain, temperature, calibration IDs and count), then chunked raw counts. Include offset/index and checksum for every chunk. The app validates completeness before declaring the scan successful.

### 5.3 Time and identity

Use a monotonic MCU timer for interval measurement. Wall-clock timestamps are supplied by the phone after connection and marked as app-assigned time unless the device has a trusted RTC. Persist boot counter and sequence number so duplicate or lost events can be detected after reconnect.

## 6. Sensor electronics and acquisition notes

### pH channel
Use a high-input-impedance buffer, protected connector, stable reference and low-leakage board layout. Define calibration buffers, slope/offset acceptance, temperature compensation assumptions, cleaning, storage and electrode lifetime. Record calibration values rather than only a "calibrated" boolean.

### EC channel
Define the cell constant, excitation method, frequency, electrode geometry and temperature compensation. Specify whether the result is pore water, soil slurry, saturation extract or another defined method. EC values from different soil:water ratios are not interchangeable.

### Moisture / temperature
Declare the moisture basis (volumetric water content, gravimetric moisture or sensor-specific index), soil calibration and temperature range. Record soil texture/installation geometry. A sensor index must not be labelled as volumetric water content before validation.

### Ion-selective channels
Use appropriate high-impedance readout and reference electrode; monitor offset, slope, drift, interference, ionic strength and temperature. Require a method-specific sample/extract preparation. The app must show ion result as unavailable when the channel is not fitted or its calibration has failed.

### Reagent photometry
Use fixed optical geometry, controlled LED wavelength/intensity, dark/blank/standard reads, reagent lot/expiry, exact reaction time and temperature. Include consumable detection/identification and waste handling. Keep reagent procedures in the controlled test protocol.

### Spectrometer
The OEM owns wavelength calibration and detector control. The AgriNex integration stores vendor firmware/calibration identity, raw arrays and reference scans. Check warm-up, cooled-detector ready state, gain, integration time, dark current, saturation and temperature before each scan.

## 7. Error model and diagnostics

Every acquisition returns a typed status, not just a numeric value.

Suggested status codes:
- OK
- NOT_FITTED
- NOT_READY
- WARMUP_REQUIRED
- CALIBRATION_MISSING
- CALIBRATION_EXPIRED
- SENSOR_OPEN
- SENSOR_SHORT
- OUT_OF_RANGE
- SATURATED
- STALE
- LOW_SIGNAL
- REFERENCE_INVALID
- COMMUNICATION_TIMEOUT
- MODBUS_CRC_ERROR
- MODBUS_EXCEPTION
- BUFFER_OVERFLOW
- POWER_LOW
- OVER_TEMPERATURE
- INTERNAL_FAULT

Include counters for Modbus requests/responses/timeouts/CRC errors, USB frames/CRC errors/dropped chunks, scan success/failure, calibration events, resets and watchdog triggers. The Android app should be able to retrieve a bounded diagnostic snapshot without entering service mode.

## 8. Firmware security and serviceability

- Unique device identity and provisioned credentials for backend registration.
- Signed firmware updates where supported; verify signature before install.
- Rollback to a known-good image after failed update.
- Calibration/configuration update must be atomic and checksummed.
- Debug interfaces disabled/locked for production hardware; service unlock is logged.
- No cloud command can bypass physical safety interlocks.
- No secrets or farmer identity in UART logs.
- Maintain hardware/firmware compatibility metadata and a software bill of materials.
- Use a versioned calibration file; retain previous calibration for audit.
- Use secure boot and flash encryption only where supported and justified by threat/risk analysis.

## 9. Embedded software repository layout proposal

~~~~text
firmware/
  CMakeLists.txt
  README.md
  docs/
    board-interface-control.md
    calibration-protocol.md
    modbus-register-map.md
    usb-protocol.md
    fault-catalogue.md
  app/
    main.c
    acquisition_service.c
    device_state_machine.c
  bsp/
    board_init.c
    pinmap.h
    power_monitor.c
  drivers/
    ph_frontend/
    ec_frontend/
    moisture/
    temperature/
    rs485/
    spectrometer_adapter/
  protocol/
    modbus_rtu/
    agrinex_usb/
    crc/
  services/
    calibration/
    measurement/
    diagnostics/
    storage/
    update/
  tests/
    unit/
    host/
    hil/
  tools/
    modbus_simulator/
    usb_protocol_cli/
~~~~

The final layout follows the selected MCU vendor SDK and build system; this is a logical module partition, not a mandate to copy this tree blindly.

## 10. Verification strategy

### Host unit tests
- CRC and Modbus frame decode/encode.
- Register scale, signedness, float byte/word order and bounds.
- Sensor calibration application, temperature compensation and invalid-state propagation.
- USB frame parser, chunk indexing, checksum, timeout and duplicate sequence handling.
- Configuration parser, versioning, integrity and power-loss recovery.

### Hardware-in-loop tests
- Sensor open/short, cable disconnect, low/high input, injected noise, temperature extremes and brownout.
- RS-485 A/B reversal, wrong slave ID, missing termination, bias and cable fault, timeout and CRC corruption.
- USB attach/detach during a frame, host reset, phone reboot, partial transfer and retry.
- Spectrometer not ready, dark/white reference failure, saturation, bad pixel, detector temperature alarm and incomplete chunk.
- Calibration boundary, drift and service update.
- Battery low and thermal fault cause illumination to stop safely.

### Agronomic acceptance
A firmware test can prove accurate acquisition of an electrical signal; it cannot prove that the soil measurand is agronomically accurate. Every sensor channel separately needs paired reference-method validation and a signed capability statement.

## 11. Embedded references

- Modbus specifications: https://www.modbus.org/modbus-specifications
- Android USB host overview: https://developer.android.com/develop/connectivity/usb/host
- usb-serial-for-android: https://github.com/mik3y/usb-serial-for-android
- Spectrometer OEM interface candidate: https://www.hamamatsu.com/eu/en/product/optical-sensors/spectrometers/mini-spectrometer/C11118GA.html
- Full-range reference instrument: https://www.malvernpanalytical.com/en/products/product-range/asd-range/fieldspec-range/fieldspec4-hi-res-high-resolution-spectroradiometer
