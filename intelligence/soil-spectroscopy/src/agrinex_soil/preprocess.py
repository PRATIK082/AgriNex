"""Leakage-safe spectral preprocessing for 18-band data.

Everything that learns from data (MSC reference statistics, Mahalanobis centre
and covariance, outlier thresholds) is fitted on training samples only.  SNV
and Savitzky-Golay are row-local or fixed-coefficient transforms and therefore
do not need fitting.

The Savitzky-Golay implementation is numpy-only and is tested against the
classic five-point quadratic coefficients.
"""

from __future__ import annotations

from dataclasses import dataclass
from math import factorial
from typing import Any, Iterable, Mapping

import numpy as np


def _validate_matrix(values: np.ndarray, *, name: str = "X") -> np.ndarray:
    array = np.asarray(values, dtype=float)
    if array.ndim != 2:
        raise ValueError(f"{name} must be 2-D (n_samples, n_features)")
    if array.shape[0] < 1 or array.shape[1] < 1:
        raise ValueError(f"{name} must not be empty")
    if not np.all(np.isfinite(array)):
        raise ValueError(f"{name} contains NaN or infinity")
    return array


def _validate_vector(values: np.ndarray, *, name: str) -> np.ndarray:
    array = np.asarray(values, dtype=float)
    if array.ndim != 1:
        raise ValueError(f"{name} must be 1-D")
    if array.size < 1:
        raise ValueError(f"{name} must not be empty")
    if not np.all(np.isfinite(array)):
        raise ValueError(f"{name} contains NaN or infinity")
    return array


def savgol_coefficients(
    window_length: int,
    polyorder: int,
    *,
    deriv: int = 0,
    delta: float = 1.0,
) -> np.ndarray:
    """Return Savitzky-Golay convolution coefficients for the centre point.

    The returned vector is applied by dot product to a window of samples in
    acquisition order (oldest first).  ``deriv`` is the derivative order and
    ``delta`` the spacing between samples in the desired units.
    """
    if int(window_length) != window_length or window_length < 1:
        raise ValueError("window_length must be a positive integer")
    window_length = int(window_length)
    if window_length % 2 != 1:
        raise ValueError("window_length must be odd")
    if int(polyorder) != polyorder or polyorder < 0:
        raise ValueError("polyorder must be a non-negative integer")
    polyorder = int(polyorder)
    if polyorder >= window_length:
        raise ValueError("polyorder must be smaller than window_length")
    if int(deriv) != deriv or deriv < 0:
        raise ValueError("deriv must be a non-negative integer")
    deriv = int(deriv)
    if deriv > polyorder:
        raise ValueError("deriv must be <= polyorder")
    if not np.isfinite(delta) or delta <= 0:
        raise ValueError("delta must be finite and > 0")

    half = window_length // 2
    x = np.arange(-half, half + 1, dtype=float)
    design = np.vander(x, polyorder + 1, increasing=True)
    pinv = np.linalg.pinv(design)
    coefficients = pinv[deriv] * factorial(deriv) / (float(delta) ** deriv)
    return np.asarray(coefficients, dtype=float)


def _derivative_eval_weights(
    polyorder: int,
    deriv: int,
    x0: float,
    delta: float,
) -> np.ndarray:
    """Weights that turn fitted polynomial coefficients into a derivative."""
    weights = np.zeros(polyorder + 1, dtype=float)
    for k in range(deriv, polyorder + 1):
        falling = factorial(k) / factorial(k - deriv)
        weights[k] = falling * (x0 ** (k - deriv)) / (delta ** deriv)
    return weights


