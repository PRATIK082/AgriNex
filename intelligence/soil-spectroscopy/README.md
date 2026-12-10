# AgriNex Soil Spectroscopy (18-band AS7265x)

Python research tooling for the AS7265x 18-channel (410–940 nm) soil analyser.
The package connects three things that are easy to confuse:

1. **continuous soil spectra** (for example OSSL/ICRAF Vis–NIR exports),
2. **what the AS7265x can actually observe** (18 broad bands, ~20 nm FWHM), and
3. **a model that is honest about its evidence** (held-out metrics, applicability
   domain, manifest and limitations).

It does **not** contain a validated soil model and it does **not** ship OSSL data.
The checked-in runs are synthetic pipeline tests; see
[`docs/EXPERIMENT.md`](docs/EXPERIMENT.md) for the exact experiment and its
limits.

## What the package does

- Models the 18 AS7265x channel responses as Gaussians (20 nm FWHM by default)
  and convolves continuous spectra onto them.
- Generates clearly labelled synthetic 18-band data with known linear targets
  for deterministic code tests.
- Loads OSSL/ICRAF CSV exports with mandatory licence/version provenance,
  explicit target units/bases, hashing and transparent missing-row handling.
- Implements leakage-safe preprocessing: Savitzky–Golay, SNV, MSC and
  Mahalanobis outlier flags, all fitted on training data only where needed.
- Implements PLS1 regression with the NIPALS algorithm in pure NumPy, including
  grouped or random cross-validation for component selection.
- Evaluates on a held-out split with R², RMSE, MAE, bias, RPD, residual
  summaries and per-site subgroup metrics.
- Enforces an applicability domain (Mahalanobis distance plus per-band training
  range and physical bounds) and returns `in_domain`, `out_of_domain` or
  `unknown`; anything other than `in_domain` must abstain.
- Emits and validates `model-manifest.json` against the frozen protocol schema,
  with SHA-256 artifact verification and a portable export bundle.

## Installation

Requires Python 3.12 or newer.

```bash
cd intelligence/soil-spectroscopy
python -m pip install -e .
```

For the test suite:

```bash
python -m pip install -e ".[test]"
python -m pytest -q
```

`pandas` is optional and is not used by the loader; the runtime dependencies are
`numpy` and `jsonschema`.

## CLI

The console script is `agrinex-soil`; `python -m agrinex_soil` is equivalent.

### `simulate` — write labelled synthetic data

```bash
agrinex-soil simulate --out build/synthetic --n-samples 600 --n-sites 8 --seed 42
```

Writes `synthetic_bands.csv` (18 band columns, three synthetic targets and
provenance columns) and `synthetic_metadata.json`. The metadata and CSV say
`SYNTHETIC`; never present these files as soil measurements.

Optional degradation flags: `--noise-sd`, `--gain-drift`, `--target-noise`.
`--force` allows writing into a non-empty output directory.

### `train` — train and evaluate a PLSR model

Synthetic data (pipeline validation only):

```bash
agrinex-soil train --synthetic --target oc --out build/runs/synthetic-oc
```

OSSL/ICRAF data (the flag is `--dataset`, not `--spectra`):

```bash
agrinex-soil train \
  --dataset /path/to/licensed_ossl_export.csv \
  --licence "OSSL licence identifier" \
  --dataset-version "dataset version/DOI" \
  --source-url "https://example.org/dataset" \
  --target oc \
  --target-column "oc_perc" \
  --target-unit "%" \
  --target-basis "dry_weight" \
  --target-reference-method "dry combustion" \
  --out build/runs/ossl-oc
```

`--licence` and `--dataset-version` are mandatory for a real dataset. Use
`--target-column`, `--target-unit`, `--target-basis` and
`--target-reference-method` when the column name or basis is not one of the
known conventions. A bare `pH` column is always rejected without an explicit
basis (water vs CaCl₂).

Training options include `--test-fraction` (default 0.25), `--cv` (default 5),
`--max-components` (default 10), `--sg-window`, `--sg-polyorder`, `--sg-deriv`,
`--snv`, `--msc`, `--scale`, `--remove-outliers`, `--domain-coverage` (default
0.95), `--domain-range-margin` (default 0.05), `--model-id`, `--model-version`,
`--created-at` and `--force`.

The command writes:

| File | Contents |
|---|---|
| `model.npz` | NIPALS/PLS1 coefficient artifact |
| `model.json` | Model metadata, preprocessing state, split, domain state and artifact SHA-256 |
| `manifest.json` | Protocol-compliant model manifest |
| `evaluation.json` | Held-out metrics, CV curve, subgroup metrics and domain counts |
| `dataset_card.json` | Dataset provenance and warning/limitations |

### `evaluate` — re-evaluate a saved model

