# Experiment: 18-band PLSR baseline on synthetic organic carbon

**Status:** pipeline-validation experiment, not a soil-science result.
**Runs:** `runs/synthetic-clean-oc`, `runs/synthetic-noisy-oc`.
**Date of checked-in runs:** 2026-12-10.
**Code:** `src/agrinex_soil/` in this package.

This document records exactly what was run, how to reproduce it, what the
numbers mean, and what they do **not** mean. Every metric quoted below is read
from the checked-in `evaluation.json` / `manifest.json` files; none is
estimated or invented.

## 1. Question and claim boundary

The experiment answers one question:

> Does the simulation → convolution → PLSR → grouped holdout → domain-gate →
> manifest pipeline behave correctly and deterministically on data with a known
> generative model?

It does **not** answer:

> Can an 18-band AS7265x measure soil organic carbon in the field?

The targets are synthetic. They are affine functions of the same latent scores
that generate the spectra, so a correctly implemented linear model is expected
to recover them almost exactly. That is the point of the clean run: it is a
numerical and leakage test, not evidence of soil predictability.

## 2. Synthetic data generation

Both runs use `generate_synthetic` from `src/agrinex_soil/simulate.py` with the
parameters recorded in each `dataset_card.json`.

| Parameter | Clean run | Noisy run |
|---|---|---|
| `n_samples` | 600 | 600 |
| `n_sites` | 8 | 8 |
| `seed` | 42 | 42 |
| Continuous grid | 380–1000 nm, 5 nm step | 380–1000 nm, 5 nm step |
| `noise_sd` (per band) | 0.0 | 0.01 |
| `gain_drift` | 0.0 | 0.02 |
| `target_noise` | 0.0 | 0.05 |
| `site_effect_sd` | 0.0 | 0.0 |

### 2.1 Generative model

1. Draw four latent scores per sample from a standard normal distribution and
   clip them to **[-2.5, 2.5]**.
2. Build four fixed, smooth spectral basis curves over the continuous grid
   (`_smooth_basis` in `simulate.py`: Gaussian bumps and troughs centred between
   455 and 885 nm).
3. Form continuous reflectance:
   `r(λ) = 0.45 + 0.025 × Σₖ sₖ bₖ(λ)`.
4. Assign each sample to one of eight synthetic sites uniformly at random.
   `site_effect_sd = 0`, so the site label has **no systematic spectral effect**
   in these runs.
5. Convolve `r(λ)` with the 18 AS7265x Gaussian responses (20 nm FWHM).
6. Apply a linear gain drift from −2 % to +2 % across the 18 bands when
   `gain_drift = 0.02`, add independent Gaussian band noise when
   `noise_sd > 0`, and clip to `[0, 1]`.
7. Generate targets from the same latent scores:

   | Target | Formula | Unit used by the run |
   |---|---|---|
   | `oc` | `2.20 + 0.45 s₀ + 0.15 s₁ + 0.10 s₂` | `synthetic_%_dry_weight` |
   | `clay` | `25.0 + 6.50 s₂ + 1.50 s₀ + 1.00 s₃` | `synthetic_%_dry_weight` |
   | `ph` | `6.50 + 0.45 s₁ + 0.20 s₃ + 0.15 s₀` | `synthetic_pH` |

   Both checked-in runs train the `oc` target only. `target_noise = 0.05` adds
   independent Gaussian noise to the target after the formula.

The `synthetic_%` and `synthetic_pH` unit strings are deliberate. They make it
impossible to mistake these targets for laboratory measurements.

### 2.2 Why the clean run is exact

Reflectance and target are both affine functions of the same four latent scores,
and the convolution is linear. A PLS model with four components can therefore
reconstruct the target to floating-point precision. The clean run's R² = 1.0 and
RMSE ≈ 2 × 10⁻¹⁵ are **construction artefacts**, not model skill.

## 3. Preprocessing

Both runs record exactly one preprocessing step:

```text
raw_18_band_reflectance
```

No Savitzky–Golay smoothing, SNV, MSC, scaling or outlier removal was used. The
preprocessor is fitted on the training split only when a fitted step (MSC) is
present; in these runs it is a pass-through.

The package supports `--sg-window`, `--sg-polyorder`, `--sg-deriv`, `--snv`,
`--msc`, `--scale` and `--remove-outliers`, but they were not enabled. Enabling
them changes the experiment and requires a new run directory; do not compare
their metrics to these baselines without recording the difference.

## 4. Model: PLSR by NIPALS

- Algorithm recorded in the manifest: `nipals_pls1`.
- One response variable per model (organic carbon).
- Predictors: 18 raw reflectance bands, mean-centred; no unit-variance scaling
  (`scale = false`).