def _savgol_1d(
    values: np.ndarray,
    window_length: int,
    polyorder: int,
    deriv: int,
    delta: float,
) -> np.ndarray:
    n = values.size
    if window_length > n:
        raise ValueError(
            f"window_length ({window_length}) cannot exceed the signal length ({n})"
        )
    half = window_length // 2
    out = np.zeros(n, dtype=float)
    coefficients = savgol_coefficients(
        window_length, polyorder, deriv=deriv, delta=delta
    )

    # Interior: fixed convolution coefficients.
    for j, weight in enumerate(coefficients):
        out[half : n - half] += weight * values[j : j + n - window_length + 1]

    # Edges: fit the nearest full window and evaluate the derivative at the
    # actual edge position.  This is more faithful than replicating edge values.
    x_local = np.arange(window_length, dtype=float)
    design = np.vander(x_local, polyorder + 1, increasing=True)
    pinv = np.linalg.pinv(design)
    for i in range(half):
        fitted = pinv @ values[:window_length]
        out[i] = float(fitted @ _derivative_eval_weights(polyorder, deriv, float(i), delta))
    for i in range(n - half, n):
        fitted = pinv @ values[n - window_length :]
        x0 = float(i - (n - window_length))
        out[i] = float(fitted @ _derivative_eval_weights(polyorder, deriv, x0, delta))
    return out


def savgol_filter(
    values: np.ndarray,
    window_length: int = 11,
    polyorder: int = 2,
    *,
    deriv: int = 0,
    delta: float = 1.0,
    axis: int = -1,
) -> np.ndarray:
    """Savitzky-Golay smoothing or derivative, implemented with numpy only.

    The last axis is filtered by default.  For 2-D input the result has the same
    shape; no NaN is introduced at the edges.
    """
    array = np.asarray(values, dtype=float)
    if array.ndim < 1:
        raise ValueError("values must have at least one dimension")
    if not np.all(np.isfinite(array)):
        raise ValueError("values contains NaN or infinity")
    if array.shape[axis] < 1:
        raise ValueError("filtered axis is empty")
    moved = np.moveaxis(array, axis, -1)
    flat = moved.reshape(-1, moved.shape[-1])
    filtered = np.vstack(
        [
            _savgol_1d(
                row,
                int(window_length),
                int(polyorder),
                int(deriv),
                float(delta),
            )
            for row in flat
        ]
    )
    return np.moveaxis(filtered.reshape(moved.shape), -1, axis)


def snv(values: np.ndarray, *, axis: int = -1, ddof: int = 1) -> np.ndarray:
    """Standard normal variate transform (row-wise centring and scaling)."""
    array = np.asarray(values, dtype=float)
    if array.ndim < 1:
        raise ValueError("values must have at least one dimension")
    if not np.all(np.isfinite(array)):
        raise ValueError("values contains NaN or infinity")
    if array.shape[axis] < 2:
        raise ValueError("SNV needs at least two features per spectrum")
    mean = np.mean(array, axis=axis, keepdims=True)
    std = np.std(array, axis=axis, ddof=ddof, keepdims=True)
    if np.any(std <= 0):
        raise ValueError("SNV cannot scale a constant spectrum (zero variance)")
    return (array - mean) / std


class MSC:
    """Multiplicative scatter correction fitted on training spectra only.

    Each spectrum is regressed on the training mean spectrum.  A non-positive
    slope is mathematically valid for unusual or derivative spectra, so it is
    retained by default; set ``require_positive_slope=True`` when raw
    reflectance physically requires a positive multiplicative term.
    """

    def __init__(self, *, require_positive_slope: bool = False) -> None:
        self.require_positive_slope = bool(require_positive_slope)
        self.reference_: np.ndarray | None = None
        self.n_features_in_: int | None = None

    def fit(self, X: np.ndarray) -> "MSC":
        matrix = _validate_matrix(X)
        self.reference_ = np.mean(matrix, axis=0)
        self.n_features_in_ = matrix.shape[1]
        return self

    def transform(self, X: np.ndarray) -> np.ndarray:
        if self.reference_ is None or self.n_features_in_ is None:
            raise RuntimeError("MSC must be fitted before transform")
        matrix = _validate_matrix(X)
        if matrix.shape[1] != self.n_features_in_:
            raise ValueError(
                f"X has {matrix.shape[1]} features; MSC was fitted on "
                f"{self.n_features_in_}"
            )
        design = np.column_stack(
            [np.ones(self.n_features_in_, dtype=float), self.reference_]
        )
        coefficients, *_ = np.linalg.lstsq(design, matrix.T, rcond=None)
        intercept = coefficients[0]
        slope = coefficients[1]
        if not np.all(np.isfinite(slope)) or np.any(np.abs(slope) < 1e-12):
            raise ValueError("MSC regression produced a zero or non-finite slope")
        if self.require_positive_slope and np.any(slope <= 0):
            raise ValueError("MSC regression produced a non-positive slope")
        return (matrix - intercept[:, None]) / slope[:, None]

    def fit_transform(self, X: np.ndarray) -> np.ndarray:
        return self.fit(X).transform(X)


