"""Channel response and convolution invariants."""

from __future__ import annotations

import numpy as np
import pytest

from agrinex_soil.channels import (
    CHANNEL_CENTERS_NM,
    CHANNEL_FWHM_NM,
    N_CHANNELS,
    channel_centers,
    convolve_spectrum,
    gaussian_response,
    nearest_channel_index,
    response_coverage,
    response_matrix,
)


def test_channel_table_matches_protocol() -> None:
    assert len(CHANNEL_CENTERS_NM) == N_CHANNELS == 18
    assert list(CHANNEL_CENTERS_NM) == [
        410,
        435,
        460,
        485,
        510,
        535,
        560,
        585,
        610,
        645,
        680,
        705,
        730,
        760,
        810,
        860,
        900,
        940,
    ]
    assert CHANNEL_FWHM_NM == (20.0,) * 18
    assert channel_centers().shape == (18,)


def test_flat_spectrum_convolves_to_flat_bands() -> None:
    wavelengths = np.arange(380.0, 1000.0 + 1e-9, 1.0)
    reflectance = np.full_like(wavelengths, 0.372)
    bands = convolve_spectrum(wavelengths, reflectance)
    assert bands.shape == (18,)
    assert np.allclose(bands, 0.372, atol=1e-12, rtol=0)
    assert np.isfinite(bands).all()


def test_gaussian_responses_sum_to_one_and_have_nominal_fwhm() -> None:
    wavelengths = np.arange(300.0, 1100.0 + 1e-9, 0.05)
    matrix = response_matrix(wavelengths)
    assert matrix.shape == (18, wavelengths.size)
    assert np.allclose(matrix.sum(axis=1), 1.0, atol=1e-10)

    # Peak is at the channel centre and the half-maximum width is ~20 nm.
    for index, centre in enumerate(CHANNEL_CENTERS_NM):
        row = matrix[index]
        assert abs(wavelengths[int(np.argmax(row))] - centre) <= 0.1
        half = row.max() / 2.0
        above = wavelengths[row >= half]
        width = float(above.max() - above.min())
        assert 19.5 <= width <= 20.5, (centre, width)


def test_gaussian_response_is_centred_and_symmetric() -> None:
    wavelengths = np.arange(350.0, 500.0 + 1e-9, 0.5)
    response = gaussian_response(wavelengths, 410.0, 20.0)
    peak_index = int(np.argmax(response))
    assert abs(wavelengths[peak_index] - 410.0) <= 0.5
    assert response[peak_index] == pytest.approx(1.0)
    left = response[peak_index - 20]
    right = response[peak_index + 20]
    assert left == pytest.approx(right, rel=1e-12)


def test_coverage_check_rejects_truncated_grid() -> None:
    wavelengths = np.arange(500.0, 800.0 + 1e-9, 1.0)
    reflectance = np.full_like(wavelengths, 0.3)
    with pytest.raises(ValueError, match="covers too little"):
        convolve_spectrum(wavelengths, reflectance)
    coverage = response_coverage(wavelengths)
    assert coverage.shape == (18,)
    assert coverage.min() < 0.999


def test_2d_convolution_and_validation() -> None:
    wavelengths = np.arange(380.0, 1000.0 + 1e-9, 2.0)
    reflectance = np.vstack(
        [
            np.full(wavelengths.size, 0.2),
            np.full(wavelengths.size, 0.6),
        ]
    )
    bands = convolve_spectrum(wavelengths, reflectance)
    assert bands.shape == (2, 18)
    assert np.allclose(bands[0], 0.2)
    assert np.allclose(bands[1], 0.6)

    with pytest.raises(ValueError, match="last dimension"):
        convolve_spectrum(wavelengths, reflectance[:, :-1])
    with pytest.raises(ValueError, match="NaN"):
        bad = reflectance.copy()
        bad[0, 0] = np.nan
        convolve_spectrum(wavelengths, bad)
    with pytest.raises(ValueError, match="strictly increasing"):
        convolve_spectrum(wavelengths[::-1], reflectance)


def test_nearest_channel_index() -> None:
    assert nearest_channel_index(411) == 0
    assert nearest_channel_index(940) == 17
    assert nearest_channel_index(650) == 9  # 645 is nearer than 680
    with pytest.raises(ValueError):
        nearest_channel_index(float("nan"))
