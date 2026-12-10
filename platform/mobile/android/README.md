# AgriNex Android Apps

Android applications live under `apps/`. Each app is an independent Gradle project (own wrapper/settings) until a shared multi-module workspace is justified.

## Apps

| App | Path | Purpose | Status |
|---|---|---|---|
| Soil Sensor RS485 (NPK) | `apps/soil-sensor-rs485/` | USB/RS485 Modbus soil probe reader (NPK/EC/moisture/pH/temp) with live dashboard, charts, history, and export | Prototype baseline imported |

## Build notes

- Use the Android Gradle Plugin / JDK versions declared by each app.
- Do not commit `local.properties`, keystores, build outputs, or generated IDE files.
- Hardware-facing changes must be validated against real devices; the emulator does not validate USB RS485 behaviour.
