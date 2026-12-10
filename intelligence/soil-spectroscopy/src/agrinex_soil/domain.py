"""Applicability-domain gate and abstention.

A soil model is only usable inside the population and spectral range it was
trained on.  This module combines:

* a physical/range gate on each reflectance band, and
* a Mahalanobis distance gate in band space.

The result is one of ``in_domain``, ``out_of_domain`` or ``unknown``.  Any
non-``in_domain`` result requires abstention.  An unknown state is used for
missing, non-finite, wrong-shaped or unfitted inputs; it is never converted into
a prediction.
"""

from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Sequence

import numpy as np

IN_DOMAIN = "in_domain"
OUT_OF_DOMAIN = "out_of_domain"
UNKNOWN = "unknown"

VALID_STATUSES = (IN_DOMAIN, OUT_OF_DOMAIN, UNKNOWN)


class DomainStatus:
    """String constants for domain status (JSON-friendly)."""

    IN_DOMAIN = IN_DOMAIN
    OUT_OF_DOMAIN = OUT_OF_DOMAIN
    UNKNOWN = UNKNOWN


@dataclass(frozen=True)
class DomainResult:
    """Outcome of checking one spectrum against a fitted domain gate."""

    status: str
    mahalanobis_distance: float | None
    threshold: float | None
    range_violations: tuple[int, ...]
    reasons: tuple[str, ...]

    @property
    def abstain(self) -> bool:
        """True unless the sample is confidently inside the domain."""
        return self.status != IN_DOMAIN

    @property
    def should_abstain(self) -> bool:
        return self.abstain

    @property
    def may_predict(self) -> bool:
        return self.status == IN_DOMAIN

    def to_dict(self) -> dict[str, Any]:
        return {
            "status": self.status,
            "abstain": bool(self.abstain),
            "mahalanobis_distance": (
                None if self.mahalanobis_distance is None else float(self.mahalanobis_distance)
            ),
            "threshold": None if self.threshold is None else float(self.threshold),
            "range_violations": [int(i) for i in self.range_violations],
            "reasons": list(self.reasons),
        }


