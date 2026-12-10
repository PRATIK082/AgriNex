# AgriNex Soil Parameter Catalogue (V0.3)

**Status:** draft for review; catalogue contract for spec 001 (AS7265x Wi-Fi soil analyser)
**Date:** 2026-12-10
**Scope:** the parameter set that the Android app, analysis engine and PDF report must
render for every soil sample. It covers the India Soil Health Card (SHC) core 12, an
expanded macro/secondary panel, micronutrients, physical and hydrological properties,
contaminants and biological indicators.
**Machine-readable source of truth:** [`catalog.csv`](catalog.csv). This document explains
the policy and summarises the catalogue; if the two disagree, fix the CSV and regenerate
the tables.

> **Honesty rule.** The AS7265x is an 18-band, 410-940 nm multispectral sensor, not a
> laboratory. It may support *estimates* of soil organic carbon, clay, pH, texture,
> moisture and a few correlated properties after local calibration. It does **not**
> measure available N/P/K/S, exchangeable cations, carbonate, trace metals or microbial
> biomass. Those rows are `lab` or `not_measured` by design. A parameter appearing in
> this catalogue does not mean the device can measure it.

## 1. Why a catalogue

A soil report is only defensible if every row has a defined measurand, unit, basis,
method, evidence class and limitation. The catalogue prevents three common failures:

1. **Name drift** - the same ID meaning Olsen-P in one screen and total P in another.
2. **Basis drift** - pH in water versus CaCl2, EC at 1:2.5 versus 1:5, K in mg/kg
   versus cmol(+)/kg.
3. **Evidence inflation** - a spectral estimate rendered with the same authority as a
   laboratory result.

The app and report must use `parameter_id` as the stable key. Display names may be
localised; IDs may not change without a migration note.

## 2. Evidence classes used in this catalogue

The column `evidence_class_from_18band` answers one question: *what is the best honest
evidence state the 18-band device can produce for this parameter?*

| Value | Meaning in this catalogue | Display rule |
|---|---|---|
| `measured` | A physical quantity the device actually senses: white-referenced reflectance, per-chip temperature. No soil chemistry is `measured` by this sensor. | Show value, unit, scan ID, QC and calibration revision. |
| `estimated` | A model output derived from reflectance. Requires a model manifest, model ID/version, uncertainty and applicability-domain status. | Show the estimate, 90% prediction interval, model ID and the words "spectral estimate". |
| `lab` | The v1 report reserves a laboratory row for this parameter; the device cannot produce it. | Show the lab value, method, lab identity, date, LOD/LOQ and certificate; otherwise `not_measured` with the required method. |
| `not_measured` | The device cannot measure it and the current panel does not assume a lab result. | Show `not measured` and the required method or instrument. Never show `0` or a blank that looks like zero. |

`lab` and `not_measured` are both honest abstentions. The difference is workflow:
`lab` means "this row is expected from the reference laboratory"; `not_measured` means
"the device cannot produce it, and no lab row is assumed". Either can become `lab` when
a valid result is attached.

**Derived values.** The report data model also supports `derived` (e.g. PAW from field
capacity and PWP, ESP from Na and CEC, OM from SOC). This CSV uses the four requested
values only; derived rows are marked `estimated` or `not_measured` and the derivation is
named in `device_role`. A derived value must never be presented as an independent
measurement.

## 3. Column definitions

| Column | Definition |
|---|---|
| `parameter_id` | Stable snake_case key used by the app, report and model manifests. |
| `display_name` | Human-readable name; may be localised. |
| `category` | One of `chemical_macro`, `chemical_micro`, `chemical_other`, `physical`, `hydrological`, `biological`, `contaminant`, `instrument`. Matches the `ParameterRecord.category` schema values used by spec 001. |
| `unit` | SI or conventional unit. `ug` means microgram; `C` means degrees Celsius. |
| `basis` | What the number is expressed on: dry soil, extract, charge, oven-dry mass, root length, etc. Units without a basis are ambiguous. |
| `reference_method` | The laboratory or field reference method family. Method codes are expanded in [`METHODS.md`](METHODS.md). |
| `extraction_prep` | Extraction, digestion, incubation or sample-preparation requirement. This is the requested "extraction/prep" column; the CSV header uses an underscore for machine readability. |
| `evidence_class_from_18band` | `measured`, `estimated`, `lab` or `not_measured`, as defined above. |
| `device_role` | What the 18-band device can honestly do, or which instrument/lab is required. |
| `limitations` | Scientific and operational caveats that must travel with the value. |
| `source` | Short citation key. Full bibliographic details and confidence flags are in `METHODS.md`. |

