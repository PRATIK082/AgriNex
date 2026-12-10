"""AS7265x 18-channel spectral response model and band convolution.

The AS7265x is a *multispectral* sensor: 18 interference-filter channels with
approximately 20 nm full width at half maximum (FWHM), not a continuous
spectrometer.  This module models each channel as a Gaussian response function
and converts continuous reflectance spectra (for example OSSL Vis-NIR spectra)
into the 18 numbers the device can actually observe.

The resulting 18-band spectra are a lossy projection of the continuous
spectrum.  Any model trained on them is an 18-band model, not an OSSL
laboratory model.
"""

from __future__ import annotations

from dataclasses import dataclass
from math import erf, log, sqrt

import numpy as np

#: Channel centre wavelengths in nanometres, in ascending order.  These are the
#: values used by the AgriNex protocol (``protocol/schemas/scan.json``) and by
#: the firmware channel table.  Do not reorder.
CHANNEL_CENTERS_NM: tuple[int, ...] = (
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
)

#: Nominal FWHM of every channel in nanometres (datasheet: ~20 nm).
CHANNEL_FWHM_NM: tuple[float, ...] = (20.0,) * 18

N_CHANNELS = 18

#: Number of standard deviations used for the truncated response support.
_RESPONSE_SIGMAS = 4.0


def _sigma_from_fwhm(fwhm_nm: float) -> float:
    """Convert FWHM to the standard deviation of a Gaussian."""
    return fwhm_nm / (2.0 * sqrt(2.0 * log(2.0)))


@dataclass(frozen=True)
class Channel:
    """Description of one AS7265x channel."""

    index: int
    centre_nm: float
    fwhm_nm: float = 20.0

    @property
    def sigma_nm(self) -> float:
        """Gaussian standard deviation in nanometres."""
        return _sigma_from_fwhm(self.fwhm_nm)

    @property
    def support_nm(self) -> tuple[float, float]:
        """Nominal support used by the response model, in nanometres."""
        half = _RESPONSE_SIGMAS * self.sigma_nm
        return (self.centre_nm - half, self.centre_nm + half)

    def response(self, wavelengths_nm: np.ndarray) -> np.ndarray:
        """Unnormalised Gaussian response on the supplied wavelength grid."""
        wl = _as_wavelengths(wavelengths_nm)
        sigma = self.sigma_nm
        return np.exp(-0.5 * ((wl - self.centre_nm) / sigma) ** 2)

    def coverage(self, wavelengths_nm: np.ndarray) -> float:
        """Fraction of the Gaussian response enclosed by the wavelength grid."""
        wl = _as_wavelengths(wavelengths_nm)
        low, high = float(wl[0]), float(wl[-1])
        sigma = self.sigma_nm
        return 0.5 * (
            erf((high - self.centre_nm) / (sqrt(2.0) * sigma))
            - erf((low - self.centre_nm) / (sqrt(2.0) * sigma))
        )


#: Immutable channel table.
CHANNELS: tuple[Channel, ...] = tuple(
    Channel(index=i, centre_nm=float(c), fwhm_nm=float(f))
    for i, (c, f) in enumerate(zip(CHANNEL_CENTERS_NM, CHANNEL_FWHM_NM))
)


def _as_wavelengths(wavelengths_nm: np.ndarray) -> np.ndarray:
    """Validate and return a 1-D, finite, strictly increasing wavelength grid."""
    wl = np.asarray(wavelengths_nm, dtype=float)
    if wl.ndim != 1:
        raise ValueError("wavelengths must be a 1-D array")
    if wl.size < 2:
        raise ValueError("wavelengths must contain at least two samples")
    if not np.all(np.isfinite(wl)):
        raise ValueError("wavelengths contain NaN or infinity")
    if np.any(np.diff(wl) <= 0):
        raise ValueError("wavelengths must be strictly increasing")
    return wl


def gaussian_response(
    wavelengths_nm: np.ndarray,
    centre_nm: float,
    fwhm_nm: float = 20.0,
) -> np.ndarray:
    """Return an unnormalised Gaussian response for one channel.

    Parameters
    ----------
    wavelengths_nm:
        Strictly increasing wavelength grid in nanometres.
    centre_nm:
        Channel centre wavelength.
    fwhm_nm:
        Full width at half maximum in nanometres.
    """
    if fwhm_nm <= 0:
        raise ValueError("fwhm_nm must be positive")
    if not np.isfinite(centre_nm):
        raise ValueError("centre_nm must be finite")
    wl = _as_wavelengths(wavelengths_nm)
    sigma = _sigma_from_fwhm(float(fwhm_nm))
    return np.exp(-0.5 * ((wl - float(centre_nm)) / sigma) ** 2)