- Components: 4 in both runs.
- Component selection: 5-fold cross-validation on the training partition,
  grouped by synthetic site, selecting the minimum mean RMSE
  (`selection_rule = min_mean_rmse`).
- The held-out partition is used once, for reporting, and never for component
  selection or preprocessing fit.

The NIPALS implementation is pure NumPy (`src/agrinex_soil/plsr.py`). It stores
the weight, loading and score matrices, coefficients, intercept, explained
variance and the CV curve in `model.npz` / `model.json`, with a SHA-256 of the
artifact.

## 5. Split and cross-validation

Both runs use `test_fraction = 0.25` and a **grouped** split by synthetic site,
seed 42.

| Quantity | Clean run | Noisy run |
|---|---|---|
| Training samples | 442 | 442 |
| Held-out samples | 158 | 158 |
| CV folds | 5 | 5 |
| CV max components | 4 | 10 |
| CV selected components | 4 | 4 |

The held-out sites are `SYNTH-SITE-04` (74 samples) and `SYNTH-SITE-05` (84
samples). All other sites are in training. Because `site_effect_sd = 0`, this
tests the grouped-split code path and prevents site leakage, but it does not
test transfer to a site with a different spectral offset.

### 5.1 Cross-validation curves

Clean run (`rmse_mean` by component 1…4):

```text
0.4073331318667896
0.36140330381223384
0.09263376086423186
2.505875538447049e-15
```

The fourth component is selected; its mean CV R² is 1.0.

Noisy run (`rmse_mean` by component 1…10):

```text
0.4133042335595728
0.36984742121821734
0.13832277484106897
0.11391086849145235
0.11401737987232327
0.11422671966266369
0.11446487827201832
0.11451509620075766
0.11437059122993234
0.11449843197715928
```

Component 4 has the lowest mean CV RMSE; component 5 is marginally worse. The
CV curve flattens after component 4, which is consistent with the four latent
dimensions of the generator.

## 6. Held-out metrics

### 6.1 Clean run

| Metric | Value |
|---|---|
| n | 158 |
| R² | 1.0 |
| RMSE | 2.165970642208937e-15 |
| MAE | 1.71803499696741e-15 |
| Bias (prediction − truth) | 7.940202644471057e-17 |
| RPD | `null` (undefined: RMSE is below the numerical floor) |
| Residual SD | 2.1713971760473417e-15 |
| Residual min / max | −5.773159728050814e-15 / 5.995204332975845e-15 |

Training metrics: n = 442, R² = 1.0, RMSE = 2.1705470089615753e-15,
MAE = 1.6821637094829577e-15, bias = 1.032356703893528e-16.

Model explained variance (18-band X): `[0.5008709878428532, 0.7882949395986559,
0.9601232942064896, 1.0]`. Explained variance in y: `[0.2728109240524317,
0.426924241568055, 0.9618619248696266, 1.0]`.

Held-out subgroup metrics:

| Site | n | R² | RMSE | Bias |
|---|---:|---:|---:|---:|
| `SYNTH-SITE-04` | 74 | 1.0 | 2.036217971142915e-15 | 1.950391800017167e-16 |
| `SYNTH-SITE-05` | 84 | 1.0 | 2.274151243283493e-15 | −2.2468799307890073e-17 |

### 6.2 Noisy run

| Metric | Value |
|---|---|
| n | 158 |
| R² | 0.9350029085116152 |
| RMSE | 0.12143182257893873 |
| MAE | 0.09735339969635004 |
| Bias (prediction − truth) | 0.0033264420136994684 |
| RPD | 3.9348823853162753 |
| Residual SD | 0.12177221939318346 |
| Residual min / max | −0.29456528464791587 / 0.29857375073994685 |

Training metrics: n = 442, R² = 0.9423006504859458,
RMSE = 0.11374896171301839, MAE = 0.09079723343355581,
bias = 1.6869361613987672e-15, RPD = 4.167795307975424.

Model explained variance (18-band X): `[0.4242477026614315, 0.6802926749671425,
0.8373246588689304, 0.8817583241568384]`. Explained variance in y:
`[0.24531352776113524, 0.3914355112512934, 0.9140769889354748,
0.9423006504859459]`.

Held-out subgroup metrics:

| Site | n | R² | RMSE | Bias | RPD |
|---|---:|---:|---:|---:|---:|
| `SYNTH-SITE-04` | 74 | 0.9115253672135499 | 0.13081533477915605 | 0.010282948838276632 | 3.3848937847070886 |
| `SYNTH-SITE-05` | 84 | 0.9506088194153758 | 0.11251890826893925 | −0.0028019092365232697 | 4.526639338185638 |

The two held-out sites differ, but both are drawn from the same generator and
the site label has no effect. The difference is sampling noise, not site
transfer.

