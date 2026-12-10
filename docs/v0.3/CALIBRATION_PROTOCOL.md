# Calibration and Validation Protocol (V0.3)

**Status:** draft for review; calibration SOP for the AS7265x soil analyser
**Date:** 2026-12-10
**Scope:** dark/white referencing, repeatability, paired laboratory calibration, model
validation, drift monitoring and change control.
**Companion documents:** [`AS7265X_DEVICE_GUIDE.md`](AS7265X_DEVICE_GUIDE.md),
[`soil-parameters/CATALOG.md`](soil-parameters/CATALOG.md),
[`soil-parameters/METHODS.md`](soil-parameters/METHODS.md),
[`../.specify/memory/constitution.md`](../.specify/memory/constitution.md)

> **Two different calibrations.** *Device calibration* makes the optical head
> repeatable (dark, white, geometry, temperature). *Model calibration* relates the
> 18-band reflectance to a laboratory reference value. Passing the first does not
> validate the second. A model is not shipped until both are documented.

## 1. Calibration objects

| Object | What is calibrated | Evidence | Owner |
|---|---|---|---|
| Optical baseline | Dark current, white reference, gain/integration, geometry | per-scan QC; G1 repeatability | firmware/hardware |
| Channel response | 18 filter centres and widths, stray light | bench characterisation; model manifest | hardware |
| Property model | Reflectance → SOC, clay, pH, texture, moisture, etc. | G3 evaluation; G4 paired lab | analysis/science |
| Laboratory reference | The lab method and its uncertainty | accreditation certificate; method code | reference lab |

A property model is only valid for the exact sensor, firmware, optical geometry,
preprocessing and reference method recorded in its manifest. A change to any of those is
a new calibration event.

## 2. Roles and prerequisites

- **Device operator:** prepares the sample, runs the scan, records metadata, checks QC.
- **Calibration lead:** owns the reference standards, schedules re-referencing, reviews
  drift, signs calibration revisions.
- **Reference laboratory:** accredited (ISO/IEC 17025; in India, NABL is the usual
  marker), reports method, LOD/LOQ and certificate.
- **Model owner:** produces the manifest, evaluation report and applicability domain.
- **Reviewer:** independent check of the split, metrics and limitations before G3/G4.

Prerequisites before any calibration campaign:

1. The device passes the bring-up checklist in the device guide.
2. The protocol schemas and model-manifest schema are frozen (G0).
3. A sample ID and chain-of-custody scheme exists.
4. The reference lab has confirmed method codes, units, bases and LOD/LOQ in writing.
5. The optical cup, white reference and dark cap are serialised and recorded.

## 3. Reference standards

| Standard | Purpose | Acceptance / note | Cadence |
|---|---|---|---|
| Dark cap | Dark current and stray light | matte black, light-tight, same geometry as sample | every scan |
| White reference | Reflectance normalisation | matte PTFE or ceramic; stable; serialised | every scan, plus batch start/end |
| Grey tile | Linearity / sanity check | known diffuse reflectance; matte | daily or after service |
| Control soil puck | Drift monitoring | homogeneous, stable, sealed; assigned reference values | weekly/monthly |
| NIST SRM 2709a / 2710a / 2711a | Lab QC and method validation | certified reference materials; **verify current certificate and expiry** | per lab batch |
| Lab duplicates and blanks | Precision and contamination | per lab SOP | per batch |

Do not use paper, painted tiles, or unknown plastics as a white reference. Optical
brighteners, gloss and aging make them unsuitable.

### 3.1 Reference handling

- Handle by the edge; never touch the optical surface.
- Store covered, dry and out of sunlight.
- Clean only with the manufacturer's recommended method.
- Record the reference ID, certificate (if any), cleaning date and any visible damage.
- Retire a reference if it is scratched, stained, warped or has drifted beyond the
  control chart limit.

## 4. Dark and white cadence

### 4.1 Per scan

1. Dark capture: all LEDs off, same gain/integration as the sample, 3 reads averaged.
2. White capture: white LED only, same gain/integration, 3 reads averaged.
3. Sample capture: white LED only, 3 replicates.
4. Re-check dark and white at the end of a batch of 10 scans, or after 15 minutes,
   whichever comes first.

### 4.2 Re-reference triggers

Re-capture the white reference immediately when any of these occurs:

- the cup, white reference, window or LED has been cleaned or changed;
- the device has been moved, bumped or the lid has been opened to ambient light;
- chip temperature changes by more than 2 °C since the last white;
- gain or integration changes;
- the white-delta control chart shows a shift;
- a scan fails the white repeatability or saturation check.