class MahalanobisOutlierDetector:
    """Mahalanobis distance outlier flagger fitted on training data.

    The default threshold is the empirical ``coverage`` quantile of the
    training distances.  This is transparent about its in-sample calibration;
    it is not a theoretical chi-square cutoff.
    """

    def __init__(
        self,
        *,
        threshold: float | None = None,
        coverage: float = 0.975,
        shrinkage: float = 1e-6,
    ) -> None:
        if threshold is not None and (not np.isfinite(threshold) or threshold <= 0):
            raise ValueError("threshold must be finite and > 0")
        if not 0.0 < coverage < 1.0:
            raise ValueError("coverage must be in (0, 1)")
        if shrinkage < 0 or not np.isfinite(shrinkage):
            raise ValueError("shrinkage must be finite and >= 0")
        self.user_threshold = threshold
        self.coverage = float(coverage)
        self.shrinkage = float(shrinkage)
        self.mean_: np.ndarray | None = None
        self.inv_cov_: np.ndarray | None = None
        self.threshold_: float | None = None
        self.coverage_train_: float | None = None
        self.n_features_in_: int | None = None

    def fit(self, X: np.ndarray) -> "MahalanobisOutlierDetector":
        matrix = _validate_matrix(X)
        n_samples, n_features = matrix.shape
        if n_samples < 2:
            raise ValueError("Mahalanobis fitting needs at least two samples")
        self.mean_ = np.mean(matrix, axis=0)
        self.n_features_in_ = n_features
        covariance = np.atleast_2d(np.cov(matrix, rowvar=False, ddof=1))
        scale = max(float(np.trace(covariance)) / n_features, 1e-12)
        covariance = covariance + self.shrinkage * scale * np.eye(n_features)
        self.inv_cov_ = np.linalg.pinv(covariance)
        distances = self.distances(matrix)
        if self.user_threshold is None:
            self.threshold_ = float(np.quantile(distances, self.coverage))
        else:
            self.threshold_ = float(self.user_threshold)
        self.coverage_train_ = float(np.mean(distances <= self.threshold_))
        return self

    def distances(self, X: np.ndarray) -> np.ndarray:
        if self.mean_ is None or self.inv_cov_ is None:
            raise RuntimeError("detector must be fitted before distances")
        matrix = _validate_matrix(X)
        if matrix.shape[1] != self.n_features_in_:
            raise ValueError(
                f"X has {matrix.shape[1]} features; detector was fitted on "
                f"{self.n_features_in_}"
            )
        centred = matrix - self.mean_
        squared = np.einsum("ij,jk,ik->i", centred, self.inv_cov_, centred)
        return np.sqrt(np.maximum(squared, 0.0))

    def predict(self, X: np.ndarray) -> np.ndarray:
        """Return a boolean mask where ``True`` means outlier."""
        if self.threshold_ is None:
            raise RuntimeError("detector must be fitted before predict")
        return self.distances(X) > self.threshold_

    def fit_predict(self, X: np.ndarray) -> np.ndarray:
        return self.fit(X).predict(X)

    def summary(self) -> dict[str, Any]:
        if self.mean_ is None:
            raise RuntimeError("detector must be fitted before summary")
        return {
            "method": "mahalanobis",
            "threshold": float(self.threshold_),
            "coverage_train": float(self.coverage_train_),
            "n_features": int(self.n_features_in_),
            "shrinkage": float(self.shrinkage),
        }


