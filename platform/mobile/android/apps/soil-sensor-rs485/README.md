# Soil Sensor RS485 (NPK) — Android Baseline

Prototype Android app for reading soil sensors over RS485 Modbus RTU via a USB-to-RS485 (Type-C/OTG) adapter.

This is an imported baseline for the AgriNex mobile platform. It is **not** a production release and has not been validated as a complete AgriNex soil-analyser product.

## What it does

- Connects to a USB serial adapter (RS485) and polls Modbus RTU sensors.
- Shows live parameter cards (moisture, temperature, EC, pH, N/P/K and other configured registers).
- Real-time communication log with size cap/rotation.
- Trend charts (live poll / history) and history view.
- CSV/PDF/HTML report export.
- Sensor profile/config management (JSON-backed profiles, configurable registers/scales/thresholds).

## Stack

- Kotlin, Jetpack Compose (Material 3), MVVM + Hilt
- Room (local storage), DataStore (settings)
- `usb-serial-for-android` for USB serial, custom Modbus RTU handling
- Min SDK 28 / Target SDK 34

## Project layout

```text
app/src/main/kotlin/com/rs485npk/
  data/        # Modbus/USB manager, Room, preferences, repository
  domain/      # Sensor/profile models and repository contract
  presentation/# Compose screens (dashboard, charts, history, settings)
  util/        # Export and config helpers
app/src/main/assets/sensor_profiles.json
```

See `PROJECT_REFERENCE.md` for implementation notes and `PROJECT_PLAN.md` for the original plan.

## Build

Prerequisites: Android SDK + JDK 17 (Android Studio JBR works).

```bash
# from this directory
./gradlew assembleDebug
```

Windows:

```powershell
.\gradlew.bat assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk` (not committed).

## Hardware / validation notes

- Real USB RS485 hardware is required for end-to-end validation; emulator does not cover USB OTG serial.
- Confirm the sensor register map, units, byte/word order, and scaling against the device datasheet before trusting readings.
- Do not treat readings as agronomic recommendations without calibration and the evidence/provenance rules in `docs/v0.3/SOIL_ANALYSER_ANDROID_APP_AND_API.md`.

## AgriNex integration direction

Planned evolution (separate tracked work): align data model with AgriNex sample/provenance contracts, add signed device profiles, offline sync to the AgriNex API, and split reusable sensor/protocol code into shared modules when a second app needs it.