### 4.3 Proposed reference acceptance

| Check | Proposed limit | If failed |
|---|---|---|
| Dark mean | < 100 counts/channel | re-cap; check light leak; cool |
| Dark max | < 500 counts/channel | investigate before subtracting |
| White delta | 10,000-60,000 counts/channel | adjust exposure; check LED/reference |
| White saturation | no channel ≥ 63,000 | lower integration/gain; retry |
| White repeatability | CV ≤ 2% (channels > 10,000 delta) | re-seat/replace reference |
| White drift | < 5% from previous accepted white | investigate LED/thermal/geometry |

These are **proposed engineering targets**, not regulatory limits. They are ratified at
G1 and re-checked at G4.

## 5. Scan SOP

1. Verify device identity, firmware, calibration revision and temperature.
2. Confirm the sample is prepared for the intended workflow (air-dry and 2 mm sieved
   for mineral reflectance; field-moist and cold for biological assays).
3. Fill the cup to the fixed line; level the surface; do not compact.
4. Record sample ID, depth, preparation, moisture basis, operator and timestamp.
5. Run the dark → white → sample sequence.
6. Inspect per-channel QC: saturation, low signal, SNR, replicate CV.
7. If QC fails, do not "fix" the spectrum. Re-prepare, re-reference or abort.
8. Store raw counts, settings, temperatures and QC with the scan.

A scan is `complete` only when all 18 channels are present and every channel is either
`valid` or explicitly flagged. A partial or aborted scan is stored as such, never
promoted to complete.

## 6. Repeatability and reproducibility

### 6.1 Tier 1 — same pack

- 3 soils (low/medium/high reflectance), 3 replicate reads each, same pack.
- Metric: per-channel CV and per-parameter standard deviation.
- Proposed acceptance: CV ≤ 5% for channels with signal > 5× noise.

### 6.2 Tier 2 — repack

- 3 soils × 3 independent repacks × 3 reads.
- Metric: variance components (pack, read, residual) and ICC.
- Proposed acceptance: repack CV ≤ 10% per channel; no parameter estimate moves by more
  than its 90% prediction interval.

### 6.3 Tier 3 — day/operator/device

- 3 soils × 3 days × 2 operators × 2 devices.
- Metric: repeatability, reproducibility, Bland-Altman bias and limits of agreement.
- Proposed acceptance: device bias < 0.5 × RMSE of the model; no device-specific
  significant bias after white referencing.

If Tier 1 fails, do not proceed to lab pairing. The problem is optical, not chemical.

## 7. Paired laboratory calibration

### 7.1 Sample pairing

- Split the same homogenised sample into a scan aliquot and a lab aliquot.
- Scan and lab aliquot must share the same sample ID, preparation and moisture basis.
- For mineral soil: air-dry, < 2 mm, homogenise, then split.
- For biological properties: separate field-moist, cold-chain aliquot; do not air-dry.
- Blind the lab to the scan result and, where possible, blind the analyst to the lab
  result.
- Include 10% blind duplicates and a method blank/CRM per lab batch.

### 7.2 Lab method record

For every result, record:

- parameter and catalogue ID;
- method code and standard edition;
- extraction/digestion, ratio and time;
- unit and basis;
- lab identity and accreditation;
- LOD/LOQ and result status (`<LOD`, `valid`, etc.);
- result date and certificate/reference.

A result without a method and basis is not a calibration target.

### 7.3 Sample size and coverage

These are **proposed minimums** for a defensible first model, not a statistical law:

| Requirement | Proposed minimum |
|---|---|
| Independent samples per model | 120 |
| External test samples (never used in tuning) | 30 |
| Samples per major soil subgroup | 20 |
| Blind duplicates | 10% of samples |
| Range coverage | span the intended advisory range, not just one farm |
| Sites/seasons | ≥ 5 sites and ≥ 2 seasons where the claim is regional |

With 18 predictors, 120 samples is a floor, not a guarantee. A model trained on one
village cannot be shipped as a national model. If the domain is narrow, say so in the
manifest and restrict the claim.

## 8. Calibration design and data splitting

1. **Group before splitting.** Split by field/site/season, not by individual spectrum.
   Random splits leak near-duplicate samples and inflate R².
2. **Three sets.** Training (~60%), validation (~20%) for tuning, test (~20%) held out
   until the end.