## 7. Applicability-domain gate

Both runs fit a `mahalanobis` gate on the **training** raw 18-band reflectance:

| Quantity | Clean run | Noisy run |
|---|---|---|
| Threshold | 3.0160957051175274 | 5.343947122725369 |
| Training coverage | 0.9479638009049773 | 0.9479638009049773 |
| Range margin | 0.05 | 0.05 |
| Physical bounds | [0, 1] | [0, 1] |
| Held-out in-domain | 148 | 143 |
| Held-out out-of-domain | 10 | 15 |
| Held-out unknown | 0 | 0 |

The threshold is the empirical 95th percentile of the training Mahalanobis
distances (coverage 0.95), not a theoretical χ² cut-off. A sample is
out-of-domain if it exceeds the distance threshold, leaves the per-band training
range expanded by 5 % of each band's span, or falls outside physical reflectance
bounds.

The gate is an abstention mechanism, not a guarantee. Its coverage on real soil
populations is unknown until tested. A low observed training coverage
(0.94796 here, not exactly 0.95 because of discrete order statistics) is
recorded rather than rounded.

## 8. Reproducing the runs

From the repository root:

```bash
python -m pip install -e intelligence/soil-spectroscopy
```

### 8.1 Clean run

```bash
agrinex-soil train \
  --synthetic --target oc \
  --out build/soil-runs/clean \
  --n-samples 600 --n-sites 8 --seed 42 \
  --test-fraction 0.25 --cv 5 --max-components 10 \
  --domain-coverage 0.95 --domain-range-margin 0.05
```

### 8.2 Noisy run

```bash
agrinex-soil train \
  --synthetic --target oc \
  --out build/soil-runs/noisy \
  --n-samples 600 --n-sites 8 --seed 42 \
  --test-fraction 0.25 --cv 5 --max-components 10 \
  --domain-coverage 0.95 --domain-range-margin 0.05 \
  --noise-sd 0.01 --gain-drift 0.02 --target-noise 0.05
```

The `--max-components 10` value is the CLI default. The clean run's CV is
limited to 4 usable components by the numerical rank of the synthetic data;
the noisy run evaluates 10 but selects 4.

### 8.3 Re-evaluate and validate

```bash
agrinex-soil evaluate --model build/soil-runs/clean --synthetic \
  --out build/soil-runs/clean/reevaluation.json
agrinex-soil validate-manifest --manifest build/soil-runs/clean/manifest.json
```

The evaluate command reconstructs the saved data source, seed and holdout
indices from `model.json`; it refuses a changed dataset hash unless
`--allow-dataset-mismatch` is supplied for a deliberate transfer test.

### 8.4 Reproducibility notes

- The metrics above reproduce exactly with the commands shown (verified in this
  checkout on 2026-12-10).
- The `model.npz` artifact SHA-256 also reproduces:
  - clean: `e165804e205b8495698f6384634902f16dacc1750d3428f8ca93281c5c0ade5f`
  - noisy: `6ffd29ef19c3738b2fe96152ae70cd4b56ea0ab3395f1d1c8e374ff8d37d5b38`
- `manifest.json`, `model.json` and `evaluation.json` embed wall-clock
  timestamps (`created_at_utc`, dataset `created_at_utc`). Their bytes will
  differ between runs even when the metrics match. Pass `--created-at` to pin
  the model/manifest timestamp; `dataset_card.json` is always generated with
  the current time.
- The checked-in run directories are immutable evidence for this document. Use
  a new `--out` directory for experiments rather than overwriting them.

## 9. What the metrics prove — and what they do not

### They do prove

- The synthetic generator, Gaussian convolution and 18-band channel table are
  numerically consistent: the clean run recovers a known linear target to
  floating-point precision.
- The split is grouped by site: 442 training and 158 held-out samples, with no
  site shared across partitions.
- Preprocessing statistics and the domain gate are fitted on training data only;
  the held-out partition is not used for selection.
- NIPALS PLSR, grouped CV and component selection work on this data; the CV
  curve selects four components in both runs.
- The noisy path exercises additive band noise, linear gain drift and target
  noise, and produces a finite, degraded result rather than a fabricated perfect
  one.
- Manifest generation, schema validation, domain serialization and artifact
  hashing work (`manifest.json` validates against the protocol schema).

### They do not prove

- **Soil prediction performance.** No real soil spectrum was used. The clean
  R² = 1.0 is guaranteed by the generative model. The noisy R² = 0.935 is a
  property of synthetic noise, not of soil.
- **Field or device accuracy.** The simulation has no illumination geometry,
  sample moisture, packing density, temperature drift, stray light, detector
  non-linearity or LED ageing. The real AS7265x adds all of these.
