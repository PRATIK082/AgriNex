# AgriNex Soil Analyser — Device & Spectrometer Architecture (V0.3)

**Status:** engineering concept and research specification; not a validated product design  
**Scope:** handheld / portable soil analyser, modular sensor probe, spectroscopy head, Android field workflow  
**Design principle:** collect a defensible set of measurements using the appropriate method; never imply that one probe or one spectrum measures every soil property.

## 1. Product definition and decision

AgriNex Soil Analyser is a modular field instrument connected to an Android phone. It will collect direct sensor readings, calibrated spectral measurements, screening-test results and laboratory results against one sample identity. The same result contract is used by the AgriNex mobile app, backend, reports and nutrition engine.

For this document, **NPKC** means nitrogen, phosphorus, potassium and soil organic carbon (SOC/OC). If the product team uses C for a different carbon fraction, define that measurand explicitly before calibration.

The instrument is not a single universal soil-testing pen. It is a platform with interchangeable sensing and evidence modules:

1. Electronic probe: pH, EC, temperature, moisture and selected ion measurements.
2. Spectroscopy head: reflected spectrum, with 350–2500 nm as the long-term research target.
3. Optional chemistry cartridge: validated extraction and reagent/colorimetric assays for analytes that do not have a reliable direct field electrode.
4. Optional physical test tools: compaction, infiltration, bulk-density and water-retention measurement workflows.
5. Laboratory integration: elemental chemistry, trace metals, microbial biomass, enzyme activity and pathogen/community tests.
6. Optional future XRF instrument: separate, professionally engineered metal-screening subsystem. It is not a Vis–NIR accessory and is not part of the first DIY prototype.

## 2. Android connectivity and system configurations

### 2.1 Existing sensor to phone (fastest proof of concept)

A Modbus RTU soil probe with a documented RS-485 register map connects to a USB-to-RS-485 adapter, then to the Android phone's USB-C port using a compatible USB-C OTG/host adapter. The phone runs as USB host. The app requests USB permission, opens the serial interface, configures baud/parity/data bits/stop bits and polls the slave registers.

Required before purchase:
- Android model must support USB host/OTG; a USB-C connector alone does not prove host support.
- Adapter chipset and driver must be supported by the Android app.
- Probe must specify Modbus RTU, slave ID, register addresses, data types, byte/word order, scale factor, units, update rate, baud rate and parity.
- Confirm whether A/B terminals are labelled A/B or D+/D-; vendors sometimes use opposite conventions. Verify with the probe datasheet rather than assuming.
- Check phone current limits. Use a powered OTG hub or separate instrument battery when multiple devices or high-current loads are attached.

This is the recommended first communication prototype. A register scanner cannot repair an undocumented register map or an inaccurate probe.

### 2.2 AgriNex electronics to phone

The production candidate should expose a USB-C device interface using USB CDC-ACM for low-rate status and sensor streams, or a vendor-defined bulk endpoint for higher-throughput transfers. The app can then discover the AgriNex instrument directly without a separate USB-to-RS-485 dongle.

The instrument may also expose a galvanically isolated RS-485 expansion port. In that topology the instrument is a Modbus master for supported probe peripherals, while a service mode can expose a documented Modbus slave map to third-party commissioning tools. Do not run two masters on one half-duplex bus.

### 2.3 Spectrometer connection

Do not send the complete spectral vector through ordinary Modbus registers. Use one of these integration arrangements:

- **Prototype A — Android-hosted USB hub:** Android connects through a powered OTG hub to the USB-RS-485 adapter and a USB spectrometer. This is acceptable only after verifying that the spectrometer vendor supplies a USB protocol/SDK compatible with Android or a documented standard USB class. A Windows-only driver is not proof of Android compatibility.
- **Prototype B — separate spectrometer controller:** a controller board supplied by the spectrometer vendor sends wavelength/intensity vectors to the AgriNex MCU over a documented UART, SPI or USB interface. The MCU packages the data for the phone.
- **Integrated product — compute companion:** a small embedded Linux compute module hosts the spectrometer USB device, performs acquisition and calibration, and presents a stable AgriNex USB protocol to Android. A separate MCU handles deterministic sensor sampling, power supervision and fault reporting.

The preferred POC is A if Android SDK compatibility is demonstrated; otherwise use B. The integrated product should select the topology only after supplier interface and power documents are reviewed.

## 3. What 350–2500 nm means in hardware