## 4. Summary

| Category | Parameters | measured | estimated | lab | not_measured |
|---|---:|---:|---:|---:|---:|
| Macro and secondary chemistry | 18 | 0 | 1 | 10 | 7 |
| Micronutrients | 11 | 0 | 0 | 11 | 0 |
| Carbon, pH and salinity | 10 | 0 | 5 | 0 | 5 |
| Physical properties | 11 | 0 | 4 | 0 | 7 |
| Hydrological properties | 6 | 0 | 1 | 0 | 5 |
| Contaminants (total elements) | 20 | 0 | 0 | 0 | 20 |
| Biological indicators | 15 | 0 | 0 | 0 | 15 |
| Instrument and scan-level records | 3 | 2 | 1 | 0 | 0 |
| **Total** | **94** | **2** | **12** | **21** | **59** |

The high `not_measured` count is intentional. It is the difference between a soil
catalogue and a marketing claim. The device's honest contribution is a small set of
spectral estimates plus a provenance-rich scan that can be paired with laboratory data.

## 5. India Soil Health Card core 12

The SHC core set is available N, P, K and S; Zn, Fe, Cu, Mn and B; pH, EC and organic
carbon. It is a reporting template, not a claim that one instrument measures all 12.
In this catalogue, 9 of the 12 are lab-routed, pH is an estimate candidate, EC is
`not_measured` (use an EC probe or lab extract), and organic carbon is the primary
spectral estimate candidate.

| parameter_id | Parameter | Unit / basis | 18-band class | Device role or required method |
|---|---|---|---|---|
| `soil_available_n` | Available nitrogen (alkaline permanganate) | mg/kg; dry soil, N | `lab` | No 18-band estimate. Report as lab-required and attach the accredited result with method and LOD. |
| `soil_available_p` | Available phosphorus (Olsen) | mg/kg; dry soil, P (Olsen extract) | `lab` | No 18-band estimate. Report as lab-required; Olsen and Bray-1 results are not interchangeable. |
| `soil_available_k` | Available potassium (ammonium acetate) | mg/kg; dry soil, K | `lab` | No 18-band estimate. Use the laboratory result or a validated K-selective electrode. |
| `soil_available_s` | Available sulphur (0.15% CaCl2) | mg/kg; dry soil, S | `lab` | No 18-band estimate. Report as lab-required; confirm the state SHC protocol. |
| `soil_dtpa_zn` | DTPA-extractable zinc | mg/kg; dry soil, Zn | `lab` | No 18-band estimate. Metals are not quantified by 410-940 nm reflectance. |
| `soil_dtpa_fe` | DTPA-extractable iron | mg/kg; dry soil, Fe | `lab` | No 18-band estimate. Iron oxides affect visible reflectance but do not give an extractable-Fe assay. |
| `soil_dtpa_cu` | DTPA-extractable copper | mg/kg; dry soil, Cu | `lab` | No 18-band estimate. Use laboratory ICP/AAS. |
| `soil_dtpa_mn` | DTPA-extractable manganese | mg/kg; dry soil, Mn | `lab` | No 18-band estimate. Use laboratory ICP/AAS. |
| `soil_hotwater_b` | Hot-water-extractable boron | mg/kg; dry soil, B | `lab` | No 18-band estimate. Boron is not spectrally resolved at 410-940 nm. |
| `soil_ph` | Soil pH | pH units; 1:2.5 soil:water (declare if 1:5 or CaCl2) | `estimated` | 18-band candidate only: pH correlates with organic matter, Fe oxides and clay. Direct electrode is preferred; default not_measured until a local model passes G3/G4. |
| `soil_ec` | Electrical conductivity (EC) | dS/m; 1:2.5 or 1:5 extract at 25 C (declare ratio) | `not_measured` | No 18-band estimate. Use a calibrated EC probe or laboratory extract; record the soil:water ratio and temperature. |
| `soil_organic_carbon` | Soil organic carbon (SOC) | g/kg; dry soil, C | `estimated` | Primary 18-band candidate. Use OSSL-style 18-band simulation, PLSR or similar, and report model ID, 90% prediction interval and applicability domain. Default not_measured until G3/G4. |

