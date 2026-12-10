# Reference Methods and Evidence Basis (V0.3)

**Status:** draft for review; companion to [`CATALOG.md`](CATALOG.md) and spec 001
**Date:** 2026-12-10
**Purpose:** define the reference method families behind the soil parameter catalogue,
explain why the AS7265x 18-band sensor cannot quantify several of them, and record
citation confidence honestly.

> **Rule.** A method name in a report is a claim. Every claim must identify the
> extraction or digestion, the unit and basis, the laboratory, the detection/quantification
> limits and the standard edition. If any of those are unknown, the result is flagged,
> not guessed.

## 1. How to use this document

- `CATALOG.md` names the parameter, unit, basis and device role.
- This document names the method family and its limits.
- A model manifest names the exact reference method used for training. A model trained
  on Olsen-P must not be applied to Bray-P results, and a model trained on NH4OAc-K
  must not be applied to total K.
- Method substitution is a data-quality event, not a formatting choice. It must be
  recorded, and the model must be re-validated if the substitution is material.

### 1.1 Citation confidence legend

| Flag | Meaning |
|---|---|
| **C1 confirmed** | URL, DOI or standard designation checked during preparation of this document (2026-12-10). |
| **C2 project-cited** | Already cited in the AgriNex V0.3 documents but not independently re-checked here. Verify before external publication. |
| **C3 verify** | The method or standard is correctly named, but the edition year, URL or exact bibliographic details must be checked before publication. No DOI is asserted. |

No DOI in this document is invented. Where a DOI is uncertain, the citation is given
by author, year and journal and marked **C3 verify**.

## 2. Why 18 visible-NIR bands cannot quantify available P/K, metals or microbes

This section is deliberately blunt. It is the scientific basis for the `lab` and
`not_measured` rows in the catalogue.

### 2.1 What the sensor actually measures

The AS7265x is a set of three six-channel multispectral sensors with interference
filters, not a scanning spectrometer. It reports 18 broad channels (about 20 nm FWHM)
between 410 and 940 nm, with a 16-bit ADC, programmable gain (1-64x) and integration
(2.78-711 ms). A scan is a set of radiance readings under the on-board LEDs, normalised
against a white reference:

```
R(lambda) = (S(lambda) - D(lambda)) / (W(lambda) - D(lambda))
```

The result is a low-dimensional, broad-band reflectance profile. It is useful for
colour, iron-oxide and organic-matter-related variation, and for some texture/clay
correlations. It is not a chemical assay.

### 2.2 The information gap is physical, not a modelling deficiency

Visible and near-infrared reflectance in the 410-940 nm region is dominated by:

- electronic transitions of Fe(III) oxides and hydroxides, Mn oxides and some
  transition metals;
- organic-matter chromophores and broad scattering changes;
- particle size, surface roughness, moisture and illumination geometry;
- chlorophyll and other pigments if crop residues are present.

The diagnostic absorptions for the properties in question lie elsewhere or are not
molecular:

| Property | Diagnostic spectroscopy | Why 410-940 nm fails |
|---|---|---|
| Available P | No direct chromophore; P is extracted as phosphate | Phosphate has no diagnostic visible-NIR band; the pool is defined by the extractant |
| Available K | No direct chromophore; K+ is an ion | No K-specific absorption in the range; the pool is extraction-defined |
| Nitrate/ammonium | N-H/O-H overtones near 1500 and 2000-2200 nm; mid-IR fundamentals | Outside 940 nm; indirect correlation with organic matter is not a measurement |
| Carbonate/CCE | CO3 fundamentals near 1400-1500 and 2340 nm | Outside 940 nm |
| Clay mineralogy | Al-OH/Mg-OH features near 1400 and 2200 nm | Outside 940 nm; only broad colour/scattering proxies remain |
| Total metals (Pb, Cd, As, Hg, etc.) | XRF, ICP-OES/MS; some Fe/Mn colour | No characteristic visible-NIR bands at mg/kg levels in a mixed matrix |
| Microbial biomass/activity | Incubation, fumigation, enzyme assays, qPCR | Living biomass is not a chromophore; no spectral band counts cells |

The 940 nm channel is at the edge of a weak water overtone. It is not a water-content
assay, and it cannot substitute for the 1450/1940 nm water bands used in NIR moisture
measurement.

### 2.3 Available N/P/K/S are operationally defined, not spectral species

"Available phosphorus" is not one chemical compound. It is the amount of P extracted by
a specified procedure:

- Olsen P: 0.5 M NaHCO3 at pH 8.5, for neutral and calcareous soils;
- Bray-1: 0.03 M NH4F + 0.025 M HCl, for acidic soils;
- Mehlich-3: a different multi-element extractant used in some regions.

The same soil can give different numbers under Olsen, Bray-1 and Mehlich-3. "Available
potassium" is similarly the NH4OAc-extractable fraction; "available sulphur" is the
CaCl2-extractable fraction; "available nitrogen" is the alkaline-permanganate-distillable
fraction. These are method-defined pools.

