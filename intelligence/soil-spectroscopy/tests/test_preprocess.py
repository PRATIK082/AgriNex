"""Preprocessing shape, correctness and state round-trip tests."""

from __future__ import annotations

import numpy as np
import pytest

from agrinex_soil.preprocess import (
    MSC,
    MahalanobisOutlierDetector,
    SpectralPreprocessor,
    filter_outliers,
    savgol_coefficients,
    savgol_filter,
    select_wavelength_range,
    snv,
)
from agrinex_soil.simulate import generate_synthetic


def test_savgol_known_five_point_quadratic_coefficients() -> None:
    coefficients = savgol_coefficients(5, 2)
    assert np.allclose(
        coefficients,
        np.array([-3.0, 12.0, 17.0, 12.0, -3.0]) / 35.0,
    )


def test_savgol_shapes_and_no_nan() -> None:
    rng = np.random.default_rng(3)
    values = rng.normal(size=(7, 41))
    for deriv in (0, 1, 2):
        filtered = savgol_filter(values, 11, 2, deriv=deriv)
        assert filtered.shape == values.shape
        assert np.isfinite(filtered).all()
    one_d = savgol_filter(values[0], 9, 3)
    assert one_d.shape == (41,)
    assert np.isfinite(one_d).all()


def test_savgol_derivative_of_polynomial_inside_edges() -> None:
    x = np.arange(31, dtype=float)
    values = 2.0 * x**2 + 3.0 * x - 1.0
    derivative = savgol_filter(values, 7, 2, deriv=1)
    expected = 4.0 * x + 3.0
    assert np.allclose(derivative[3:-3], expected[3:-3], atol=1e-9)


def test_snv_row_statistics_and_constant_rejection() -> None:
    values = np.column_stack(
        [np.linspace(0.1, 0.2, 10), np.linspace(0.5, 0.9, 10)]
    )
    normalised = snv(values)
    assert normalised.shape == values.shape
    assert np.allclose(normalised.mean(axis=1), 0.0, atol=1e-12)
    assert np.allclose(normalised.std(axis=1, ddof=1), 1.0, atol=1e-12)
    with pytest.raises(ValueError, match="constant"):
        snv(np.ones((2, 10)))


def test_msc_produces_finite_corrected_spectra() -> None:
    rng = np.random.default_rng(4)
    reference = np.linspace(0.25, 0.65, 18)
    train = reference + rng.normal(0, 0.004, size=(20, 18))
    test = reference * 1.15 + 0.03 + rng.normal(0, 0.004, size=(5, 18))
    msc = MSC().fit(train)
    corrected = msc.transform(test)
    assert corrected.shape == test.shape
    assert np.isfinite(corrected).all()
    # Corrected test mean should be closer to the training reference.
    assert np.mean(np.abs(corrected.mean(axis=0) - reference)) < np.mean(
        np.abs(test.mean(axis=0) - reference)
    )


def test_wavelength_selection() -> None:
    wavelengths = np.arange(350.0, 1001.0, 1.0)
    spectra = np.vstack([wavelengths, wavelengths * 2])
    selected_wl, selected = select_wavelength_range(
        wavelengths, spectra, 400.0, 500.0
    )
    assert selected.shape == (2, 101)
    assert selected_wl[0] == 400.0
    assert selected_wl[-1] == 500.0
    with pytest.raises(ValueError, match="no samples"):
        select_wavelength_range(wavelengths, spectra, 1200.0, 1300.0)


def test_mahalanobis_flags_far_out_sample() -> None:
    synthetic = generate_synthetic(150, seed=9, n_sites=4)
    detector = MahalanobisOutlierDetector(coverage=0.95).fit(synthetic.reflectance)
    flags = detector.predict(synthetic.reflectance)
    assert flags.dtype == bool
    assert flags.mean() <= 0.1
    far = np.full(18, 5.0)
    assert detector.predict(far.reshape(1, -1))[0]
    assert detector.summary()["method"] == "mahalanobis"


def test_outlier_filter_and_pipeline_state_roundtrip() -> None:
    synthetic = generate_synthetic(120, seed=10, n_sites=4)
    X = synthetic.reflectance
    y = synthetic.target("oc")
    X_kept, y_kept, keep = filter_outliers(X, y, coverage=0.95)
    assert X_kept.shape[0] == y_kept.size == int(keep.sum())
    assert X_kept.shape[1] == 18

    pipeline = SpectralPreprocessor(sg_window=7, sg_polyorder=2, msc=True)
    pipeline.fit(X_kept)
    transformed = pipeline.transform(X)
    restored = SpectralPreprocessor.from_state_dict(pipeline.state_dict())
    assert np.allclose(restored.transform(X), transformed)
    assert pipeline.steps() == ["sg_0_7_2", "msc"]
    assert np.isfinite(transformed).all()