## 6. Full parameter index

The CSV is authoritative for method, preparation, role and limitation text. This index
is for navigation and review.

### Macro and secondary chemistry (18)

| parameter_id | Parameter | Unit / basis | 18-band class |
|---|---|---|---|
| `soil_available_n` | Available nitrogen (alkaline permanganate) | mg/kg; dry soil, N | `lab` |
| `soil_available_p` | Available phosphorus (Olsen) | mg/kg; dry soil, P (Olsen extract) | `lab` |
| `soil_available_k` | Available potassium (ammonium acetate) | mg/kg; dry soil, K | `lab` |
| `soil_available_s` | Available sulphur (0.15% CaCl2) | mg/kg; dry soil, S | `lab` |
| `soil_total_n` | Total nitrogen | g/kg; dry soil, N | `estimated` |
| `soil_nitrate_n` | Nitrate-nitrogen (NO3-N) | mg/kg; dry soil, NO3-N | `lab` |
| `soil_ammonium_n` | Ammonium-nitrogen (NH4-N) | mg/kg; dry soil, NH4-N | `lab` |
| `soil_exchangeable_k` | Exchangeable potassium | cmol(+)/kg; dry soil, charge | `lab` |
| `soil_exchangeable_ca` | Exchangeable calcium | cmol(+)/kg; dry soil, charge | `lab` |
| `soil_exchangeable_mg` | Exchangeable magnesium | cmol(+)/kg; dry soil, charge | `lab` |
| `soil_exchangeable_na` | Exchangeable sodium | cmol(+)/kg; dry soil, charge | `lab` |
| `soil_cec` | Cation exchange capacity (CEC) | cmol(+)/kg; dry soil, charge at pH 7 or effective CEC | `not_measured` |
| `soil_base_saturation` | Base saturation | %; sum of exchangeable bases / CEC x 100 | `not_measured` |
| `soil_esp` | Exchangeable sodium percentage (ESP) | %; exchangeable Na / CEC x 100 | `not_measured` |
| `soil_sar` | Sodium adsorption ratio (SAR) | (mmol/L)^0.5; saturation extract, Na / sqrt((Ca + Mg)/2) | `not_measured` |
| `soil_total_p` | Total phosphorus | mg/kg; dry soil, P | `not_measured` |
| `soil_total_k` | Total potassium | mg/kg; dry soil, K | `not_measured` |
| `soil_total_s` | Total sulphur | mg/kg; dry soil, S | `not_measured` |

### Micronutrients (11)

| parameter_id | Parameter | Unit / basis | 18-band class |
|---|---|---|---|
| `soil_dtpa_zn` | DTPA-extractable zinc | mg/kg; dry soil, Zn | `lab` |
| `soil_dtpa_fe` | DTPA-extractable iron | mg/kg; dry soil, Fe | `lab` |
| `soil_dtpa_cu` | DTPA-extractable copper | mg/kg; dry soil, Cu | `lab` |
| `soil_dtpa_mn` | DTPA-extractable manganese | mg/kg; dry soil, Mn | `lab` |
| `soil_hotwater_b` | Hot-water-extractable boron | mg/kg; dry soil, B | `lab` |
| `soil_mo` | Molybdenum (total) | mg/kg; dry soil, Mo | `lab` |
| `soil_co` | Cobalt (total) | mg/kg; dry soil, Co | `lab` |
| `soil_se` | Selenium (total) | mg/kg; dry soil, Se | `lab` |
| `soil_si` | Extractable silicon | mg/kg; dry soil, Si | `lab` |
| `soil_ni` | Nickel (total) | mg/kg; dry soil, Ni | `lab` |
| `soil_al` | Exchangeable aluminium | cmol(+)/kg; dry soil, charge | `lab` |

### Carbon, pH and salinity (10)