The 350–2500 nm interval spans visible, near-infrared and short-wave infrared. A practical instrument commonly combines detectors:
- VNIR: silicon detector, approximately 350–1000 nm.
- SWIR 1: InGaAs, approximately 1000–1800 nm.
- SWIR 2: extended InGaAs, approximately 1800–2500 nm.

The three sections need wavelength registration, radiometric/response correction and a verified overlap/stitching method. A SWIR detector alone does not cover 350 nm.

### 3.1 Reference instrument and OEM candidates

- ASD FieldSpec 4 Hi-Res is a reference architecture for full-range research: 350–2500 nm, 2,151 channels, a silicon VNIR detector and two cooled InGaAs SWIR detectors. This is useful as a performance benchmark and as a source of spectral-reference data; its weight, cooling, fibre optics and system cost make it a poor assumption for a low-cost first handheld build.
- Hamamatsu C11118GA is an OEM mini-spectrometer candidate for approximately 900–2550 nm, with a cooled InGaAs array, USB 2.0 and 16-bit conversion. It does not cover visible 350–899 nm, and Android driver/API support must be confirmed with the manufacturer before mechanical/electrical design is frozen.
- Hamamatsu 950–1700 nm family modules are a possible lower-complexity first NIR prototype, but they do not meet the full 350–2500 nm requirement.

**Selection gate:** obtain the current datasheet, wavelength calibration files, SDK/API, interface protocol, power/current profile, warm-up/cooling requirements, operating temperature limits, dark-noise data, wavelength repeatability, optical fibre/probe options, and written Android/Linux integration position from the supplier. Do not choose on wavelength range alone.

### 3.2 Optical measurement head

The spectrometer module is only one part of a soil reflectance instrument. The optical head needs:
- Enclosed and repeatable sample geometry with a fixed measurement distance and field of view.
- Stable broadband illumination suitable for the target spectral range. Confirm lamp output and thermal management with the spectrometer supplier; a generic white LED is not adequate for 2500 nm coverage.
- Black/dark reference capture and a traceable diffuse white reference standard appropriate to the wavelength range.
- A sample cup/window material with known transmission/reflectance in the selected band.
- Light sealing to reject sunlight and changing ambient illumination.
- Controlled angle and collection geometry; document it and reproduce it for calibration and use.
- Temperature monitoring near the detector and optical head.
- Replaceable sample cup, dust protection, cleanable surfaces and a way to prevent cross-sample contamination.
- Interlocks and thermal cut-off for high-power illumination.

A common reflectance calculation is R(λ) = (S(λ) − D(λ)) / (W(λ) − D(λ)), where S is sample signal, D is dark signal and W is white-reference signal. Guard against a zero or near-zero denominator, detector saturation, bad pixels and invalid reference age. Store raw detector counts as well as processed reflectance. Absorbance-like values may be derived for analysis but must not replace the original signal.

### 3.3 Sample preparation and scan repeatability

Maintain two separately validated modes:

**Prepared sample mode:** document drying protocol, grinding, sieving (commonly a 2 mm fraction for reference soil spectroscopy), homogenisation, sample mass, cup fill depth, packing, scan geometry and replicate count. This mode is usually more repeatable and is the recommended starting dataset.

**Field-moist / intact mode:** record water content, temperature, surface roughness, crop residue, ambient conditions, contact pressure and sample geometry. Train and validate separate models. Do not apply a prepared/dry-sample calibration to wet field soil without demonstrated transfer performance.

For each sample: collect dark and white references under the defined schedule, run multiple scans, inspect saturation and signal-to-noise, average valid replicates, retain each raw replicate, and record any rejected scan with a reason. Reference frequency must follow instrument stability testing and supplier guidance; do not hard-code an arbitrary lifetime.

## 4. Parameter capability matrix — what can actually be measured

The catalogue may contain 50+ parameters, but the app must distinguish measurement method and evidence class. A parameter's presence in the catalogue does not mean every device measures it.

Evidence classes:
- **Direct field sensor:** measured by a sensor using a documented physical/electrochemical principle.
- **Rapid assay:** measured after sample extraction/reagent reaction with a validated method.
- **Spectral model estimate:** predicted from a spectrum and a named, versioned calibration model.
- **Portable screening:** field screening method with stated limitations and confirmation rules.
- **Laboratory result:** reference result from a stated method/laboratory.
- **Derived:** calculated from other measurements and assumptions.
- **Expert observation:** recorded by an agronomist or soil scientist.