```bash
agrinex-soil evaluate --model build/runs/ossl-oc --dataset /path/to/same.csv \
  --licence "OSSL licence identifier" --dataset-version "dataset version/DOI" \
  --out build/runs/ossl-oc/reevaluation.json
```

For a synthetic model:

```bash
agrinex-soil evaluate --model build/runs/synthetic-oc --synthetic
```

The command reconstructs the saved data source and seed, reuses the saved
holdout indices, and refuses a dataset whose file hash or row count changed
unless `--allow-dataset-mismatch` is supplied for a deliberate transfer test.
`--resplit` creates a new split and writes a clearly different evaluation.

### `export` — hash-verified portable bundle

```bash
agrinex-soil export --run build/runs/ossl-oc --out build/exports/ossl-oc
```

Copies the manifest, model artifact and optional metadata/evaluation/dataset
card, verifies every hash and writes `export-manifest.json`. Training data is
never copied.

### `validate-manifest` — check the frozen contract

```bash
agrinex-soil validate-manifest --manifest build/runs/ossl-oc/manifest.json
```

The schema is `protocol/schemas/model-manifest.json`. When the package is
installed outside a source checkout, set `AGRINEX_MODEL_MANIFEST_SCHEMA` to the
schema path or pass `--schema`.

## Library usage

### Convolve a continuous spectrum onto the 18 bands

```python
import numpy as np
from agrinex_soil.channels import CHANNEL_CENTERS_NM, convolve_spectrum

wavelengths = np.arange(380.0, 1000.0 + 1e-9, 5.0)  # nm
reflectance = np.asarray(soil_spectrum, dtype=float)  # (n_wavelengths,)

bands = convolve_spectrum(wavelengths, reflectance)
assert bands.shape == (18,)
```

The grid must cover at least 99.9 % of every Gaussian response (roughly
376–974 nm for the 410 nm and 940 nm channels). A partially covered channel
raises rather than silently measuring a different band. `CHANNEL_CENTERS_NM`
and `CHANNEL_FWHM_NM` are the frozen channel table used by the protocol and
manifests.

### Train and evaluate leakage-safely

```python
from agrinex_soil.channels import CHANNEL_CENTERS_NM
from agrinex_soil.evaluate import train_test_evaluate

result = train_test_evaluate(
    X,                      # raw 18-band reflectance, shape (n_samples, 18)
    y,                      # one target, shape (n_samples,)
    groups=sites,           # site/dataset IDs for a grouped split
    wavelengths_nm=CHANNEL_CENTERS_NM,
    test_fraction=0.25,
    cv=5,
    max_components=10,
)
print(result.metrics.to_dict())
print(result.domain_gate.summary())
```

`train_test_evaluate` splits by group first, fits preprocessing/outlier/domain
statistics on the training partition only, fits PLSR and selects components by
grouped CV on that partition, and touches the held-out partition once.

### Fit PLSR directly

```python
from agrinex_soil.plsr import PLSRModel

model = PLSRModel(n_components=4).fit(X_train_processed, y_train)
prediction = model.predict(X_new_processed)
model.save("build/model.npz", extra_metadata={"note": "example"})
```

The model stores mean-centring and optional scaling; it does not preprocess raw
reflectance for you. Apply the same `SpectralPreprocessor` state that was used
during training.

### Check the applicability domain

```python
from agrinex_soil.channels import CHANNEL_CENTERS_NM
from agrinex_soil.domain import DomainGate

gate = DomainGate(coverage=0.95, range_margin=0.05).fit(
    X_train_raw, wavelengths_nm=CHANNEL_CENTERS_NM
)
result = gate.check(X_new_raw[0])
if result.abstain:
    print(result.status, result.reasons)
```

The gate combines a Mahalanobis distance with a per-band training range and an
optional physical reflectance bound. `unknown` is reserved for malformed,
missing or non-finite input and is never converted into a prediction.

## Data governance

- **No OSSL/ICRAF data is bundled.** The user supplies licensed spectra with
  `--dataset`. The package never downloads data and never redistributes it.
- **Licence and version are mandatory.** `--licence` and `--dataset-version`
  are required for a real dataset; an optional `--source-url` is recorded.
- **Every load is hashed.** The loader records the file SHA-256, source name,
  spectral unit/range, rows read/loaded/dropped and generated-ID warnings in
  `dataset_card.json` and the manifest.
- **Units are never guessed.** Targets must resolve to an explicit unit and
  basis. Bare `pH` is ambiguous and is rejected without `--target-unit` /
  `--target-basis` or an explicit `pH_H2O`/`pH_CaCl2` mapping.
- **Missing values are visible.** Rows with missing targets or spectra are
  dropped and counted by default; `strict` loading raises instead. Spectra
  outside the plausibility bounds are rejected (or warned about when strictness
  is disabled) rather than repaired.
- **Synthetic data is labelled.** The generator uses
  `LicenseRef-Synthetic-NotARealDataset` and a warning in every exported file.
  Never ship a synthetic model or quote its metrics as soil accuracy.