| parameter_id | Parameter | Unit / basis | 18-band class |
|---|---|---|---|
| `soil_ph` | Soil pH | pH units; 1:2.5 soil:water (declare if 1:5 or CaCl2) | `estimated` |
| `soil_ec` | Electrical conductivity (EC) | dS/m; 1:2.5 or 1:5 extract at 25 C (declare ratio) | `not_measured` |
| `soil_organic_carbon` | Soil organic carbon (SOC) | g/kg; dry soil, C | `estimated` |
| `soil_organic_matter` | Organic matter (OM) | %; dry soil, OM = SOC x 1.724 | `estimated` |
| `soil_total_c` | Total carbon | g/kg; dry soil, C | `estimated` |
| `soil_cn_ratio` | Carbon:nitrogen ratio (C:N) | ratio; mass ratio, total C / total N | `estimated` |
| `soil_carbonate_cce` | Carbonate / calcium carbonate equivalent (CCE) | %; dry soil, CaCO3 equivalent | `not_measured` |
| `soil_bicarbonate` | Bicarbonate (HCO3-) | mmol/L; saturation extract | `not_measured` |
| `soil_chloride` | Chloride (Cl-) | mg/kg; dry soil, Cl | `not_measured` |
| `soil_sulphate` | Sulphate-sulphur (SO4-S) | mg/kg; dry soil, SO4-S | `not_measured` |

### Physical properties (11)

| parameter_id | Parameter | Unit / basis | 18-band class |
|---|---|---|---|
| `soil_sand` | Sand | %; w/w of the <2 mm fraction | `estimated` |
| `soil_silt` | Silt | %; w/w of the <2 mm fraction | `estimated` |
| `soil_clay` | Clay | %; w/w of the <2 mm fraction | `estimated` |
| `soil_texture_class` | Soil texture class | class; USDA texture triangle from sand, silt and clay | `estimated` |
| `soil_bulk_density` | Bulk density | g/cm3; oven-dry mass / field volume | `not_measured` |
| `soil_particle_density` | Particle density | g/cm3; oven-dry mass / particle volume | `not_measured` |
| `soil_porosity` | Total porosity | % v/v; 1 - bulk density / particle density | `not_measured` |
| `soil_aggregate_stability` | Aggregate stability (water-stable aggregates) | %; w/w of 0.25-2 mm water-stable aggregates | `not_measured` |
| `soil_penetration_resistance` | Penetration resistance | MPa; cone index at field moisture | `not_measured` |
| `soil_temperature` | Soil temperature | C; at 10 cm depth (declare depth) | `not_measured` |
| `soil_rooting_depth` | Rooting depth | cm; depth of effective root penetration | `not_measured` |

### Hydrological properties (6)

| parameter_id | Parameter | Unit / basis | 18-band class |
|---|---|---|---|
| `soil_moisture` | Soil moisture (gravimetric) | %; w/w, oven-dry at 105 C | `estimated` |
| `soil_infiltration` | Infiltration rate | mm/h; steady-state field infiltration | `not_measured` |
| `soil_ksat` | Saturated hydraulic conductivity (Ksat) | mm/h; saturated flow | `not_measured` |
| `soil_field_capacity` | Field capacity (-33 kPa) | %; w/w at -33 kPa | `not_measured` |
| `soil_pwp` | Permanent wilting point (-1500 kPa) | %; w/w at -1500 kPa | `not_measured` |
| `soil_paw` | Plant-available water (PAW) | mm; field capacity minus permanent wilting point, scaled by bulk density and rooting depth | `not_measured` |

### Contaminants (total elements) (20)