A spectrum can, at best, be statistically calibrated to predict the result of *one*
specific method in *one* soil domain. It cannot know which operational pool the user
has in mind. A model that predicts Olsen-P is not a measurement of "available P" in
general, and it must never be applied to a Bray-P laboratory result.

### 2.4 Metals and contaminants

Total metal concentrations are measured after acid digestion (EPA 3050B or 3051A) and
quantified by ICP-OES (EPA 6010D) or ICP-MS (EPA 6020B); mercury uses cold-vapour
atomic spectroscopy (EPA 7471B). These methods reach mg/kg or ug/kg levels and are
subject to contamination control, blanks, certified reference materials and regulatory
context.

Visible-NIR metal models exist in the research literature, but they exploit indirect
correlations with iron oxides, clay, organic matter or contamination source. They are
soil- and site-specific, degrade under a change of source or matrix, and are unsuitable
for compliance or food-safety decisions. The 18-band sensor has roughly 18 broad
predictors; it cannot resolve the electronic transitions of Pb, Cd, As or Hg at
environmental concentrations in a complex soil matrix.

XRF (EPA 6200) is a useful field screening technique for some elements, but it is a
different physical method, requires its own calibration and reference materials, and
must be confirmed by a competent laboratory when a decision depends on the result. It
is not a Vis-NIR accessory.

### 2.5 Microbial and biological properties

Microbial biomass carbon is measured by chloroform fumigation-extraction; respiration by
incubation and CO2 measurement; enzymes by substrate-specific colorimetric assays;
community composition by amplicon sequencing or PLFA; abundance by qPCR. Each method
has its own incubation time, temperature, moisture, extraction efficiency and
coefficient.

A reflectance spectrum does not count cells, measure ATP, detect a functional gene or
identify a pathogen. Research correlations between spectra and microbial properties are
usually indirect (organic matter, clay, moisture, management history) and are not stable
enough for a field instrument without paired biological ground truth. The catalogue
therefore keeps these rows `not_measured`.

### 2.6 Statistical reasons the gap persists

Even for the best spectral targets (SOC, clay, pH), 18 broad bands create a
high-collinearity, low-rank problem:

- many soil properties co-vary with organic matter, clay, moisture and colour;
- random train/test splits leak near-duplicate samples from the same field;
- a wide concentration range inflates R²;
- local calibrations do not transfer across soil orders, parent materials or seasons;
- laboratory reference error is often ignored in the reported model error.

The correct response is grouped train/validation splits, external validation, an
applicability domain, 90% prediction intervals and honest abstention. It is not a
larger list of claimed parameters.

### 2.7 Consequence for the catalogue

| Parameter group | Best 18-band state | Required method or instrument |
|---|---|---|
| SOC, clay, pH, texture, moisture | `estimated` after local calibration | Paired lab reference; model manifest; G3/G4 |
| Total N, total C, C:N, OM | `estimated` only as correlated/derived values | Kjeldahl/Dumas, combustion; local calibration |
| Available N/P/K/S, nitrate, ammonium | `lab` | Extraction + distillation/colorimetry/ICP |
| Exchangeable cations, CEC, base saturation, ESP, SAR | `lab` / `not_measured` | NH4OAc or BaCl2 displacement + ICP/AAS |
| Carbonate, chloride, sulphate, bicarbonate | `not_measured` | Calcimetry, titration, IC/ICP |
| Metals and contaminants | `not_measured` / `lab` | Acid digestion + ICP-OES/MS; XRF screening only |
| Biological properties | `not_measured` | Incubation, fumigation, enzyme assays, qPCR/sequencing |

## 3. Method families

### 3.1 Soil reaction, salinity and carbonate

| Method family | Typical standard | Measurand and notes | Catalogue IDs |
|---|---|---|---|
| pH in water or CaCl2 | ISO 10390 | Potentiometry; 1:2.5 or 1:5 soil:solution. Water and CaCl2 results differ; never mix. | `soil_ph` |
| Electrical conductivity | ISO 11265 | Conductivity cell with temperature compensation; 1:2.5 or 1:5 extract; ratio must be declared. | `soil_ec` |
| Carbonate/CCE | ISO 10693 | Calcimeter, acid digestion, CO2 volume; reports CaCO3 equivalent. | `soil_carbonate_cce` |
| Bicarbonate | USSL Handbook 60 | Titration of the saturation extract; irrigation/saline-sodic context. | `soil_bicarbonate` |
| Chloride | USSL Handbook 60; ion chromatography | Water or saturation extract; titration or IC. | `soil_chloride` |
| Sulphate | Turbidimetric or ICP-OES | CaCl2/water extract; BaSO4 turbidity or ICP; gypsum interferes. | `soil_sulphate` |

### 3.2 Carbon and nitrogen

