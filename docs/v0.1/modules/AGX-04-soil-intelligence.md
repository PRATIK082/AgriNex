# AGX-04 — Soil Intelligence

## Purpose
Soil profiles, sampling, laboratory results and spatial variability.

## Functional requirements
- AGX-04-FR-001: Record sample location/depth/method/date/collector
- AGX-04-FR-002: chain of custody
- AGX-04-FR-003: result with unit/detection limit/uncertainty/lab
- AGX-04-FR-004: distinguish measurement from interpolation
- AGX-04-FR-005: method-tag pH/EC/texture/carbon/nutrients
- AGX-04-FR-006: spatial layer CRS/resolution/source
- AGX-04-FR-007: crop/season/depth-specific interpretation
- AGX-04-FR-008: stale/conflict flags.

## Data ownership and interfaces
Own SoilProfile, SoilSample, LabResult, SoilLayer; consumes GIS/LIMS; serves AGX-03/07/08.

## Acceptance, safety and security
Preserve method, depth, units and provenance. No universal threshold without crop/region/method context.

## V0.2 extension — comprehensive soil testing
Support the Indian SHC panel (available N/P/K/S; Zn/Fe/Cu/Mn/B; pH/EC/OC) plus extensible chemical, physical, hydrological and biological panels. Add device/lab evidence classes, calibration, sample preparation, method, depth, uncertainty, chain of custody and paired reference-lab validation. Never claim every parameter is measured directly by a single probe. See [full capability specification](../../v0.2/SOIL_SEED_LEAF_PLANT_INTELLIGENCE.md).


## V0.3 extension — Android-connected hybrid soil analyser
- Support live RS-485/Modbus RTU measurements through Android USB host/OTG, with documented register profiles and explicit evidence classes.
- Keep full spectral arrays on a separate high-throughput USB/vendor-SDK path; Modbus is not the spectrum transport.
- Treat 350–2500 nm as a multi-detector OEM instrument target; verify visible silicon, InGaAs/SWIR coverage, stitching, optical geometry, calibration and actual SDK host support.
- Separate direct field sensors, rapid assays, spectral estimates, XRF screening, laboratory chemistry and biological assays.
- Preserve raw register values, raw spectra, dark/white references, sample preparation, device identity, firmware, calibration, unit, basis, method, uncertainty and quality flags.
- N/P/K and SOC/OC outputs must state their exact measurand and reference method. NIR estimates for available P/K or metals are not equivalent to direct laboratory measurements.
- Do not represent Vis–NIR/SWIR as a direct bacterial detector. Microbial biomass/activity and pathogen/community analysis need biological methods and ground truth.
- Full implementation specification: [V0.3 device and spectrometer architecture](../../v0.3/SOIL_ANALYSER_DEVICE_AND_SPECTROMETER.md), [Android app/API](../../v0.3/SOIL_ANALYSER_ANDROID_APP_AND_API.md) and [firmware/protocol](../../v0.3/SOIL_ANALYSER_FIRMWARE_AND_PROTOCOL.md).