| parameter_id | Parameter | Unit / basis | 18-band class |
|---|---|---|---|
| `soil_as` | Arsenic (total) | mg/kg; dry soil, As | `not_measured` |
| `soil_cd` | Cadmium (total) | mg/kg; dry soil, Cd | `not_measured` |
| `soil_pb` | Lead (total) | mg/kg; dry soil, Pb | `not_measured` |
| `soil_cr` | Chromium (total) | mg/kg; dry soil, Cr | `not_measured` |
| `soil_ni_total` | Nickel (total, environmental) | mg/kg; dry soil, Ni | `not_measured` |
| `soil_hg` | Mercury (total) | mg/kg; dry soil, Hg | `not_measured` |
| `soil_cu_total` | Copper (total) | mg/kg; dry soil, Cu | `not_measured` |
| `soil_zn_total` | Zinc (total) | mg/kg; dry soil, Zn | `not_measured` |
| `soil_co_total` | Cobalt (total, environmental) | mg/kg; dry soil, Co | `not_measured` |
| `soil_mn_total` | Manganese (total) | mg/kg; dry soil, Mn | `not_measured` |
| `soil_fe_total` | Iron (total) | mg/kg; dry soil, Fe | `not_measured` |
| `soil_se_total` | Selenium (total, environmental) | mg/kg; dry soil, Se | `not_measured` |
| `soil_mo_total` | Molybdenum (total, environmental) | mg/kg; dry soil, Mo | `not_measured` |
| `soil_ba` | Barium (total) | mg/kg; dry soil, Ba | `not_measured` |
| `soil_sb` | Antimony (total) | mg/kg; dry soil, Sb | `not_measured` |
| `soil_sn` | Tin (total) | mg/kg; dry soil, Sn | `not_measured` |
| `soil_v` | Vanadium (total) | mg/kg; dry soil, V | `not_measured` |
| `soil_ti` | Titanium (total) | mg/kg; dry soil, Ti | `not_measured` |
| `soil_sr` | Strontium (total) | mg/kg; dry soil, Sr | `not_measured` |
| `soil_ag` | Silver (total) | mg/kg; dry soil, Ag | `not_measured` |

### Biological indicators (15)

| parameter_id | Parameter | Unit / basis | 18-band class |
|---|---|---|---|
| `soil_respiration` | Basal soil respiration | mg CO2-C/kg/day; dry soil, CO2-C | `not_measured` |
| `soil_sir` | Substrate-induced respiration (SIR) | mg CO2-C/kg/h; dry soil, CO2-C | `not_measured` |
| `soil_mbc` | Microbial biomass carbon (MBC) | mg C/kg; dry soil, biomass C | `not_measured` |
| `soil_mbn` | Microbial biomass nitrogen (MBN) | mg N/kg; dry soil, biomass N | `not_measured` |
| `soil_dehydrogenase` | Dehydrogenase activity | ug TPF/kg/h; dry soil, triphenyl formazan | `not_measured` |
| `soil_phosphatase` | Phosphatase activity | ug pNP/kg/h; dry soil, p-nitrophenol | `not_measured` |
| `soil_urease` | Urease activity | ug NH4-N/kg/h; dry soil, ammonium released | `not_measured` |
| `soil_beta_glucosidase` | Beta-glucosidase activity | ug pNP/kg/h; dry soil, p-nitrophenol | `not_measured` |
| `soil_fda` | Fluorescein diacetate (FDA) hydrolysis | ug fluorescein/kg/h; dry soil, fluorescein | `not_measured` |
| `soil_microbial_community` | Microbial community profile | relative abundance %; DNA amplicon or PLFA profile | `not_measured` |
| `soil_bacterial_abundance` | Bacterial abundance (16S rRNA genes) | gene copies/g; dry soil, 16S rRNA gene copies | `not_measured` |
| `soil_fungal_abundance` | Fungal abundance (ITS genes) | gene copies/g; dry soil, ITS gene copies | `not_measured` |
| `soil_functional_genes` | Functional gene abundance | gene copies/g; dry soil, target gene copies | `not_measured` |
| `soil_mycorrhiza` | Mycorrhizal colonisation | % root length colonised; root intersection method | `not_measured` |
| `soil_pathogens` | Soil-borne pathogens | presence/absence or CFU/g or gene copies/g; pathogen-specific | `not_measured` |

### Instrument and scan-level records (3)

| parameter_id | Parameter | Unit / basis | 18-band class |
|---|---|---|---|
| `spectral_reflectance_18band` | Spectral reflectance (18 bands) | dimensionless (0-1); white-referenced, dark-corrected reflectance | `measured` |
| `soil_colour_visible` | Soil colour (visible) | Munsell/value-chroma approximation or CIELAB; visible reflectance | `estimated` |
| `instrument_temperature` | Instrument temperature (per chip) | C; AS7265x die temperature | `measured` |


## 7. What the 18 bands can and cannot do

### 7.1 Defensible estimate candidates (after local calibration)

- **Soil organic carbon (SOC)** and **organic matter** (derived from SOC): the strongest
  visible-NIR target, driven by organic-matter colour and related absorptions.