| Method family | Typical standard | Measurand and notes | Catalogue IDs |
|---|---|---|---|
| Walkley-Black | ISO 14235; Walkley and Black 1934 | Sulfochromic oxidation, back-titration; routine SOC; recoveries are conventionally ~75-80%, so a correction factor is used and must be stated. | `soil_organic_carbon` |
| Dry combustion | ISO 10694 | Total C by combustion; SOC requires carbonate removal or subtraction; reference method. | `soil_organic_carbon`, `soil_total_c` |
| Kjeldahl | ISO 11261 | Total N after digestion; does not recover nitrate/nitrite unless reduced. | `soil_total_n` |
| Dumas/dry combustion | ISO 13878 | Total N by elemental analysis; reference method. | `soil_total_n` |
| Nitrate and ammonium | ISO 14256-2 | 2 M KCl extraction, flow analysis/colorimetry/IC; field-moist handling matters. | `soil_nitrate_n`, `soil_ammonium_n` |
| Organic matter | Derived | OM = SOC x 1.724 (Van Bemmelen); conventional, not a measurement. | `soil_organic_matter` |
| C:N | Derived | Mass ratio; exclude carbonate C; propagate uncertainty. | `soil_cn_ratio` |

### 3.3 Available macronutrients

| Method family | Typical standard | Measurand and notes | Catalogue IDs |
|---|---|---|---|
| Alkaline permanganate N | Subbiah and Asija 1956; SHC protocol | Distillable N after alkaline KMnO4; operationally defined; not total N. | `soil_available_n` |
| Olsen P | ISO 11263; Olsen et al. 1954 | 0.5 M NaHCO3 pH 8.5; ascorbic-acid colorimetry; neutral/calcareous soils. | `soil_available_p` |
| Bray-1 P | Bray and Kurtz 1945 | 0.03 M NH4F + 0.025 M HCl; acidic soils; not interchangeable with Olsen. | `soil_available_p` (method variant) |
| NH4OAc K | USDA SSIR 42 | 1 M NH4OAc pH 7; flame photometry or ICP-OES; exchangeable + soluble K. | `soil_available_k`, `soil_exchangeable_k` |
| CaCl2 S | SHC protocol; turbidimetric/ICP | 0.15% CaCl2 extractable S; method varies by state; confirm. | `soil_available_s` |

### 3.4 Micronutrients

| Method family | Typical standard | Measurand and notes | Catalogue IDs |
|---|---|---|---|
| DTPA extraction | Lindsay and Norvell 1978 | 0.005 M DTPA + 0.01 M CaCl2 + 0.1 M TEA, pH 7.3; ICP-OES/AAS; Zn, Fe, Cu, Mn. | `soil_dtpa_zn`, `soil_dtpa_fe`, `soil_dtpa_cu`, `soil_dtpa_mn` |
| Hot-water B | Berger and Truog 1939; azomethine-H | Boiling water extraction; boron-free glassware; colorimetry or ICP-OES. | `soil_hotwater_b` |
| Total Mo, Co, Se, Ni | EPA 3050B/6010D/6020B; ISO 22036 | Acid digestion; ICP-OES/MS; total concentration, not available fraction. | `soil_mo`, `soil_co`, `soil_se`, `soil_ni` |
| Extractable Si | Method family; verify | CaCl2 or acetate buffer; ICP-OES/colorimetry; method-dependent. | `soil_si` |
| Exchangeable Al | USDA SSIR 42; KCl extraction | 1 M KCl, ICP/AAS; pH-dependent; Al toxicity context. | `soil_al` |

### 3.5 Exchangeable cations, CEC and sodicity

| Method family | Typical standard | Measurand and notes | Catalogue IDs |
|---|---|---|---|
| NH4OAc pH 7 | USDA SSIR 42 | Saturate with NH4OAc, displace with NH4Cl or KCl, measure Ca/Mg/Na/K; CEC at pH 7. | `soil_exchangeable_ca`, `soil_exchangeable_mg`, `soil_exchangeable_na`, `soil_exchangeable_k`, `soil_cec` |
| BaCl2 effective CEC | ISO 11260 | BaCl2 saturation, MgSO4 displacement; effective CEC at soil pH; also exchangeable Na/K/Ca/Mg and base saturation. | `soil_cec`, `soil_base_saturation` |
| ESP | Derived | Exchangeable Na / CEC x 100; pair with the CEC method. | `soil_esp` |
| SAR | USSL Handbook 60 | Saturation-extract Na / sqrt((Ca+Mg)/2); a water-extract index, not exchangeable Na. | `soil_sar` |

### 3.6 Total elements and contaminants