3. **External test.** Prefer a site or season not represented in training. If impossible,
   use a strict group split and say so.
4. **No target leakage.** Do not include lab-derived proxies of the target as inputs.
5. **Balance the range.** Do not let one extreme soil dominate the metric. Report performance
   by subgroup and over the intended range.
6. **Freeze the test set.** Record its hash before model development.
7. **No retrospective changes.** If the test set is used to change the model, it is no
   longer a test set; document the new split.

## 9. Model development

### 9.1 Preprocessing

Start simple and record every step:

- raw reflectance or absorbance (`log(1/R)`);
- SNV or MSC for scattering;
- Savitzky-Golay first derivative (window 5, polynomial 2) if it improves held-out
  performance; with 18 broad bands, smoothing is limited and must not be over-tuned;
- no per-sample normalisation that destroys the white reference;
- no imputation of missing channels without a flag.

Preprocessing is part of the model. It must be in the manifest and reproduced exactly by
the Python package and the app.

### 9.2 Algorithms

- **PLSR** as the interpretable baseline.
- **Cubist / random forest / gradient boosting** as challengers, with feature importance
  and a clear overfitting check.
- **Memory-based learning** only if the training library is large enough and the
  distance metric is documented.
- Prefer the simpler model when performance is equivalent. A 20-variable model with 18
  inputs and 120 samples is already at risk of overfitting.

### 9.3 Hyperparameters

Tune only inside the training/validation split, using grouped cross-validation. Do not
tune on the test set. Record the search space, the selected values and the selection
metric.

### 9.4 Uncertainty

- Report a **90% prediction interval** for each individual estimate, not just a global
  RMSE.
- Use bootstrapping, quantile regression or conformal prediction; state the method.
- Check empirical coverage on the held-out set (target 85-95%).
- Report interval width by parameter and soil subgroup. A narrow interval on a biased
  model is worse than a wide honest one.

### 9.5 Applicability domain

- Use a PCA score distance, Mahalanobis distance or k-nearest-neighbour distance in the
  preprocessed spectral space.
- Set the threshold so that ~90-95% of training samples are inside; report the exact
  rule.
- Store the domain method, threshold, training coverage and distance for every scan.
- Out-of-domain samples must abstain. Do not extrapolate silently.

## 10. Validation and acceptance

### 10.1 Metrics

Report, overall and by subgroup:

- R², RMSE, bias, RPD and RPIQ;
- 90% prediction-interval coverage and mean width;
- out-of-domain rate;
- n and the concentration range;
- reference-method uncertainty, so model error is not confused with lab error.

RPD = SD(reference) / RMSE. RPIQ = IQR(reference) / RMSE. Neither replaces a scatter
plot and a residual analysis.

### 10.2 Proposed model acceptance

These thresholds are **proposed engineering targets** to be ratified at G3/G4. They are
not regulatory limits and not marketing claims.

| Parameter | Proposed R² | Proposed RPD | Additional requirement |
|---|---:|---:|---|
| SOC | ≥ 0.75 | ≥ 1.8 | 90% PI coverage 85-95%; no carbonate interference |
| Clay | ≥ 0.70 | ≥ 1.6 | report by soil-order subgroup |
| pH | ≥ 0.70 | ≥ 1.5 | RMSE ≤ 0.5 pH; water/CaCl2 basis fixed |
| Moisture (prepared samples) | ≥ 0.70 | ≥ 1.5 | RMSE ≤ 3% w/w; basis declared |
| Total N | ≥ 0.65 | ≥ 1.4 | only with SOC; not available N |
| Texture class | n/a | n/a | ≥ 70% exact class; ≥ 90% within one class |
| Total C / C:N | ≥ 0.65 | ≥ 1.4 | only when carbonate is negligible |
| EC, CEC, available N/P/K/S, metals, microbes | n/a | n/a | no model shipped; lab/not_measured |

A model that fails the external test does not ship, even if cross-validation looks good.
A model that passes only by pooling methods or sites must split them and report the
degradation.

### 10.3 What "validation" does not mean

- It does not mean the device is a laboratory.
- It does not mean the estimate is valid outside the recorded domain.
- It does not mean a fertilizer recommendation is safe.
- It does not transfer to a different optical geometry, LED, firmware or white reference
  without revalidation.

## 11. Drift monitoring and recalibration

### 11.1 Control chart