- **Clay**: clay minerals and iron oxides influence visible-NIR reflectance. Clay is a
  useful covariate but not a mineralogical assay.
- **pH**: a correlation target, not an electrode. Water and CaCl2 methods differ.
- **Texture class**: derived from estimated sand/silt/clay; only as good as the fractions.
- **Soil moisture**: a prepared-sample candidate; the 940 nm water feature is weak and
  broad, and the basis must be declared.
- **Total N, total C, C:N**: correlated with organic matter; report only as estimates,
  with propagated uncertainty. Total C is invalid when carbonate is present.
- **Soil colour**: a derived visible descriptor, useful for description and QC.

Even these are **estimates**. No model ships until it has a manifest, held-out metrics,
an applicability domain and paired laboratory validation (Constitution gates G3/G4).

### 7.2 Not measurable with 18 bands

- **Available N, P, K, S** and **nitrate/ammonium**: these are extraction-defined
  operationally available pools, not spectral species. Total N is not available N.
- **Exchangeable cations, CEC, base saturation, ESP, SAR**: require displacement and
  lab analysis; spectral correlations are not a substitute.
- **Carbonate/CCE, bicarbonate, chloride, sulphate**: carbonate's diagnostic feature is
  near 2340 nm, outside the 410-940 nm range; the others are extraction/water chemistry.
- **Trace metals and contaminants**: total concentrations at mg/kg or ug/kg levels are
  not resolvable by broad visible-NIR bands. Some models exploit correlations with Fe
  oxides, clay or organic matter, but those are indirect, soil-specific and unsuitable
  for compliance. Use acid digestion with ICP-OES/MS, or XRF as screening only.
- **Microbial biomass, respiration, enzymes, community composition, pathogens**: these
  are biological assays. A spectrum does not count cells, measure enzyme activity or
  identify a pathogen.

The scientific reasons are expanded in [`METHODS.md`](METHODS.md), including why broad
18-band data cannot reproduce laboratory extraction chemistry.

## 8. Reporting rules

1. **Every catalogue row appears in the report**, in exactly one evidence state. A
   missing row is a defect; a fabricated value is a release blocker.
2. `not_measured` rows must state the required method (e.g. "Olsen-P, ISO 11263") and a
   short reason. They must not show `0`, `N/A` without explanation, or a coloured
   "low/medium/high" band.
3. `estimated` rows must show value, unit, basis, model ID and version, 90% prediction
   interval, domain status (`in_domain`, `out_of_domain`, `unknown`) and scan QC.
4. `lab` rows must show the laboratory, method, result date, LOD/LOQ and certificate or
   lab reference. A lab result is never overwritten by a model estimate.
5. **Do not mix bases.** pH water and pH CaCl2; EC 1:2.5 and 1:5; Olsen-P and Bray-P;
   NH4OAc-K in mg/kg and cmol(+)/kg; total and DTPA metals. Store the basis and method
   with every number.
6. **No prescriptions from estimates.** Fertilizer, lime, gypsum and irrigation advice
   require crop, cultivar, growth stage, region, method, evidence quality and a
   qualified agronomist. The app must say "consult a qualified agronomist" when those
   inputs are missing.
7. **Contaminants are not pass/fail.** Total As/Cd/Pb/Hg/Cr etc. need a regulatory and
   land-use context, a declared digestion method and a competent laboratory. Do not
   compare against a generic threshold in the app.
8. **Uncertainty is part of the value.** A number without a basis, method and interval
   is not reportable.

## 9. Versioning and change control

- The catalogue version follows the CSV header plus a semantic version in the report
  metadata (`catalogue_version`), e.g. `0.3.0`.
- Adding a parameter is additive. Renaming an ID, changing a unit/basis, or moving a
  parameter between evidence classes requires a migration note and a report version bump.
- Model manifests must reference the exact `parameter_id` and catalogue version used in
  training.
- Lab imports must map the lab's method code to a catalogue `reference_method`; unknown
  methods are stored as text and flagged, not guessed.

## 10. Sources and confidence

Method citations, URLs and confidence flags are in [`METHODS.md`](METHODS.md). Items
marked **verify before publication** there are not yet safe to cite as authoritative.
This catalogue is an engineering and agronomy aid, not a regulatory method, a certified
laboratory report or a substitute for professional soil testing.