- **Training data is not exported.** `export` copies the manifest, coefficients,
  model metadata, evaluation and dataset card only.
- **Manifests carry provenance.** Dataset name, licence, version, simulation
  description, split type, metrics, domain threshold, limitations and artifact
  SHA-256 are validated against the protocol schema.

Before using a dataset, check its OSSL/ICRAF licence terms and citation
requirements. The repository's Apache-2.0 licence does not relicense data.

## Why 18 broad bands, not a continuous spectrum

The AS7265x is a **multispectral** sensor: 18 interference-filter channels with
approximately 20 nm FWHM, spaced from 410 to 940 nm. It is not a
spectrometer. A continuous OSSL spectrum can have hundreds or thousands of
wavelength samples; projecting it onto 18 Gaussian responses is a weighted
average and is **many-to-one**.

Consequences:

- The projection has at most 18 independent dimensions. Two different
  continuous spectra can produce the same 18-band vector.
- Narrow absorption features are blurred by the ~20 nm filters. Diagnostic
  clay features near 1400 and 2200 nm are outside the 410–940 nm range; the
  model cannot see them.
- A model trained on convolved OSSL spectra is an **18-band model**, not an
  OSSL laboratory model. Applying an OSSL model directly to device bands would
  be scientifically invalid.
- The Gaussian response is an approximation. Measured filter responses differ;
  that difference belongs in the model uncertainty and must be documented in
  the manifest.
- 900 and 940 nm are at the weak end of the white-LED output and are often
  noise-limited on the real device.

`convolve_spectrum` checks response coverage so a truncated OSSL grid cannot
silently turn a broad channel into a narrow one. The function does not
interpolate missing bands and does not fabricate reflectance.

## Package layout

| Path | Purpose |
|---|---|
| `src/agrinex_soil/channels.py` | 18-centre channel table, Gaussian response, coverage and convolution |
| `src/agrinex_soil/simulate.py` | Continuous-to-18-band simulation and labelled synthetic generator |
| `src/agrinex_soil/ossl.py` | Conservative OSSL/ICRAF CSV loader and provenance |
| `src/agrinex_soil/preprocess.py` | Savitzky–Golay, SNV, MSC, Mahalanobis outlier detection |
| `src/agrinex_soil/plsr.py` | NIPALS PLS1, grouped/random CV, artifact save/load and SHA-256 |
| `src/agrinex_soil/evaluate.py` | Grouped holdout, metrics, subgroups and permutation test |
| `src/agrinex_soil/domain.py` | Applicability-domain gate and abstention states |
| `src/agrinex_soil/manifest.py` | Protocol manifest build/validate and artifact verification |
| `src/agrinex_soil/cli.py` | `simulate`, `train`, `evaluate`, `export`, `validate-manifest` |
| `tests/` | 51 host tests, including leakage and domain checks |
| `runs/` | Two checked-in synthetic baseline runs (see `docs/EXPERIMENT.md`) |

## Tests

```bash
python -m pytest -q
```

The suite covers convolution identity/coverage, synthetic determinism, OSSL
loading and provenance failures, preprocessing correctness, PLSR on synthetic
linear data, grouped CV, leakage prevention, domain abstention, manifest schema
validation and the CLI round trip. The checked-in test suite passed on
2026-12-10 (51 tests); this is host Python evidence only.

## Limitations

- **No field validation.** There is no paired laboratory dataset and no device
  measurement in this package. The checked-in runs use synthetic data.
- **Synthetic metrics are not soil metrics.** The clean run reaches R² = 1.0 by
  construction (targets and reflectance are affine functions of the same latent
  scores). The noisy run's R² ≈ 0.935 is still synthetic. Neither number
  predicts field performance.
- **No local calibration.** OSSL-derived models need local samples and a
  reference laboratory before they can be used for decisions.
- **Broad bands only.** 18 channels cannot resolve mineralogy, and cannot
  measure N/P/K, exchangeable cations, trace metals or microbial properties.
- **Linear PLSR only.** One target per model; no non-linear or multi-target
  model is implemented.
- **Domain gate is empirical.** The threshold is a training-set quantile, not a
  theoretical guarantee. Out-of-domain behaviour must be checked on real
  samples.
- **OSSL convolution is not a device simulation.** It excludes illumination
  geometry, sample moisture, packing, temperature, stray light, detector
  non-linearity and drift.
- **No hardware.** This package does not talk to the AS7265x and cannot verify
  the firmware channel mapping or scan timing.

For the experiment protocol, exact commands and the information-loss argument,
see [`docs/EXPERIMENT.md`](docs/EXPERIMENT.md). For the product contract, see
[`../../specs/001-as7265x-soil-analyzer/spec.md`](../../specs/001-as7265x-soil-analyzer/spec.md)
and [`../../protocol/README.md`](../../protocol/README.md).