### 4.1 Core agriculture panel

The India Soil Health Card core set contains 12 parameters: available N, P, K, S; Zn, Fe, Cu, Mn, B; pH, EC and organic carbon. This is a useful minimum report template, not a claim that a single handheld probe can directly measure all 12.

| Parameter | Preferred evidence path | Role of 350–2500 nm spectrum |
|---|---|---|
| pH | Calibrated electrode using specified soil:solution method; lab reference | May provide a locally calibrated estimate; indirect and model-dependent |
| EC | EC cell with temperature compensation and specified extract/soil method | Can support proxy estimation only; direct EC sensor preferred |
| Organic carbon / SOC | Approved wet chemistry or combustion reference; calibrated spectral model | Strong candidate for calibrated prediction, especially with representative samples |
| Available N | Lab method or extraction plus validated assay | Spectral prediction is indirect; total N is not equivalent to available N |
| Available P | Crop/region/method-specific extraction and colorimetric/lab method | Often unstable across regions; do not use a universal model as a direct reading |
| Available K | Extraction + validated method; selective electrode only if validated for the matrix | Spectral prediction is indirect and calibration-specific |
| Sulphur | Suitable extraction and turbidimetric/ICP/lab method | May be estimated in a calibration domain; confirmation needed |
| Zn, Fe, Cu, Mn, B | Extraction + ICP/AAS/colorimetric lab method | Some correlations may exist but do not treat spectral output as elemental assay |

### 4.2 Expanded chemical and salinity panel

Candidate parameters: total carbon, total nitrogen, C:N ratio, organic matter, nitrate-N, ammonium-N, exchangeable K, exchangeable Ca, exchangeable Mg, exchangeable Na, CEC, base saturation, ESP, SAR, carbonate, calcium carbonate equivalent, bicarbonate/alkalinity, chloride, sulphate, boron, molybdenum, cobalt, selenium, silicon, nickel, aluminium, extractable phosphorus, total P, total K and total sulphur.

Measurement route depends on the measurand and the intended agronomic interpretation. A total concentration, a water-soluble concentration, an exchangeable concentration and an agronomically available fraction are not interchangeable. Every result must store extraction method, soil:solution ratio, basis, unit and reporting basis.

### 4.3 Physical and hydrological panel

Candidate parameters: sand, silt, clay, texture class, bulk density, particle density, total porosity, aggregate stability, penetration resistance/compaction, soil moisture, soil temperature, infiltration rate, saturated hydraulic conductivity, field capacity, permanent wilting point, plant-available water, water-retention curve, drainage class, rooting depth, surface crusting and erosion indicators.

Use a blend of spectral calibration (especially texture/clay-related properties), physical field tools (penetrometer, infiltration ring, moisture probes), core sampling, and laboratory water-retention measurements. A handheld moisture probe at one point is not a water-retention curve.

### 4.4 Trace metals and contaminants

Candidate elements for a defined metal panel include As, Cd, Pb, Cr, Ni, Hg, Cu, Zn, Co, Mn, Fe, Se, Mo, Ba, Sb, Sn, V, Ti, Sr, Ag and other elements supported by the chosen method. Define the target list, detection limits, digestion method and regulatory/land-use context first.

350–2500 nm soil reflectance does **not** provide a dependable direct assay for all metals. Some machine-learning models predict metals indirectly from correlations with clay, iron oxides or organic matter; those relationships can change between soil types and contamination sources.

A future handheld energy-dispersive XRF module may screen selected elements, with proper calibration, reference materials, trained operators, radiation-safety engineering and applicable legal review. XRF is a different physical technique from NIR. Its values must be labelled screening/semi-quantitative where applicable and confirmed by a competent laboratory (e.g. ICP-OES, ICP-MS or AAS) when required. Do not design or operate an improvised X-ray source.

### 4.5 Biological and microbial panel

Candidate parameters: basal soil respiration, substrate-induced respiration, microbial biomass carbon, microbial biomass nitrogen, dehydrogenase activity, phosphatase activity, urease activity, beta-glucosidase activity, fluorescein diacetate hydrolysis, microbial community profile, bacterial/fungal abundance, selected functional genes, mycorrhizal indicators and selected pathogen presence.