| Method family | Typical standard | Measurand and notes | Catalogue IDs |
|---|---|---|---|
| Acid digestion | EPA 3050B (or 3051A microwave) | Digests sediments, sludges and soils for ICP/AAS; not a total HF digestion for resistant minerals. | contaminant rows |
| ICP-OES | EPA 6010D; ISO 22036 | Major and trace elements; good for As, Cd, Cr, Cu, Mn, Ni, Pb, Zn at suitable levels. | contaminant rows |
| ICP-MS | EPA 6020B | Ultra-trace elements (Cd, As, Se, Mo, Sb, Ag, etc.); interference management required. | contaminant rows |
| Cold-vapour Hg | EPA 7471B | Mercury in solid/semisolid waste; CV-AAS/AFS. | `soil_hg` |
| XRF screening | EPA 6200 | Field-portable XRF; screening/semi-quantitative; confirm with lab for decisions. | contaminant rows (screening note) |
| Aqua regia/AAS | ISO 11047 | Cd, Cr, Co, Cu, Pb, Mn, Ni, Zn by flame or electrothermal AAS. | contaminant rows |

### 3.7 Physical and hydrological properties

| Method family | Typical standard | Measurand and notes | Catalogue IDs |
|---|---|---|---|
| Particle-size distribution | ISO 11277 | Sieving + sedimentation (hydrometer or pipette); <2 mm fraction; dispersion method matters. | `soil_sand`, `soil_silt`, `soil_clay`, `soil_texture_class` |
| Bulk density | ISO 11272 | Undisturbed core, oven-dry mass / field volume; depth and stones recorded. | `soil_bulk_density` |
| Particle density | ISO 11508 | Pycnometer; needed for porosity. | `soil_particle_density` |
| Aggregate stability | ISO 10930 | Wet-sieving of 0.25-2 mm aggregates; management/season sensitive. | `soil_aggregate_stability` |
| Penetration resistance | ASABE S313.3 | Cone penetrometer; record cone type, depth and field moisture. | `soil_penetration_resistance` |
| Gravimetric moisture | ISO 11465 | Oven-dry at 105 C; basis is w/w dry soil. | `soil_moisture` |
| Infiltration | ASTM D3385 | Double-ring infiltrometer; pre-wetting and ring size recorded. | `soil_infiltration` |
| Saturated hydraulic conductivity | ASTM D2434; field permeameter | Lab constant head or field Guelph; scale-dependent. | `soil_ksat` |
| Water retention | ISO 11274 | Pressure plate/membrane at -33 and -1500 kPa; field capacity and PWP are operational definitions. | `soil_field_capacity`, `soil_pwp`, `soil_paw` |
| Rooting depth | Field observation | Pit/auger; crop- and season-dependent. | `soil_rooting_depth` |

### 3.8 Biological properties

| Method family | Typical standard | Measurand and notes | Catalogue IDs |
|---|---|---|---|
| Basal respiration | ISO 16072 | Incubation, CO2 evolution; temperature, moisture and pre-incubation must be fixed. | `soil_respiration` |
| Substrate-induced respiration | ISO 14240-1; Anderson and Domsch 1978 | Glucose-induced CO2; biomass proxy. | `soil_sir` |
| Microbial biomass C/N | ISO 14240-2; Vance et al. 1987 | Chloroform fumigation-extraction; kEC/kEN factors. | `soil_mbc`, `soil_mbn` |
| Dehydrogenase | ISO 23753-1 | TTC reduction to TPF; colorimetry. | `soil_dehydrogenase` |
| Phosphatase | ISO 20130; Tabatabai and Bremner 1969 | p-Nitrophenyl phosphate; pH buffer and incubation fixed. | `soil_phosphatase` |
| Urease | ISO 20130; Kandeler and Gerber 1988 | Urea hydrolysis, ammonium determination. | `soil_urease` |
| Beta-glucosidase | ISO 20130; Eivazi and Tabatabai 1988 | p-Nitrophenyl-beta-D-glucoside; colorimetry. | `soil_beta_glucosidase` |
| FDA hydrolysis | Schnuerer and Rosswall 1982 | Broad microbial activity index; not a specific enzyme. | `soil_fda` |
| Community profile | ISO 11063; Earth Microbiome Project | DNA extraction + 16S/ITS amplicon sequencing or PLFA; compositional. | `soil_microbial_community` |
| Bacterial/fungal abundance | ISO 17601; MIQE | qPCR of 16S/ITS; gene copies, not cell counts. | `soil_bacterial_abundance`, `soil_fungal_abundance` |
| Functional genes | ISO 17601; MIQE | qPCR of nifH, amoA, nirK/nirS, nosZ, phoD, etc.; gene presence is not activity. | `soil_functional_genes` |
| Mycorrhizal colonisation | Phillips and Hayman 1970 | Root clearing/staining, grid-line intersect; destructive root sampling. | `soil_mycorrhiza` |
| Pathogens | Method family; verify | Culture, qPCR or sequencing for a named pathogen; biosafety. | `soil_pathogens` |

### 3.9 Visible-NIR spectroscopy and OSSL

The legitimate route from OSSL to an 18-band device is:

1. Select OSSL spectra that cover the target soil domain and have the target laboratory
   method recorded.
2. Convolve each continuous spectrum with the AS7265x channel response functions
   (Gaussian approximation with ~20 nm FWHM, or measured response functions).
