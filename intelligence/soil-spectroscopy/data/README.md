# Spectral Data (not bundled)

This package never ships third-party soil spectra. Calibration data must be
downloaded from the provider and kept outside Git (see the root `.gitignore`:
`private-datasets/`, `local-data/`).

## Open Soil Spectral Library (OSSL)

- Project: Soil Spectroscopy for Global Good
- Manual: https://github.com/soilspectroscopy/ossl-manual
- Models: https://github.com/soilspectroscopy/ossl-models
- Paper: https://doi.org/10.1371/journal.pone.0296545
- Archive: https://doi.org/10.5281/zenodo.5759693

Check the licence and citation terms for the exact OSSL release you use. Do not
commit the archive or derived row-level data unless the licence allows it.

## Expected input

`agrinex_soil.ossl` accepts CSV exports with:

- one or more spectral columns whose names contain a wavelength in nm
  (for example `scan_vis_nir_350`, `wavelength_410`);
- a target column such as `oc` (organic carbon) in a documented unit;
- optional site/group columns used for grouped train/test splits.

The loader records dataset name, licence, version and URL in the dataset card
and model manifest. If a column mapping is ambiguous the CLI must fail rather
than guess.

## Simulation path

Because the AS7265x has 18 broad bands, continuous OSSL spectra are convolved
with the channel response functions before training:

```bash
python -m agrinex_soil simulate --dataset path/to/ossl.csv --target oc \
  --output runs/ossl-18band
python -m agrinex_soil train --dataset runs/ossl-18band/dataset.npz \
  --target oc --output runs/ossl-18band
```

The resulting metrics describe the 18-band reduction, not the full OSSL model.