These require biological assay protocols, controlled incubation, extraction, culture, qPCR/16S sequencing, PLFA or specialist laboratory methods as appropriate. A Vis–NIR scan does not directly count bacteria or identify every bacterial species. Spectral predictions of microbial biomass/activity are research estimates and need paired biological ground truth. Chloroform fumigation/extraction and other laboratory methods require trained staff and chemical safety controls.

## 5. Multi-method sensor architecture

| Subsystem | Candidate inputs | Measurement principle / implementation note |
|---|---|---|
| Base probe | pH, EC, temperature, moisture | Commercial calibrated modules first; bring into a shared probe body only after reference comparison |
| Ion-selective channel | nitrate, ammonium, potassium | High-impedance analogue front end, reference electrode, temperature compensation, matrix-specific calibration, drift checks |
| Reagent cartridge | nitrate, ammonium, orthophosphate, sulphate and selected micronutrient assays | Controlled extraction, fixed reagent volume/time, LED/photodiode or photometric module, blank and standard controls |
| Spectrometer | 350–2500 nm spectrum | OEM VIS + InGaAs/SWIR detector combination, optical enclosure, standards and model calibration |
| Physical accessories | compaction, infiltration, core density | Dedicated mechanical method and operator protocol |
| Biological kit | respiration or enzyme assays | Incubation/chamber/photometric workflow; lab confirmation where needed |
| Metal screening | selected elements | Future vendor-grade XRF instrument, separate compliance and safety case |
| Reference lab | all unsupported / confirmation tests | LIMS/API import, chain of custody, QC and method provenance |

Do not design a low-cost generic NPK stick as a reference instrument. For each supplier probe, obtain its actual principle, calibration method, selectivity, temperature/salinity cross-sensitivity, accuracy, repeatability, drift, soil preparation requirements, recommended service interval, and independent comparisons with laboratory results.

## 6. Electronics and mechanical design concept

### 6.1 Functional blocks

- Main controller MCU: candidate ESP32-S3 for fast proof-of-concept, or STM32 family for a product MCU where deterministic acquisition, analogue interfaces and long-term lifecycle matter. Final selection follows interface, ADC, USB, safety and power analysis.
- Precision analogue front end: high-input-impedance pH/ISE buffer; protected inputs; low-noise reference; appropriate ADC; analogue isolation between noisy lamp/USB domains and sensing front ends.
- RS-485: industrial transceiver with configurable termination/bias, ESD/surge protection and preferably galvanic isolation for field cable interfaces.
- Environmental sensors: temperature and humidity inside enclosure, detector temperature, battery temperature and board voltage/current.
- Spectrometer interface: use the OEM-supported USB/UART/SPI/control interface. Do not connect an unknown USB spectrometer directly to an MCU USB device port and assume it can act as host.
- Power: separate instrument battery and regulated rails for MCU, analogue front end, illumination and cooled spectrometer. Monitor each rail and report brownout. Avoid relying on the phone's USB port to power a lamp or cooled detector.
- Storage: local non-volatile event queue for interrupted field sessions, calibration versions and diagnostic logs.
- Enclosure: dust/water ingress target established by use case, sealed connectors, cable strain relief, replaceable sample-contact parts and serviceable sensor modules.

### 6.2 RS-485 electrical requirements

Provide two-wire half-duplex RS-485 with A/B, signal reference as defined by the transceiver design, optional shield/chassis connection, switchable 120 ohm termination at bus ends, biasing at one designated point, ESD/transient protection, common-mode voltage review and cable-length/topology limits. Never install termination at every node. For field-facing connectors, choose an environmental rating and pinout through a mechanical/electrical interface-control document.

### 6.3 Power and battery

Budget spectrometer, illumination, optional thermoelectric cooling, MCU, analogue electronics and display/indicator loads independently. A cooled extended-InGaAs module can have different power and warm-up needs from a low-power pH probe. Include battery protection, fuse/current limit, reverse-polarity protection, thermal monitoring, safe charging and low-battery scan prevention. USB-C PD is a possible charging input after the power budget is known; it is not a substitute for a power design.

## 7. Calibration, traceability and quality

Every measurement is a record with: sample ID, device ID, hardware revision, firmware version, sensor serial/lot, calibration ID and date, operator, method ID, units, soil depth, preparation, temperature, location/time, replicate count, raw signal reference, processed value, uncertainty, QC status and evidence class.