3. Train a reduced model (PLSR, Cubist, random forest or memory-based learning) on the
   simulated 18-band data.
4. Split by site/field/season, not randomly; keep an external test set.
5. Report R², RMSE, bias, RPD, 90% prediction interval, coverage and out-of-domain rate,
   overall and by soil subgroup.
6. Publish a model manifest with training data, license, preprocessing, domain and
   limitations.

OSSL references are **C1 confirmed**:

- OSSL manual: <https://soilspectroscopy.github.io/ossl-manual/>
- Soil Spectroscopy for Global Good: <https://soilspectroscopy.org/>
- OSSL paper: <https://doi.org/10.1371/journal.pone.0296545>
- OSSL data archive: <https://doi.org/10.5281/zenodo.5759693>

Reported OSSL performance is property- and dataset-dependent. SOC and clay are the most
reliable visible-NIR targets; available N/P/K, micronutrients and metals are weak or
unreliable without local calibration. The 18-band simulation step must be documented,
and its performance loss must be reported (Constitution, Data Governance).

## 4. Method selection and comparability rules

1. **One method per model.** A model manifest records the reference method, extraction
   ratio, standard edition and laboratory. A different method is a different target.
2. **One basis per result.** Store the basis (dry soil, extract, charge, root length) and
   the unit. Never convert between mg/kg and cmol(+)/kg without the equivalent weight
   and charge.
3. **Detection and quantification limits.** A result below the LOD is not zero. Report
   `<LOD` with the limit, and do not use it as a training target without censoring.
4. **Accreditation.** Prefer an ISO/IEC 17025-accredited laboratory (in India, NABL
   accreditation is the usual marker). Record the certificate and method code.
5. **QC samples.** Every batch should include a reagent blank, a duplicate, a certified
   reference material where available, and a spiked recovery for trace metals.
6. **Chain of custody.** Record sample ID, date/time, depth, preparation, storage and
   handover. Pair the device scan and the lab aliquot with the same sample ID and a
   blinded split.
7. **Sample preparation for pairing.** For visible-NIR pairing, both the scan and the
   lab aliquot should come from the same air-dried, 2 mm-sieved, homogenised sample.
   Biological samples are the exception: keep them field-moist and cold, and follow the
   assay SOP.
8. **No retrospective method mixing.** Do not pool Olsen and Bray results, or NH4OAc
   and BaCl2 CEC results, into one calibration without a method indicator and a
   validation that separates them.

## 5. India Soil Health Card core 12: method map

| SHC parameter | Common SHC method family | Unit | Catalogue ID | 18-band class |
|---|---|---|---|---|
| Available N | Alkaline KMnO4 distillation | mg/kg | `soil_available_n` | `lab` |
| Available P | Olsen (neutral/calcareous) or Bray-1 (acidic) | mg/kg | `soil_available_p` | `lab` |
| Available K | 1 M NH4OAc pH 7 | mg/kg | `soil_available_k` | `lab` |
| Available S | 0.15% CaCl2, turbidimetric/ICP | mg/kg | `soil_available_s` | `lab` |
| Zn | DTPA + ICP/AAS | mg/kg | `soil_dtpa_zn` | `lab` |
| Fe | DTPA + ICP/AAS | mg/kg | `soil_dtpa_fe` | `lab` |
| Cu | DTPA + ICP/AAS | mg/kg | `soil_dtpa_cu` | `lab` |
| Mn | DTPA + ICP/AAS | mg/kg | `soil_dtpa_mn` | `lab` |
| B | Hot-water + azomethine-H/ICP | mg/kg | `soil_hotwater_b` | `lab` |
| pH | 1:2.5 soil:water, electrode | pH units | `soil_ph` | `estimated` |
| EC | 1:2.5 soil:water, conductivity cell | dS/m | `soil_ec` | `not_measured` |
| Organic carbon | Walkley-Black or dry combustion | g/kg | `soil_organic_carbon` | `estimated` |

The exact SHC method can vary by state laboratory. The report must use the method on the
lab certificate, not an assumed national method. The SHC FAQ is **C2 project-cited**:
<https://soilhealth.dac.gov.in/files/FAQ_Final_English.pdf>. The 12-parameter list is
confirmed by the PIB release **C1**: <https://pib.gov.in/PressReleasePage.aspx?PRID=2104403>.

## 6. Uncertainty and reporting

Report, at minimum:

- **Repeatability**: standard deviation of replicate scans of the same prepared sample,
  per channel and per estimated parameter.
- **Reproducibility**: standard deviation across repacking, operators, days and devices.
- **Model error**: RMSE and bias on a held-out set, with n and the concentration range.
- **R² and RPD**: useful context, but never sufficient on their own. RPD is the ratio of
  the reference standard deviation to RMSE.
- **90% prediction interval**: the interval the report displays for an individual
  sample. It must be empirically checked (coverage 85-95% is a reasonable target).