class DomainGate:
    """Mahalanobis + per-band range gate fitted on training reflectance."""

    def __init__(
        self,
        *,
        coverage: float = 0.95,
        threshold: float | None = None,
        range_margin: float = 0.05,
        shrinkage: float = 1e-6,
        physical_bounds: tuple[float, float] | None = (0.0, 1.0),
    ) -> None:
        if not 0.0 < float(coverage) < 1.0:
            raise ValueError("coverage must be in (0, 1)")
        if threshold is not None and (not np.isfinite(threshold) or threshold <= 0):
            raise ValueError("threshold must be finite and > 0")
        if range_margin < 0 or not np.isfinite(range_margin):
            raise ValueError("range_margin must be finite and >= 0")
        if shrinkage < 0 or not np.isfinite(shrinkage):
            raise ValueError("shrinkage must be finite and >= 0")
        if physical_bounds is not None:
            low, high = physical_bounds
            if not np.isfinite(low) or not np.isfinite(high) or low >= high:
                raise ValueError("physical_bounds must be a finite (low, high) pair")
            physical_bounds = (float(low), float(high))
        self.coverage = float(coverage)
        self.user_threshold = threshold
        self.range_margin = float(range_margin)
        self.shrinkage = float(shrinkage)
        self.physical_bounds = physical_bounds

        self.mean_: np.ndarray | None = None
        self.inv_cov_: np.ndarray | None = None
        self.threshold_: float | None = None
        self.coverage_train_: float | None = None
        self.n_features_in_: int | None = None
        self.range_low_: np.ndarray | None = None
        self.range_high_: np.ndarray | None = None
        self.wavelengths_nm_: np.ndarray | None = None

    def fit(
        self,
        X: np.ndarray,
        *,
        wavelengths_nm: np.ndarray | None = None,
    ) -> "DomainGate":
        matrix = np.asarray(X, dtype=float)
        if matrix.ndim != 2:
            raise ValueError("X must be 2-D (n_samples, n_features)")
        if matrix.shape[0] < 2 or matrix.shape[1] < 1:
            raise ValueError("domain fitting needs at least 2 samples and 1 feature")
        if not np.all(np.isfinite(matrix)):
            raise ValueError("X contains NaN or infinity")

        n_samples, n_features = matrix.shape
        self.mean_ = np.mean(matrix, axis=0)
        self.n_features_in_ = n_features
        covariance = np.atleast_2d(np.cov(matrix, rowvar=False, ddof=1))
        scale = max(float(np.trace(covariance)) / n_features, 1e-12)
        covariance = covariance + self.shrinkage * scale * np.eye(n_features)
        self.inv_cov_ = np.linalg.pinv(covariance)

        low = np.min(matrix, axis=0)
        high = np.max(matrix, axis=0)
        span = high - low
        pad = self.range_margin * span
        pad = np.where(span > 0, pad, self.range_margin)
        self.range_low_ = low - pad
        self.range_high_ = high + pad

        if wavelengths_nm is not None:
            wl = np.asarray(wavelengths_nm, dtype=float)
            if wl.ndim != 1 or wl.size != n_features or not np.all(np.isfinite(wl)):
                raise ValueError("wavelengths_nm must be 1-D and match the feature count")
            self.wavelengths_nm_ = wl.copy()

        distances = self.distances(matrix)
        if self.user_threshold is None:
            self.threshold_ = float(np.quantile(distances, self.coverage))
        else:
            self.threshold_ = float(self.user_threshold)
        self.coverage_train_ = float(np.mean(distances <= self.threshold_))
        return self

    def distances(self, X: np.ndarray) -> np.ndarray:
        if self.mean_ is None or self.inv_cov_ is None or self.n_features_in_ is None:
            raise RuntimeError("domain gate must be fitted before distances")
        matrix = np.asarray(X, dtype=float)
        if matrix.ndim != 2:
            raise ValueError("X must be 2-D (n_samples, n_features)")
        if matrix.shape[1] != self.n_features_in_:
            raise ValueError(
                f"X has {matrix.shape[1]} features; domain gate was fitted on "
                f"{self.n_features_in_}"
            )
        if not np.all(np.isfinite(matrix)):
            raise ValueError("X contains NaN or infinity")
        centred = matrix - self.mean_
        squared = np.einsum("ij,jk,ik->i", centred, self.inv_cov_, centred)
        return np.sqrt(np.maximum(squared, 0.0))

    def check(self, spectrum: np.ndarray) -> DomainResult:
        """Check one 1-D spectrum and return an explicit domain result."""
        if self.n_features_in_ is None or self.threshold_ is None:
            return DomainResult(
                status=UNKNOWN,
                mahalanobis_distance=None,
                threshold=None,
                range_violations=(),
                reasons=("domain gate is not fitted",),
            )
        values = np.asarray(spectrum, dtype=float)
        if values.ndim != 1:
            return DomainResult(
                status=UNKNOWN,
                mahalanobis_distance=None,
                threshold=self.threshold_,
                range_violations=(),
                reasons=("spectrum must be a 1-D vector",),
            )
        if values.size != self.n_features_in_:
            return DomainResult(
                status=UNKNOWN,
                mahalanobis_distance=None,
                threshold=self.threshold_,
                range_violations=(),
                reasons=(
                    f"spectrum has {values.size} values; expected {self.n_features_in_}",
                ),
            )
        if not np.all(np.isfinite(values)):
            return DomainResult(
                status=UNKNOWN,
                mahalanobis_distance=None,
                threshold=self.threshold_,
                range_violations=(),
                reasons=("spectrum contains NaN or infinity",),
            )

        reasons: list[str] = []
        violations: set[int] = set()
        if self.physical_bounds is not None:
            low, high = self.physical_bounds
            outside = np.flatnonzero((values < low) | (values > high))
            if outside.size:
                violations.update(int(i) for i in outside)
                reasons.append(
                    "reflectance outside physical bounds "
                    f"[{low:g}, {high:g}]"
                )
        if self.range_low_ is not None and self.range_high_ is not None:
            outside = np.flatnonzero(
                (values < self.range_low_) | (values > self.range_high_)
            )
            if outside.size:
                violations.update(int(i) for i in outside)
                reasons.append("reflectance outside training range")

        distance = float(self.distances(values.reshape(1, -1))[0])
        if distance > self.threshold_:
            reasons.append(
                f"Mahalanobis distance {distance:.3f} exceeds threshold "
                f"{self.threshold_:.3f}"
            )
        if reasons:
            return DomainResult(
                status=OUT_OF_DOMAIN,
                mahalanobis_distance=distance,
                threshold=float(self.threshold_),
                range_violations=tuple(sorted(violations)),
                reasons=tuple(reasons),
            )
        return DomainResult(
            status=IN_DOMAIN,
            mahalanobis_distance=distance,
            threshold=float(self.threshold_),
            range_violations=(),
            reasons=(),
        )

    def check_many(self, X: np.ndarray) -> list[DomainResult]:
        """Check a batch row by row, preserving unknown states for bad rows."""
        matrix = np.asarray(X, dtype=float)
        if matrix.ndim != 2:
            raise ValueError("X must be 2-D (n_samples, n_features)")
        if self.n_features_in_ is not None and matrix.shape[1] != self.n_features_in_:
            raise ValueError(
                f"X has {matrix.shape[1]} features; domain gate was fitted on "
                f"{self.n_features_in_}"
            )
        return [self.check(row) for row in matrix]

    def summary(self) -> dict[str, Any]:
        if self.mean_ is None or self.threshold_ is None:
            raise RuntimeError("domain gate must be fitted before summary")
        return {
            "method": "mahalanobis",
            "threshold": float(self.threshold_),
            "coverage_train": float(self.coverage_train_),
            "n_features": int(self.n_features_in_),
            "range_margin": float(self.range_margin),
            "physical_bounds": (
                None
                if self.physical_bounds is None
                else [float(self.physical_bounds[0]), float(self.physical_bounds[1])]
            ),
            "wavelengths_nm": (
                None
                if self.wavelengths_nm_ is None
                else [int(v) for v in self.wavelengths_nm_]
            ),
        }

    def state_dict(self) -> dict[str, Any]:
        """Serialisable fitted state, including covariance and range arrays."""
        if self.mean_ is None:
            raise RuntimeError("domain gate must be fitted before state_dict")
        return {
            **self.summary(),
            "mean": [float(v) for v in self.mean_],
            "inv_cov": [[float(v) for v in row] for row in self.inv_cov_],
            "range_low": [float(v) for v in self.range_low_],
            "range_high": [float(v) for v in self.range_high_],
            "coverage": float(self.coverage),
            "shrinkage": float(self.shrinkage),
            "user_threshold": (
                None if self.user_threshold is None else float(self.user_threshold)
            ),
        }

    @classmethod
    def from_state_dict(cls, state: dict[str, Any]) -> "DomainGate":
        """Restore a gate saved by :meth:`state_dict`."""
        physical = state.get("physical_bounds")
        gate = cls(
            coverage=float(state.get("coverage", 0.95)),
            threshold=state.get("user_threshold"),
            range_margin=float(state.get("range_margin", 0.05)),
            shrinkage=float(state.get("shrinkage", 1e-6)),
            physical_bounds=None if physical is None else (float(physical[0]), float(physical[1])),
        )
        gate.mean_ = np.asarray(state["mean"], dtype=float)
        gate.inv_cov_ = np.asarray(state["inv_cov"], dtype=float)
        gate.threshold_ = float(state["threshold"])
        gate.coverage_train_ = float(state["coverage_train"])
        gate.n_features_in_ = int(state["n_features"])
        gate.range_low_ = np.asarray(state["range_low"], dtype=float)
        gate.range_high_ = np.asarray(state["range_high"], dtype=float)
        if state.get("wavelengths_nm") is not None:
            gate.wavelengths_nm_ = np.asarray(state["wavelengths_nm"], dtype=float)
        return gate


def check_domain(
    gate: DomainGate,
    spectrum: np.ndarray,
) -> DomainResult:
    """Small functional wrapper around :meth:`DomainGate.check`."""
    return gate.check(spectrum)


def abstention_required(result: DomainResult) -> bool:
    """True when a caller must abstain from producing a model estimate."""
    return result.status != IN_DOMAIN


__all__ = [
    "DomainGate",
    "DomainResult",
    "DomainStatus",
    "IN_DOMAIN",
    "OUT_OF_DOMAIN",
    "UNKNOWN",
    "VALID_STATUSES",
    "abstention_required",
    "check_domain",
]