Calibration strategy:
1. Establish a reference method for each named measurand.
2. Collect representative samples across the target Indian soil orders/textures, parent materials, pH, salinity, moisture, organic carbon, management histories and seasons.
3. Use paired blinded device/spectrum and laboratory measurements.
4. Separate training, tuning and external test sets by field/site/region/time to prevent leakage from near-duplicate samples.
5. Report bias, RMSE/MAE, R², repeatability, reproducibility, residuals, error by soil subgroup, detection/quantification limits where meaningful, out-of-domain rate and confidence interval.
6. Publish the supported crop/soil/region/method domain with every model.
7. Reject/abstain when a sample is outside the calibration domain, the reference is stale, signal quality is poor or model uncertainty exceeds its accepted threshold.
8. Recalibrate after hardware/optical/lamp/detector changes and monitor drift over time.

Do not convert a correlation into a universal fertilizer recommendation. The agronomy layer still needs crop, cultivar, growth stage, water, weather, previous applications, local recommendations, nutrient fraction and yield target.

## 8. Build phases and acceptance gates

### Phase 0 — Interface and commercial feasibility
- Pick one existing RS-485 probe with a complete datasheet and register map.
- Test USB-C OTG on at least two Android devices.
- Check Modbus live reads, disconnect/reconnect, sensor polling and export.
- Shortlist spectrometer suppliers and obtain Android/Linux SDK and power evidence.
- No custom PCB commitment until all supplier interfaces are known.

### Phase 1 — Android + RS-485 demonstrator
- Read and decode a sensor register map.
- Show raw register, scaled reading, unit, timestamp, quality and connection status.
- Save offline CSV/JSON and sample metadata.
- Verify against an independent soil test method.

### Phase 2 — Spectral acquisition demonstrator
- Acquire dark, white and sample spectra from the selected OEM.
- Display 350–2500 nm only if all wavelength regions are genuinely acquired; otherwise label the exact acquired interval.
- Store raw detector counts, processed reflectance, calibration and spectral graph.
- Validate repeatability on prepared samples before predictive models.

### Phase 3 — Hybrid sensor controller and sample workflow
- Integrate pH/EC/moisture/temp and one validated chemical assay.
- Provide stable USB/RS-485 protocol and firmware diagnostics.
- Run paired reference-lab validation.

### Phase 4 — Region/crop calibration
- Build the dataset and models for one named region and soil domain.
- Validate externally and document supported outputs and exclusions.
- Add second and subsequent panels only after passing the same gate.

### Release acceptance
- No unsupported or fabricated value in the UI.
- Invalid, stale, out-of-range and out-of-domain values are visible and not silently converted to zero.
- Calibration, units and sample preparation are always present.
- USB/RS-485 error handling, CRC, timeout, detach and recovery tests pass.
- Spectral scan repeatability, dark/white correction and stitching are tested.
- Lab pairing and model validation reports are linked.
- No autonomous input application is triggered by a sensor or AI prediction.

## 9. Research references

- Government of India Soil Health Card FAQ: https://soilhealth.dac.gov.in/files/FAQ_Final_English.pdf
- Android USB host documentation: https://developer.android.com/develop/connectivity/usb/host
- USB serial for Android: https://github.com/mik3y/usb-serial-for-android
- Modbus specifications: https://www.modbus.org/modbus-specifications
- Hamamatsu C11118GA, 900–2550 nm: https://www.hamamatsu.com/eu/en/product/optical-sensors/spectrometers/mini-spectrometer/C11118GA.html
- ASD FieldSpec 4 Hi-Res: https://www.malvernpanalytical.com/en/products/product-range/asd-range/fieldspec-range/fieldspec4-hi-res-high-resolution-spectroradiometer
- ICAR-NIAM FieldSpec instrument details: https://niam.res.in/hyperspectral-spectroradiometer
- In-field soil spectroscopy review (2024): https://doi.org/10.1111/ejss.13481
- Spectral property prediction limitations: https://doi.org/10.1111/ejss.13192
- EPA SW-846 Method 6200 (portable XRF): https://www.epa.gov/hw-sw846/sw-846-test-method-6200-field-portable-x-ray-fluorescence-spectrometry-determination
- UIUC soil microbial biomass C/N SOP: https://margenot.cropsciences.illinois.edu/wp-content/uploads/2023/06/MBC-MBN-Protocol-UIUC-Soils-Lab-May2023_revised.pdf

Reference links inform design research; they do not validate the proposed AgriNex device or establish regulatory conformity.