- **Applicability domain**: method, threshold and training coverage. Out-of-domain
  samples must abstain.
- **LOD/LOQ**: laboratory and, where meaningful, model detection limits.
- **Out-of-domain rate**: the fraction of field samples that the model rejects.

Do not report more significant figures than the method supports. Do not report a single
"accuracy" number for a multi-parameter instrument. Do not hide laboratory error inside
model error.

## 7. Citation register

### 7.1 Confirmed method papers (C1)

| Key | Citation | DOI / URL |
|---|---|---|
| Walkley and Black 1934 | Walkley, A. and Black, I.A. An examination of the Degtjareff method for determining soil organic matter, and a proposed modification of the chromic acid titration method. *Soil Science* 37(1):29-38 (1934). | <https://doi.org/10.1097/00010694-193401000-00003> |
| Bray and Kurtz 1945 | Bray, R.H. and Kurtz, L.T. Determination of total, organic and available forms of phosphorus in soils. *Soil Science* 59(1):39-45 (1945). | <https://doi.org/10.1097/00010694-194501000-00006> |
| Murphy and Riley 1962 | Murphy, J. and Riley, J.P. A modified single solution method for the determination of phosphate in natural waters. *Analytica Chimica Acta* 27:31-36 (1962). | <https://doi.org/10.1016/S0003-2670(00)88444-5> |
| Lindsay and Norvell 1978 | Lindsay, W.L. and Norvell, W.A. Development of a DTPA soil test for zinc, iron, manganese and copper. *Soil Science Society of America Journal* 42:421-428 (1978). | <https://doi.org/10.2136/sssaj1978.03615995004200030009x> |
| Vance et al. 1987 | Vance, E.D., Brookes, P.C. and Jenkinson, D.S. An extraction method for measuring soil microbial biomass C. *Soil Biology and Biochemistry* 19(6):703-707 (1987). | <https://doi.org/10.1016/0038-0717(87)90052-6> |
| Anderson and Domsch 1978 | Anderson, J.P.E. and Domsch, K.H. A physiological method for the quantitative measurement of microbial biomass in soils. *Soil Biology and Biochemistry* 10:215-221 (1978). | <https://doi.org/10.1016/0038-0717(78)90099-8> |
| Tabatabai and Bremner 1969 | Tabatabai, M.A. and Bremner, J.M. Use of p-nitrophenyl phosphate for assay of soil phosphatase activity. *Soil Biology and Biochemistry* 1:301-307 (1969). | <https://doi.org/10.1016/0038-0717(69)90012-1> |
| Eivazi and Tabatabai 1988 | Eivazi, F. and Tabatabai, M.A. Glucosidases and galactosidases in soils. *Soil Biology and Biochemistry* 20(5):601-606 (1988). | <https://doi.org/10.1016/0038-0717(88)90141-1> |
| Kandeler and Gerber 1988 | Kandeler, E. and Gerber, H. Short-term assay of soil urease activity using colorimetric determination of ammonium. *Biology and Fertility of Soils* 6:68-72 (1988). | <https://doi.org/10.1007/BF00257924> |
| Schnuerer and Rosswall 1982 | Schnuerer, J. and Rosswall, T. Fluorescein diacetate hydrolysis as a measure of total microbial activity in soil and litter. *Applied and Environmental Microbiology* 43(6):1256-1261 (1982). | <https://doi.org/10.1128/aem.43.6.1256-1261.1982> |
| MIQE | Bustin, S.A. et al. The MIQE guidelines: minimum information for publication of quantitative real-time PCR experiments. *Clinical Chemistry* 55(4):611-622 (2009). | <https://doi.org/10.1373/clinchem.2008.112797> |

### 7.2 Standards and official guidance

