"""Sensor simulation and synthetic-data labelling tests."""

from __future__ import annotations

import numpy as np

from agrinex_soil.channels import CHANNEL_CENTERS_NM, convolve_spectrum
from agrinex_soil.simulate import (
    SYNTHETIC_TARGET_IDS,
    generate_synthetic,
    simulate_scan,
    synthetic_csv_rows,
)


def test_noise_free_simulation_matches_convolution() -> None:
    wavelengths = np.arange(380.0, 1000.0 + 1e-9, 2.0)
    reflectance = 0.4 + 0.05 * np.sin(wavelengths / 40.0)
    simulated = simulate_scan(wavelengths, reflectance)
    expected = convolve_spectrum(wavelengths, reflectance)
    assert np.allclose(simulated, expected)


def test_gain_drift_and_noise_are_deterministic() -> None:
    wavelengths = np.arange(380.0, 1000.0 + 1e-9, 2.0)
    reflectance = np.full(wavelengths.size, 0.4)
    drift = simulate_scan(wavelengths, reflectance, gain_drift=0.02)
    # Linear gain drift: first channel down, last channel up.
    assert drift[0] < 0.4
    assert drift[-1] > 0.4

    first = simulate_scan(
        wavelengths, reflectance, noise_sd=0.01, gain_drift=0.02, seed=5
    )
    second = simulate_scan(
        wavelengths, reflectance, noise_sd=0.01, gain_drift=0.02, seed=5
    )
    third = simulate_scan(
        wavelengths, reflectance, noise_sd=0.01, gain_drift=0.02, seed=6
    )
    assert np.array_equal(first, second)
    assert not np.array_equal(first, third)


def test_simulation_clipping_never_produces_negative_reflectance() -> None:
    wavelengths = np.arange(380.0, 1000.0 + 1e-9, 2.0)
    reflectance = np.full(wavelengths.size, 0.99)
    simulated = simulate_scan(
        wavelengths, reflectance, gain_drift=0.80, noise_sd=0.05, seed=8
    )
    assert simulated.min() >= 0.0
    assert simulated.max() <= 1.0


def test_synthetic_dataset_is_explicitly_labelled() -> None:
    dataset = generate_synthetic(48, seed=7, n_sites=4)
    assert dataset.reflectance.shape == (48, 18)
    assert np.array_equal(dataset.wavelengths_nm, np.asarray(CHANNEL_CENTERS_NM))
    assert dataset.metadata["synthetic"] is True
    assert "SYNTHETIC DATA" in dataset.metadata["warning"]
    assert dataset.metadata["licence"] == "LicenseRef-Synthetic-NotARealDataset"
    assert set(dataset.targets) == set(SYNTHETIC_TARGET_IDS)
    assert dataset.reflectance.min() >= 0.0
    assert dataset.reflectance.max() <= 1.0

    header, rows = synthetic_csv_rows(dataset)
    assert header[:4] == ["scan_id", "dataset", "group", "synthetic"]
    assert header[4:7] == list(SYNTHETIC_TARGET_IDS)
    assert len(rows) == 48
    assert len(rows[0]) == len(header)


def test_synthetic_targets_are_linear_in_the_generating_scores() -> None:
    dataset = generate_synthetic(100, seed=19, n_sites=3)
    # An ordinary least-squares fit on latent scores must reproduce the target
    # almost exactly: this is the known-linear-target property.
    for name, target in dataset.targets.items():
        design = np.column_stack(
            [np.ones(dataset.latent_scores.shape[0]), dataset.latent_scores]
        )
        coefficients, *_ = np.linalg.lstsq(design, target, rcond=None)
        residual = target - design @ coefficients
        assert np.max(np.abs(residual)) < 1e-9, name