def select_wavelength_range(
    wavelengths_nm: np.ndarray,
    reflectance: np.ndarray,
    min_nm: float,
    max_nm: float,
    *,
    inclusive: bool = True,
) -> tuple[np.ndarray, np.ndarray]:
    """Select a wavelength interval from a continuous spectrum.

    Parameters
    ----------
    wavelengths_nm:
        Strictly increasing wavelength grid.
    reflectance:
        1-D spectrum or 2-D ``(n_samples, n_wavelengths)`` matrix.
    min_nm, max_nm:
        Interval bounds.  At least one wavelength must remain.
    inclusive:
        Whether bounds are inclusive.
    """
    wl = np.asarray(wavelengths_nm, dtype=float)
    if wl.ndim != 1 or wl.size < 2 or np.any(np.diff(wl) <= 0):
        raise ValueError("wavelengths_nm must be a strictly increasing 1-D grid")
    values = np.asarray(reflectance, dtype=float)
    if values.ndim not in (1, 2) or values.shape[-1] != wl.size:
        raise ValueError("reflectance must match the wavelength grid on its last axis")
    if not np.isfinite(min_nm) or not np.isfinite(max_nm) or min_nm >= max_nm:
        raise ValueError("min_nm must be finite and smaller than max_nm")
    if inclusive:
        mask = (wl >= float(min_nm)) & (wl <= float(max_nm))
    else:
        mask = (wl > float(min_nm)) & (wl < float(max_nm))
    if not np.any(mask):
        raise ValueError("wavelength range selects no samples")
    return wl[mask], values[..., mask]


