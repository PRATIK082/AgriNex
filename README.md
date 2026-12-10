# AgriNex
## Open-source Autonomous Agriculture Intelligence & Robotics Platform

![AgriNex](docs/assets/agrinex-hero.svg)

**Mission:** make precision and autonomous agriculture accessible through interoperable AI, agronomy, robotics, sensing, simulation and open engineering.

AgriNex is a modular research and engineering programme for the complete agricultural lifecycle: land intelligence and preparation, seeding, irrigation, nutrition, crop protection, continuous plant-health monitoring, harvesting, post-harvest operations and market intelligence.

> **North star:** a farm that can sense, reason, plan, act and verify with minimal routine human intervention—while people retain control of safety-critical, regulated and high-impact decisions.

### Current engineering status
V0.1 is merged to `main`; API CI passed on 2026-11-25. The API remains a local demonstrator. Production identity/tenant isolation, PostGIS migrations and ROS simulation validation are pending. Start with the [next-activities and research plan](docs/engineering/MASTER_PLAN_AND_RESEARCH.md).

### Start here
- [Complete project blueprint](docs/COMPLETE_BLUEPRINT.md)
- [Research and competitor catalogue](docs/RESEARCH_CATALOG.md)
- [System architecture](docs/ARCHITECTURE.md)
- [Robotics and hardware plan](docs/ROBOTICS_HARDWARE.md)
- [Agronomy and AI plan](docs/AGRONOMY_AI.md)
- [Market intelligence](docs/MARKET_INTELLIGENCE.md)
- [Standards and safety](docs/STANDARDS_SAFETY.md)
- [Soil, Seed, Leaf & Plant Intelligence](docs/v0.2/SOIL_SEED_LEAF_PLANT_INTELLIGENCE.md)
- [Engineering master plan and research](docs/engineering/MASTER_PLAN_AND_RESEARCH.md)
- [Roadmap](docs/ROADMAP.md)
- [Repository structure](docs/REPOSITORY_STRUCTURE.md)

### 15 engineering domains
AGX-01 Farm Digital Twin; AGX-02 Agricultural Data Intelligence; AGX-03 AI Agronomist; AGX-04 Soil Intelligence; AGX-05 Land Preparation; AGX-06 Seeding and Planting; AGX-07 Irrigation; AGX-08 Nutrition/Fertigation; AGX-09 Crop Protection; AGX-10 Aerial Robotics; AGX-11 Ground Robotics; AGX-12 Crop Health Intelligence; AGX-13 Harvest/Post-Harvest; AGX-14 Market Intelligence; AGX-15 Farm Autonomy Orchestrator.

![AgriNex architecture](docs/assets/agrinex-architecture.svg)

### Initial technology direction
React/TypeScript; Python/FastAPI; PostgreSQL/PostGIS; GDAL/Rasterio/QGIS; PyTorch/OpenCV/ONNX; ROS 2/Nav2/Gazebo; MQTT; TimescaleDB; S3-compatible object storage; OR-Tools; OpenTelemetry/Prometheus/Grafana; embedded C/C++/Rust. Pin supported versions only after implementation ADRs.

### Build strategy
Research and requirements → digital farm/digital twin → evidence-bearing agronomy → supervised irrigation and drone data → simulated robotics → controlled field pilot → progressively add seeding, weeding, application, harvest and market workflows.

### Safety status
This repository is an architecture/research blueprint, not production farm-control software, a certified machine, an approved pesticide system or validated agronomic advice. Physical autonomy requires independent safety controls, emergency stop, safe-state behavior, geofencing, local watchdogs, human oversight, legal approvals and controlled validation. Cloud AI/LLMs must never bypass machine safety.

### Open-source policy
Core software is proposed under Apache-2.0. Hardware designs, datasets, model weights and documentation may require separate licenses. Review provenance, compatibility, trademarks, patents and upstream terms before reuse. See [CONTRIBUTING](CONTRIBUTING.md) and the complete blueprint.


### Soil Analyser engineering workstream (V0.3)
The next research increment defines the Android-connected hybrid soil analyser and embedded device concept:
- [Device and 350–2500 nm spectrometer architecture](docs/v0.3/SOIL_ANALYSER_DEVICE_AND_SPECTROMETER.md)
- [Android app and API specification](docs/v0.3/SOIL_ANALYSER_ANDROID_APP_AND_API.md)
- [Embedded firmware and communication protocol](docs/v0.3/SOIL_ANALYSER_FIRMWARE_AND_PROTOCOL.md)
- [OpenCode implementation prompts](docs/prompts/AGRINEX_SOIL_ANALYSER_DEVELOPMENT_PROMPTS.md)

The design separates direct field sensing, reagent assays, spectral estimates, optional XRF screening and laboratory/biological tests. It does not claim that one probe or a Vis–NIR spectrum can directly measure every nutrient, metal or microbial property.

### Soil Analyser (V0.3) implementation
Spec 001 turns the V0.3 concept into a contract-first implementation slice:
- [Feature specification](specs/001-as7265x-soil-analyzer/spec.md) — acceptance scenarios, FR/NFR/SC and scope boundaries.
- [Protocol package](protocol/README.md) — REST/OpenAPI, JSON Schemas, AGX1 framing, simulator and contract tests.
- [Firmware](hardware/firmware/as7265x-soil-analyzer/) — ESP-IDF 5.x application for the ESP32-S3: AS7265x driver, dark/white/replicate scan engine, LED thermal guard, LittleFS scan ring, WPA2 SoftAP, REST v1 and AGX1 WebSocket. Host tests and the ESP-IDF target build pass in CI; no physical board or sensor has been tested.
- [Android app](platform/mobile/android/apps/soil-analyzer/) — offline-first Compose app with manual device address, 18-band spectrum chart, Room provenance store, evidence-classed analysis, CSV export and deterministic PDF report. 28 JVM tests and the debug build pass locally and in CI; no hardware or SoftAP run yet. mDNS/QR discovery is not implemented.
- [Soil parameter catalogue](docs/v0.3/soil-parameters/CATALOG.md) — parameter IDs, units/basis, reference methods and evidence classes.
- [Soil analyser CI](.github/workflows/soil-analyzer-ci.yml) — protocol, analysis, firmware-host, ESP-IDF target build and Android jobs; all five passed on 2026-12-10.

Status: contracts, firmware, Android app and analysis package are implemented and pass their local/CI-testable layers, including the ESP32-S3 target build and the Android JVM suite. No hardware-in-the-loop or paired laboratory validation has been performed; the only bundled carbon model is a synthetic demo. See the [test matrix](docs/v0.3/SOIL_ANALYZER_TEST_MATRIX.md) and the [requirements checklist](specs/001-as7265x-soil-analyzer/checklists/requirements.md) for per-requirement evidence and open release gates.