| Key | Standard / guidance | URL | Confidence |
|---|---|---|---|
| ISO 10390 | Soil quality - Determination of pH (current edition 2021) | <https://www.iso.org/standards.html> (search by designation) | C1 portal; edition C3 verify |
| ISO 11265 | Soil quality - Determination of electrical conductivity | ISO portal, search by designation | C3 verify edition |
| ISO 11277 | Soil quality - Determination of particle size distribution in mineral soil material - Sieving and sedimentation (2020) | <https://www.iso.org/standard/69496.html> | C1 |
| ISO 13878 | Soil quality - Determination of total nitrogen content by dry combustion (1998) | <https://www.iso.org/standard/23117.html> | C1 |
| ISO 11261 | Soil quality - Determination of total nitrogen - Modified Kjeldahl method (1995) | ISO portal, search by designation | C3 verify edition |
| ISO 10694 | Soil quality - Determination of organic and total carbon after dry combustion (1995) | ISO portal, search by designation | C3 verify edition |
| ISO 14235 | Soil quality - Determination of organic carbon by sulfochromic oxidation (1998) | ISO portal, search by designation | C3 verify edition |
| ISO 11263 | Soil quality - Determination of phosphorus - Spectrometric determination of phosphorus soluble in sodium hydrogen carbonate solution (1994) | <https://www.iso.org/standard/19241.html> | C1 |
| ISO 14256-2 | Soil quality - Determination of nitrate, nitrite and ammonium in field-moist soils by extraction with potassium chloride solution - Part 2 (2005) | ISO portal, search by designation | C3 verify edition |
| ISO 11260 | Soil quality - Determination of effective cation exchange capacity and base saturation level using barium chloride solution (2018) | <https://www.iso.org/standard/60566.html> | C1 |
| ISO 10693 | Soil quality - Determination of carbonate content - Volumetric method (1995) | ISO portal, search by designation | C3 verify edition |
| ISO 11272 | Soil quality - Determination of dry bulk density (2017) | <https://www.iso.org/standard/68255.html> | C1 |
| ISO 11508 | Soil quality - Determination of particle density (2017) | ISO portal, search by designation | C3 verify edition |
| ISO 10930 | Soil quality - Measurement of the stability of soil aggregates subjected to the action of water (2012) | ISO portal, search by designation | C3 verify edition |
| ISO 11465 | Soil quality - Determination of dry matter and water content on a mass basis (1993) | ISO portal, search by designation | C3 verify edition |
| ISO 11274 | Soil quality - Determination of the water-retention characteristic - Laboratory methods (2019) | ISO portal, search by designation | C3 verify edition |
| ISO 16072 | Soil quality - Laboratory methods for determination of microbial soil respiration (2002) | ISO portal, search by designation | C3 verify edition |
| ISO 14240-1 | Soil quality - Determination of soil microbial biomass - Part 1: Substrate-induced respiration method (1997) | ISO portal, search by designation | C3 verify edition |
| ISO 14240-2 | Soil quality - Determination of soil microbial biomass - Part 2: Fumigation-extraction method (1997) | ISO portal, search by designation | C3 verify edition |
| ISO 23753-1 | Soil quality - Determination of dehydrogenases activity in soils - Part 1: TTC method (2019) | ISO portal, search by designation | C3 verify edition |
| ISO 20130 | Soil quality - Measurement of enzyme activity patterns in soil samples using colorimetric substrates in micro-well plates (2018) | <https://www.iso.org/standard/67074.html> | C1 |
| ISO 11063 | Soil quality - Method to directly extract DNA from soil samples (2020) | ISO portal, search by designation | C3 verify edition |
| ISO 17601 | Soil quality - Estimation of abundance of selected microbial gene sequences by qPCR from DNA directly extracted from soil (current edition) | ISO portal, search by designation | C3 verify year |
| ISO 11047 | Soil quality - Determination of Cd, Cr, Co, Cu, Pb, Mn, Ni and Zn - Flame and electrothermal AAS (1998) | <https://www.iso.org/standard/24010.html> | C1 |
| ISO 22036 | Environmental solid matrices - Determination of elements by ICP-OES (2024) | ISO portal, search by designation | C3 verify edition |
| EPA 3050B | Acid digestion of sediments, sludges and soils | <https://www.epa.gov/sites/default/files/2015-06/documents/epa-3050b.pdf> | C1 |
| EPA 6010D | Inductively coupled plasma-optical emission spectrometry | <https://www.epa.gov/hw-sw846/sw-846-test-method-6010d-inductively-coupled-plasma-optical-emission-spectrometry-icp-oes> | C1 |
| EPA 6020B | Inductively coupled plasma-mass spectrometry | <https://www.epa.gov/sites/default/files/2015-12/documents/6020b.pdf> | C1 |
| EPA 7471B | Mercury in solid or semisolid waste - manual cold-vapour technique | <https://www.epa.gov/hw-sw846/sw-846-test-method-7471b-mercury-solid-or-semisolid-waste-manual-cold-vapor-technique> | C1 |
| EPA 6200 | Field-portable X-ray fluorescence spectrometry | <https://www.epa.gov/hw-sw846/sw-846-test-method-6200-field-portable-x-ray-fluorescence-spectrometry-determination> | C1 |
| USDA SSIR 42 | Soil Survey Laboratory Methods Manual | <https://www.nrcs.usda.gov/resources/guides-and-instructions/soil-survey-laboratory-methods-manual> | C1 |
| USSL Handbook 60 | Diagnosis and improvement of saline and alkali soils | <https://www.ars.usda.gov/ARSUserFiles/20360500/hb60_pdf/hb60complete.pdf> | C1 |
| SHC FAQ | Government of India Soil Health Card FAQ | <https://soilhealth.dac.gov.in/files/FAQ_Final_English.pdf> | C2 project-cited; verify PDF |
| PIB SHC release | 12-parameter Soil Health Card list | <https://pib.gov.in/PressReleasePage.aspx?PRID=2104403> | C1 |
| OSSL manual | Open Soil Spectral Library manual | <https://soilspectroscopy.github.io/ossl-manual/> | C1 |
| OSSL paper | Open Soil Spectral Library, PLOS ONE (2024) | <https://doi.org/10.1371/journal.pone.0296545> | C1 |
| OSSL data | OSSL Zenodo archive | <https://doi.org/10.5281/zenodo.5759693> | C1 |
| AS7265x datasheet | AMS AS7265x 18-channel multispectral chipset datasheet | <https://cdn.sparkfun.com/assets/c/2/9/0/a/AS7265x_Datasheet.pdf> | C1 |
| SparkFun Triad | SEN-15050 product page and hookup guide | <https://www.sparkfun.com/products/15050>; <https://learn.sparkfun.com/tutorials/spectral-triad-as7265x-hookup-guide> | C1 |
| SparkFun library | AS7265x Arduino library (channel order, API) | <https://github.com/sparkfun/SparkFun_AS7265x_Arduino_Library> | C1 |
| Earth Microbiome Project | DNA extraction and amplicon protocols | <https://earthmicrobiome.org/protocols-and-standards/> | C1 |