@dataclass
class SpectralPreprocessor:
    """Small fixed-order preprocessing pipeline.

    Order is: Savitzky-Golay (if configured), then MSC *or* SNV (at most one).
    MSC statistics are learned in :meth:`fit`; call ``fit`` on the training
    partition only.  SNV and Savitzky-Golay are deterministic per spectrum.
    """

    sg_window: int | None = None
    sg_polyorder: int = 2
    sg_deriv: int = 0
    snv: bool = False
    msc: bool = False

    def __post_init__(self) -> None:
        if self.sg_window is not None:
            # Trigger validation early.
            savgol_coefficients(
                self.sg_window, self.sg_polyorder, deriv=self.sg_deriv
            )
        if self.snv and self.msc:
            raise ValueError("choose either SNV or MSC, not both")
        self.msc_: MSC | None = None
        self.n_features_in_: int | None = None

    def fit(self, X: np.ndarray) -> "SpectralPreprocessor":
        matrix = _validate_matrix(X)
        self.n_features_in_ = matrix.shape[1]
        self.msc_ = MSC().fit(matrix) if self.msc else None
        return self

    def transform(self, X: np.ndarray) -> np.ndarray:
        matrix = _validate_matrix(X)
        if self.n_features_in_ is not None and matrix.shape[1] != self.n_features_in_:
            raise ValueError(
                f"X has {matrix.shape[1]} features; preprocessor was fitted on "
                f"{self.n_features_in_}"
            )
        transformed = matrix
        if self.sg_window is not None:
            transformed = savgol_filter(
                transformed,
                window_length=self.sg_window,
                polyorder=self.sg_polyorder,
                deriv=self.sg_deriv,
                axis=-1,
            )
        if self.msc:
            if self.msc_ is None:
                raise RuntimeError("preprocessor must be fitted before transform")
            transformed = self.msc_.transform(transformed)
        if self.snv:
            transformed = snv(transformed, axis=-1)
        if not np.all(np.isfinite(transformed)):
            raise ValueError("preprocessing produced NaN or infinity")
        return transformed

    def fit_transform(self, X: np.ndarray) -> np.ndarray:
        return self.fit(X).transform(X)

    def steps(self) -> list[str]:
        """Human-readable step names for model manifests."""
        steps: list[str] = []
        if self.sg_window is not None:
            steps.append(
                f"sg_{self.sg_deriv}_{self.sg_window}_{self.sg_polyorder}"
            )
        if self.msc:
            steps.append("msc")
        if self.snv:
            steps.append("snv")
        return steps or ["raw_18_band_reflectance"]

    def state_dict(self) -> dict[str, Any]:
        """Serialisable fitted state, including the MSC reference spectrum."""
        reference = None
        if self.msc_ is not None and self.msc_.reference_ is not None:
            reference = [float(v) for v in self.msc_.reference_]
        return {
            "sg_window": None if self.sg_window is None else int(self.sg_window),
            "sg_polyorder": int(self.sg_polyorder),
            "sg_deriv": int(self.sg_deriv),
            "snv": bool(self.snv),
            "msc": bool(self.msc),
            "msc_reference": reference,
            "n_features_in": (
                None if self.n_features_in_ is None else int(self.n_features_in_)
            ),
        }

    @classmethod
    def from_state_dict(cls, state: Mapping[str, Any]) -> "SpectralPreprocessor":
        """Restore a pipeline saved by :meth:`state_dict` without refitting."""
        pipeline = cls(
            sg_window=state.get("sg_window"),
            sg_polyorder=int(state.get("sg_polyorder", 2)),
            sg_deriv=int(state.get("sg_deriv", 0)),
            snv=bool(state.get("snv", False)),
            msc=bool(state.get("msc", False)),
        )
        n_features = state.get("n_features_in")
        pipeline.n_features_in_ = None if n_features is None else int(n_features)
        if pipeline.msc:
            reference = state.get("msc_reference")
            if reference is None:
                raise ValueError("saved MSC pipeline is missing its reference spectrum")
            msc = MSC()
            msc.reference_ = np.asarray(reference, dtype=float)
            msc.n_features_in_ = msc.reference_.size
            if pipeline.n_features_in_ is not None and pipeline.n_features_in_ != msc.n_features_in_:
                raise ValueError("saved MSC pipeline has inconsistent feature count")
            pipeline.msc_ = msc
        return pipeline


def msc_fit_transform(X_train: np.ndarray, X_other: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    """Convenience helper: fit MSC on train and apply it to both partitions."""
    msc = MSC().fit(X_train)
    return msc.transform(X_train), msc.transform(X_other)


def outlier_mask(
    X_train: np.ndarray,
    *,
    coverage: float = 0.975,
    threshold: float | None = None,
) -> np.ndarray:
    """Return an in-sample outlier mask for training data (True = outlier)."""
    return MahalanobisOutlierDetector(coverage=coverage, threshold=threshold).fit_predict(
        X_train
    )


def filter_outliers(
    X: np.ndarray,
    y: np.ndarray,
    *,
    coverage: float = 0.975,
    threshold: float | None = None,
) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Remove flagged training outliers and return ``(X, y, keep_mask)``."""
    matrix = _validate_matrix(X)
    targets = _validate_vector(y, name="y")
    if targets.size != matrix.shape[0]:
        raise ValueError("X and y have different numbers of samples")
    detector = MahalanobisOutlierDetector(coverage=coverage, threshold=threshold)
    flags = detector.fit_predict(matrix)
    keep = ~flags
    if not np.any(keep):
        raise ValueError("all training samples were flagged as outliers")
    return matrix[keep], targets[keep], keep


__all__ = [
    "MSC",
    "MahalanobisOutlierDetector",
    "SpectralPreprocessor",
    "filter_outliers",
    "msc_fit_transform",
    "outlier_mask",
    "savgol_coefficients",
    "savgol_filter",
    "select_wavelength_range",
    "snv",
]