- **Site transfer.** The synthetic site labels are random and
  `site_effect_sd = 0`; the grouped split tests the code path, not transfer to a
  new site with a different spectral offset.
- **That RPD 3.93 means “good soil model”.** RPD thresholds are application- and
  population-specific. A synthetic RPD is not a soil RPD.
- **That the domain gate is calibrated for real soils.** The threshold is a
  training-set quantile; its false-accept/false-reject behaviour on field
  spectra is unknown.
- **That 18 bands are sufficient for OC, clay or pH.** The experiment uses a
  convenient linear generator. It says nothing about the real, weak and
  indirect spectral signal of these properties.
- **That the model is safe to deploy.** The manifest itself says not to deploy
  a synthetic model and to replace it with OSSL/local calibration plus paired
  laboratory validation (gate G4).

## 10. Information loss: 18 broad bands vs a continuous OSSL spectrum

Let a continuous spectrum be a vector `x` with `m` wavelength samples (OSSL
exports commonly have hundreds to thousands). The AS7265x simulation computes

```text
y = W x
```

where `W` is an `18 × m` matrix of Gaussian response weights. Therefore:

- `rank(W) ≤ 18`. The output has at most 18 independent dimensions.
- If `m > 18`, the null space of `W` has dimension at least `m − 18`. Many
  different continuous spectra map to exactly the same 18-band vector.
- The transform is not invertible. A model trained on `y` cannot recover
  spectral information that was averaged away.

The filters are broad: 20 nm FWHM, with centres at 410, 435, 460, 485, 510, 535,
560, 585, 610, 645, 680, 705, 730, 760, 810, 860, 900 and 940 nm. Gaps are
25–35 nm up to 730 nm, then 30, 50, 50, 40 and 40 nm. Each Gaussian overlaps its
neighbours. A narrow absorption feature — narrower than the filter — is
attenuated and mixed with the surrounding continuum.

This has direct consequences for soil properties:

- **Clay** has diagnostic absorption features near 1400 and 2200 nm. Both are
  outside the 410–940 nm range. An 18-band clay model can only be a weak,
  indirect Screening proxy after local calibration; it is not a clay
  determination.
- **pH** has no direct Vis–NIR absorption. Any 18-band pH model is an indirect,
  site-specific correlation, not a physical measurement.
- **Organic carbon** has a weak, indirect Vis–NIR signal, strongly affected by
  soil type, moisture and mineralogy. The synthetic experiment cannot estimate
  its real predictability.
- **900 and 940 nm** sit at the weak end of the white-LED output and are often
  noise-limited. Their inclusion in the 18-band vector does not guarantee
  useful signal.

For these reasons the package never applies an OSSL model directly to device
bands. It convolves the continuous spectrum first, trains a new 18-band model,
and labels the result as an 18-band estimate. The convolution is a lossy
projection by construction; the loss is the scientific problem, not a software
detail.

## 11. What would make this a soil experiment

The next experiment must replace synthetic data with evidence:

1. Obtain a licensed OSSL/ICRAF subset and convolve it with the 18 responses
   (`--dataset`), recording licence, version and file hash.
2. Hold out by **dataset/site**, not by random sample, and report per-site
   errors and domain coverage.
3. Collect local soil samples, measure them with the actual device and pair them
   with an accredited laboratory reference method (dry combustion for OC,
   sedimentation/hydrometer for clay, electrode for pH).
4. Freeze the model manifest, then test on samples collected after the freeze.
5. Only after G4/G5 should any field claim be made.

Until then, the honest description of this package is: **a tested simulation
and pipeline for 18-band soil spectroscopy, with no validated soil model.**

## 12. Evidence files

| File | What it contains |
|---|---|
| `runs/synthetic-clean-oc/evaluation.json` | Split indices, CV curve, held-out/train metrics, subgroups, domain counts |
| `runs/synthetic-clean-oc/manifest.json` | Protocol manifest, metrics, domain summary, limitations, artifact hash |
| `runs/synthetic-clean-oc/model.json` | NIPALS model metadata, preprocessing state, split, domain state |
| `runs/synthetic-clean-oc/dataset_card.json` | Synthetic dataset provenance and warning |
| `runs/synthetic-noisy-oc/*` | Same for the degraded run |
| `src/agrinex_soil/simulate.py` | Exact generator and degradation model |
| `src/agrinex_soil/channels.py` | Channel centres, 20 nm FWHM, convolution and coverage check |
| `src/agrinex_soil/evaluate.py` | Grouped split, metrics, subgroups |
| `src/agrinex_soil/plsr.py` | NIPALS PLS1 and grouped CV |
| `src/agrinex_soil/domain.py` | Mahalanobis/range gate and abstention |