### 7.3 Author-year citations without an asserted DOI

These are standard methods; the exact bibliographic details are **C3 verify** before
external publication. No DOI is asserted.

| Key | Citation | Notes |
|---|---|---|
| Subbiah and Asija 1956 | Subbiah, B.V. and Asija, G.L. A rapid procedure for the estimation of available nitrogen in soils. *Current Science* 25:259-260 (1956). | Alkaline permanganate N; verify page range. |
| Olsen et al. 1954 | Olsen, S.R., Cole, C.V., Watanabe, F.S. and Dean, L.A. Estimation of available phosphorus in soils by extraction with sodium bicarbonate. USDA Circular 939 (1954). | Olsen P; no DOI. |
| Berger and Truog 1939 | Berger, K.C. and Truog, E. Boron determination in soils and plants. *Industrial and Engineering Chemistry, Analytical Edition* 11:540-545 (1939). | Hot-water B; verify volume/pages. |
| Casida et al. 1964 | Casida, L.E., Klein, D.A. and Santoro, T. Soil dehydrogenase activity. *Soil Science* 98:371-376 (1964). | TTC dehydrogenase; verify. |
| Phillips and Hayman 1970 | Phillips, J.M. and Hayman, D.S. Improved procedures for clearing roots and staining parasitic and vesicular-arbuscular mycorrhizal fungi for rapid assessment of infection. *Transactions of the British Mycological Society* 55:158-161 (1970). | Mycorrhizal staining; verify DOI if needed. |
| Gillman 1979 | Gillman, G.P. A proposed method for the measurement of exchange properties of highly weathered soils. *Australian Journal of Soil Research* 17:461-466 (1979). | BaCl2 CEC background; ISO 11260 is the primary reference. |
| ASABE S313.3 | ASABE Standard S313.3: Soil cone penetrometer. | Edition and URL verify. |
| ASTM D3385 | Standard test method for infiltration rate of soils in field using double-ring infiltrometer. | Edition verify. |
| ASTM D2434 | Standard test method for permeability of granular soils (constant head). | Edition verify. |

## 8. Items to verify before publication

The following are deliberately flagged. Do not present them as authoritative until
checked:

1. **SHC FAQ PDF**: the URL is project-cited; confirm the current PDF and the exact
   state-level method variations. The 12-parameter list itself is confirmed by PIB.
2. **ISO edition years**: several standards are paywalled; confirm the current edition
   and designation before citing. The confirmed catalogue links are listed in 7.2.
3. **ISO 17601 edition**: the current edition/year must be confirmed.
4. **Extractable Si method**: the method family is real, but the exact standard and
   extractant used by the chosen laboratory must be confirmed.
5. **Pathogen methods**: pathogen-specific; confirm the assay, target, LOD and biosafety
   requirements with the laboratory.
6. **Ksat field method**: ASTM D2434 is a laboratory method; a field Guelph/permeameter
   method must be specified separately.
7. **AS7265x chip-to-channel allocation**: the datasheet channel centres are confirmed
   (410-940 nm, 20 nm FWHM), but the exact AS72651/52/53 allocation must be checked
   against the current datasheet and verified on the bench. Firmware should treat the 18
   channels as a virtual ordered array and verify identity at boot.
8. **OSSL dataset licenses**: each OSSL component has its own license. Record it in the
   dataset manifest before training or redistribution.
9. **Berger and Truog 1939, Casida 1964, Phillips and Hayman 1970**: page ranges and
   DOIs are not asserted; check before publication.
10. **NIST SRM 2709a/2710a/2711a**: use certified reference materials where available;
    confirm the current certificate and expiry.

## 9. What this document does not do

It does not certify the AgriNex device, validate a model, replace a laboratory SOP or
provide regulatory advice. It defines the method families and the honesty rules that the
app, report and model manifests must follow. Validation evidence belongs in the model
evaluation report (Gate G3) and the paired laboratory study (Gate G4).