- Scan the control soil puck at the start of each working day (or each batch).
- Plot each channel's white-referenced response and each shipped parameter estimate.
- Use a Shewhart chart (mean ± 3 SD) or EWMA/CUSUM for small shifts.
- Keep the control puck sealed and at the same preparation state.

### 11.2 Recalibration triggers

Recalibrate or revalidate when any of these occurs:

- control parameter shifts by > 0.5 × model RMSE sustained over 3 points;
- white delta changes by > 10% after a clean reference;
- LED current/output changes materially or an LED is replaced;
- optical window, cup, baffle or geometry changes;
- firmware changes gain/integration behaviour or channel order;
- device is dropped, serviced or exposed to extreme temperature/humidity;
- model passes its expiry date.

### 11.3 Model expiry

Proposed: a shipped model expires **12 months** after its validation date, or after any
hardware/optical change, whichever comes first. Expiry blocks analysis with a clear
message; it does not silently fall back to an older model. A revalidation can extend it
with new control and lab data.

## 12. Transfer and versioning

### 12.1 Device-to-device transfer

- Every device has its own white/dark baseline and temperature history.
- Compare each device against the control puck and a reference device.
- If the difference is within the model's repeatability, no correction is needed.
- If a stable bias remains, fit a device-specific intercept/slope on paired control
  measurements. Record it as a calibration revision; do not hide it in preprocessing.
- Never apply a correction derived from one device to another without evidence.

### 12.2 Revision rules

| Change | Required action |
|---|---|
| New device | bring-up, G1 repeatability, control chart |
| New white reference | re-baseline, compare control puck, new calibration revision |
| New firmware affecting optics/timing | re-run G1; revalidate affected models |
| New cup/geometry | full re-baseline and model revalidation |
| New model | new manifest, G3 report, G4 evidence, new model version |
| New lab method | new target definition; do not mix with the old model |

Every scan stores the firmware version, calibration revision and model ID used. Old
scans keep their original revision; never rewrite history.

## 13. Uncertainty budget

Report the combined uncertainty for each estimated parameter. Sources include:

| Source | Type | How to estimate |
|---|---|---|
| Reference laboratory | B | method precision, CRM recovery, LOD/LOQ |
| Sampling | B | field heterogeneity; separate sampling study |
| Sample preparation | B | repack/grind/sieve; Tier 2 study |
| Device noise | A | replicate scans; dark and white variation |
| White reference | B | certificate, drift, cleaning |
| Temperature | B | controlled temperature series |
| Model | B | RMSE and bias on held-out data |
| Domain | B | out-of-domain rate and subgroup performance |

Combine independent contributions in quadrature and report expanded uncertainty (k = 2)
with the coverage factor and the method. Do not add a generic "±10%" to every row.

## 14. Records and governance

Each calibration record must contain:

- device ID, hardware revision, firmware version;
- reference IDs and certificates;
- date, operator, temperature, humidity;
- gain, integration, LED currents;
- dark/white raw data and QC;
- control-puck results and chart;
- calibration revision and reason;
- model ID/version and manifest hash;
- reviewer and approval.

Records are retained for the life of the device plus the project retention period. No
farmer identity or coordinates in calibration logs shared externally. Lab data is linked
by sample ID, not by personal data.

## 15. Gate evidence map

| Gate | Calibration evidence |
|---|---|
| G0 | Schemas, catalogue and model-manifest contract frozen |
| G1 | Dark/white repeatability on a stable reference; Tier 1/2 results |
| G2 | Simulator → app → stored sample → PDF; no hardware claim |
| G3 | Model evaluation report with held-out metrics, PI coverage and domain stats |
| G4 | Paired lab validation on the documented sample set, with method and LOD |
| G5 | Field pilot in one named region, with drift and limitation records |

A gate is passed only with linked evidence. A presentation deck is not evidence.

## 16. References

- AgriNex Constitution, evidence gates and data governance:
  [`../.specify/memory/constitution.md`](../.specify/memory/constitution.md)
- AS7265x device guide: [`AS7265X_DEVICE_GUIDE.md`](AS7265X_DEVICE_GUIDE.md)
- Method and citation register: [`soil-parameters/METHODS.md`](soil-parameters/METHODS.md)
- OSSL manual: <https://soilspectroscopy.github.io/ossl-manual/>
- OSSL paper: <https://doi.org/10.1371/journal.pone.0296545>
- ISO/IEC 17025 (laboratory competence): verify the current edition before citing.
- NIST Standard Reference Materials 2709a, 2710a and 2711a: verify the current
  certificate, expiry and intended use before relying on them.