def response_matrix(
    wavelengths_nm: np.ndarray,
    *,
    channels: tuple[Channel, ...] = CHANNELS,
    normalize: bool = True,
) -> np.ndarray:
    """Return the response matrix with shape ``(n_channels, n_wavelengths)``.

    Each row is a Gaussian response.  With ``normalize=True`` every row sums to
    one on the supplied grid, which makes the convolution a weighted average.
    Normalising a truncated response silently changes the measurement, so
    :func:`convolve_spectrum` checks coverage separately before trusting the
    result.
    """
    wl = _as_wavelengths(wavelengths_nm)
    matrix = np.vstack([channel.response(wl) for channel in channels])
    if normalize:
        row_sums = matrix.sum(axis=1)
        if np.any(row_sums <= 0):
            raise ValueError(
                "wavelength grid does not overlap one or more channel responses"
            )
        matrix = matrix / row_sums[:, None]
    return matrix


def response_coverage(
    wavelengths_nm: np.ndarray,
    *,
    channels: tuple[Channel, ...] = CHANNELS,
) -> np.ndarray:
    """Return the fraction of each Gaussian response covered by the grid."""
    wl = _as_wavelengths(wavelengths_nm)
    return np.array([channel.coverage(wl) for channel in channels], dtype=float)


def convolve_spectrum(
    wavelengths_nm: np.ndarray,
    reflectance: np.ndarray,
    *,
    check_coverage: bool = True,
    coverage_tolerance: float = 0.999,
) -> np.ndarray:
    """Convolve continuous reflectance with the 18 AS7265x responses.

    Parameters
    ----------
    wavelengths_nm:
        Strictly increasing wavelength grid in nanometres.
    reflectance:
        Reflectance values (fractional, ideally 0-1).  May be shape ``(n,)``
        or ``(n_samples, n)``; the last axis is the wavelength axis.
    check_coverage:
        When true (default), raise if the grid does not cover at least
        ``coverage_tolerance`` of every Gaussian response.  A partially covered
        channel would otherwise appear valid while measuring a different
        spectral band.
    coverage_tolerance:
        Minimum enclosed response mass, in ``(0, 1]``.

    Returns
    -------
    numpy.ndarray
        Shape ``(18,)`` for 1-D input or ``(n_samples, 18)`` for 2-D input.
        Values are weighted averages of reflectance over each channel response.
    """
    wl = _as_wavelengths(wavelengths_nm)
    values = np.asarray(reflectance, dtype=float)
    if values.ndim not in (1, 2):
        raise ValueError("reflectance must be 1-D or 2-D (samples, wavelengths)")
    if values.shape[-1] != wl.size:
        raise ValueError(
            f"reflectance last dimension {values.shape[-1]} does not match "
            f"wavelength grid length {wl.size}"
        )
    if not np.all(np.isfinite(values)):
        raise ValueError(
            "reflectance contains NaN or infinity; impute or reject rows "
            "explicitly before convolution"
        )
    if check_coverage:
        coverage = response_coverage(wl)
        bad = np.flatnonzero(coverage < coverage_tolerance)
        if bad.size:
            details = ", ".join(
                f"{CHANNEL_CENTERS_NM[i]} nm ({coverage[i]:.4f})" for i in bad
            )
            raise ValueError(
                "wavelength grid covers too little of the channel response; "
                f"insufficient channels: {details}. Supply a grid covering at "
                "least ~376-974 nm (410 nm and 940 nm channels included)."
            )
    weights = response_matrix(wl, normalize=True)
    return np.asarray(values @ weights.T, dtype=float)


def channel_centers() -> np.ndarray:
    """Return the 18 channel centres as a float array (nm)."""
    return np.asarray(CHANNEL_CENTERS_NM, dtype=float)


def channel_fwhm() -> np.ndarray:
    """Return the 18 channel FWHM values as a float array (nm)."""
    return np.asarray(CHANNEL_FWHM_NM, dtype=float)


def nearest_channel_index(wavelength_nm: float) -> int:
    """Return the index of the channel nearest to ``wavelength_nm``."""
    if not np.isfinite(wavelength_nm):
        raise ValueError("wavelength_nm must be finite")
    return int(np.argmin(np.abs(channel_centers() - float(wavelength_nm))))


__all__ = [
    "CHANNEL_CENTERS_NM",
    "CHANNEL_FWHM_NM",
    "CHANNELS",
    "N_CHANNELS",
    "Channel",
    "channel_centers",
    "channel_fwhm",
    "convolve_spectrum",
    "gaussian_response",
    "nearest_channel_index",
    "response_coverage",
    "response_matrix",
]
