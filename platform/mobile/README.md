# AgriNex Mobile

This workspace holds AgriNex Android/mobile applications for field and operator use.

## Status

Early workspace. The first imported baseline is an RS485 Modbus soil-sensor app. Additional apps will be added as separate, scoped modules.

## Planned app families

- **Soil and sensor tools** — USB/RS485/BLE sensor bring-up, live readings, logs, calibration, and field capture (for example NPK/EC/moisture/pH probes and the AgriNex Soil Analyser).
- **Drone operations** — mission status, scouting views, telemetry, and field task handoff (integrates with AgriNex mission/device contracts).
- **Farm data and analysis** — dashboards, history, reports, advisories, and offline-first sync with the AgriNex platform API.

## Structure

```text
platform/mobile/
  android/
    apps/      # Individual Android applications
    shared/    # Shared Android libraries (planned; create only when a real shared need exists)
```

## Principles

- Offline-first for field use; sync is explicit and auditable.
- No secrets, tokens, or private datasets in the repo.
- Device protocols and sample provenance must be visible in the UI and exports (see `docs/v0.3/SOIL_ANALYSER_ANDROID_APP_AND_API.md`).
- Each app keeps its own build, tests, and release notes; shared code is extracted only after a second real consumer exists.
