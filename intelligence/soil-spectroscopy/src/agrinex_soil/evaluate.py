"""Honest regression evaluation, grouped splits and applicability-domain checks.

The central helper :func:`train_test_evaluate` enforces the ordering that
matters for scientific validity:

1. split by site/group *before* looking at spectral statistics;
2. fit preprocessing and outlier thresholds on training data only;
3. fit the model and select components on training data only;
4. touch the held-out partition exactly once, for reporting.
"""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any, Mapping

import numpy as np

from .domain import DomainGate, DomainResult
from .plsr import CVResult, PLSRModel
from .preprocess import MahalanobisOutlierDetector, SpectralPreprocessor


def _as_1d(values: np.ndarray, *, name: str) -> np.ndarray:
    array = np.asarray(values, dtype=float).ravel()
    if array.size < 1:
        raise ValueError(f"{name} must not be empty")
    if not np.all(np.isfinite(array)):
        raise ValueError(f"{name} contains NaN or infinity")
    return array


@dataclass(frozen=True)
class RegressionMetrics:
    """Regression metrics and residual summary for one prediction set."""

    n: int
    r2: float | None
    rmse: float
    mae: float
    bias: float
    rpd: float | None
    residual_mean: float
    residual_sd: float
    residual_min: float
    residual_max: float
    residual_p05: float
    residual_p95: float

    def to_dict(self) -> dict[str, Any]:
        return {
            "n": int(self.n),
            "r2": self.r2,
            "rmse": float(self.rmse),
            "mae": float(self.mae),
            "bias": float(self.bias),
            "rpd": self.rpd,
            "residual_summary": {
                "mean": float(self.residual_mean),
                "sd": float(self.residual_sd),
                "min": float(self.residual_min),
                "max": float(self.residual_max),
                "p05": float(self.residual_p05),
                "p95": float(self.residual_p95),
            },
        }

    @property
    def residual_summary(self) -> dict[str, float]:
        return {
            "mean": float(self.residual_mean),
            "sd": float(self.residual_sd),
            "min": float(self.residual_min),
            "max": float(self.residual_max),
            "p05": float(self.residual_p05),
            "p95": float(self.residual_p95),
        }


def regression_metrics(y_true: np.ndarray, y_pred: np.ndarray) -> RegressionMetrics:
    """Compute R2, RMSE, MAE, bias, RPD and residual quantiles."""
    truth = _as_1d(y_true, name="y_true")
    prediction = _as_1d(y_pred, name="y_pred")
    if truth.size != prediction.size:
        raise ValueError("y_true and y_pred have different lengths")
    n = int(truth.size)
    residual = prediction - truth
    rmse = float(np.sqrt(np.mean(residual**2)))
    mae = float(np.mean(np.abs(residual)))
    bias = float(np.mean(residual))
    residual_sd = float(np.std(residual, ddof=1)) if n > 1 else 0.0

    ss_tot = float(np.sum((truth - np.mean(truth)) ** 2))
    if n > 1 and ss_tot > 0:
        r2 = 1.0 - float(np.sum(residual**2)) / ss_tot
        # R2 is mathematically <= 1; clamp only floating-point overshoot.
        if r2 > 1.0 and r2 <= 1.0 + 1e-9:
            r2 = 1.0
    else:
        r2 = None

    truth_sd = float(np.std(truth, ddof=1)) if n > 1 else 0.0
    # RPD is numerically meaningless when a perfect synthetic fit leaves only
    # floating-point noise.  Report no RPD rather than an absurd 1e15 value.
    rpd = (
        truth_sd / rmse
        if rmse > 1e-9 and truth_sd > 1e-12
        else None
    )

    quantiles = np.quantile(residual, [0.05, 0.95]) if n > 1 else (residual[0], residual[0])
    return RegressionMetrics(
        n=n,
        r2=None if r2 is None else float(r2),
        rmse=rmse,
        mae=mae,
        bias=bias,
        rpd=None if rpd is None else float(rpd),
        residual_mean=bias,
        residual_sd=residual_sd,
        residual_min=float(np.min(residual)),
        residual_max=float(np.max(residual)),
        residual_p05=float(quantiles[0]),
        residual_p95=float(quantiles[1]),
    )


def _validate_test_fraction(test_fraction: float) -> float:
    fraction = float(test_fraction)
    if not np.isfinite(fraction) or not 0.0 < fraction < 1.0:
        raise ValueError("test_fraction must be in (0, 1)")
    return fraction


def grouped_train_test_split(
    groups: np.ndarray,
    *,
    test_fraction: float = 0.25,
    seed: int = 42,
) -> tuple[np.ndarray, np.ndarray]:
    """Split by group/site, never splitting one group across partitions."""
    group_array = np.asarray(groups)
    if group_array.ndim != 1:
        raise ValueError("groups must be 1-D")
    n_samples = group_array.size
    if n_samples < 2:
        raise ValueError("at least two samples are required")
    fraction = _validate_test_fraction(test_fraction)
    unique, counts = np.unique(group_array, return_counts=True)
    if unique.size < 2:
        raise ValueError("grouped split needs at least two distinct groups")

    rng = np.random.default_rng(seed)
    order = rng.permutation(unique.size)
    shuffled = unique[order]
    shuffled_counts = counts[order]
    target = max(1, int(round(n_samples * fraction)))

    chosen: list[Any] = []
    chosen_total = 0
    for index in range(unique.size):
        if chosen and chosen_total >= target:
            break
        if len(chosen) >= unique.size - 1:
            break
        chosen.append(shuffled[index])
        chosen_total += int(shuffled_counts[index])
    if not chosen:
        chosen.append(shuffled[0])

    test_mask = np.isin(group_array, np.asarray(chosen, dtype=object))
    all_indices = np.arange(n_samples)
    test_idx = all_indices[test_mask]
    train_idx = all_indices[~test_mask]
    if test_idx.size == 0 or train_idx.size == 0:
        raise ValueError("grouped split produced an empty partition")
    return train_idx, test_idx


def random_train_test_split(
    n_samples: int,
    *,
    test_fraction: float = 0.25,
    seed: int = 42,
) -> tuple[np.ndarray, np.ndarray]:
    """Deterministic random holdout split."""
    if int(n_samples) != n_samples or n_samples < 2:
        raise ValueError("n_samples must be an integer >= 2")
    fraction = _validate_test_fraction(test_fraction)
    n_test = int(round(int(n_samples) * fraction))
    n_test = min(max(n_test, 1), int(n_samples) - 1)
    rng = np.random.default_rng(seed)
    permutation = rng.permutation(int(n_samples))
    test_idx = np.sort(permutation[:n_test])
    train_idx = np.sort(permutation[n_test:])
    return train_idx, test_idx


def subgroup_metrics(
    y_true: np.ndarray,
    y_pred: np.ndarray,
    groups: np.ndarray,
) -> dict[str, RegressionMetrics]:
    """Compute metrics separately for each site/group."""
    truth = _as_1d(y_true, name="y_true")
    prediction = _as_1d(y_pred, name="y_pred")
    group_array = np.asarray(groups)
    if group_array.ndim != 1 or group_array.size != truth.size:
        raise ValueError("groups must be 1-D and match y_true length")
    result: dict[str, RegressionMetrics] = {}
    for group in np.unique(group_array):
        mask = group_array == group
        result[str(group)] = regression_metrics(truth[mask], prediction[mask])
    return result


@dataclass(frozen=True)
class PermutationTestResult:
    metric: str
    observed: float
    p_value: float
    n_permutations: int
    seed: int

    def to_dict(self) -> dict[str, Any]:
        return {
            "metric": self.metric,
            "observed": float(self.observed),
            "p_value": float(self.p_value),
            "n_permutations": int(self.n_permutations),
            "seed": int(self.seed),
        }


def permutation_test(
    y_true: np.ndarray,
    y_pred: np.ndarray,
    *,
    metric: str = "r2",
    n_permutations: int = 199,
    seed: int = 42,
) -> PermutationTestResult:
    """Permutation test for the association between predictions and truth.

    The p-value is ``(1 + #{permuted metric >= observed}) / (n_perm + 1)``.
    It is a test of association, not a validation of causal or physical
    interpretability.
    """
    truth = _as_1d(y_true, name="y_true")
    prediction = _as_1d(y_pred, name="y_pred")
    if truth.size != prediction.size:
        raise ValueError("y_true and y_pred have different lengths")
    if int(n_permutations) != n_permutations or n_permutations < 1:
        raise ValueError("n_permutations must be a positive integer")
    if metric not in {"r2", "rmse"}:
        raise ValueError("metric must be 'r2' or 'rmse'")

    def score(target: np.ndarray) -> float:
        result = regression_metrics(target, prediction)
        if metric == "r2":
            return float("-inf") if result.r2 is None else float(result.r2)
        return -float(result.rmse)

    observed = score(truth)
    rng = np.random.default_rng(seed)
    count = 0
    for _ in range(int(n_permutations)):
        permuted = rng.permutation(truth)
        if score(permuted) >= observed:
            count += 1
    return PermutationTestResult(
        metric=metric,
        observed=observed,
        p_value=(1.0 + count) / (int(n_permutations) + 1.0),
        n_permutations=int(n_permutations),
        seed=int(seed),
    )


@dataclass
class EvaluationResult:
    """Everything produced by a leakage-safe holdout evaluation."""

    metrics: RegressionMetrics
    train_metrics: RegressionMetrics
    subgroups: dict[str, RegressionMetrics]
    cv: CVResult | None
    n_components: int
    n_train: int
    n_test: int
    seed: int
    test_fraction: float
    grouped: bool
    train_indices: np.ndarray
    test_indices: np.ndarray
    outlier_count: int
    outlier_removal: bool
    domain_gate: DomainGate | None
    domain_status_counts: dict[str, int]
    model: PLSRModel = field(repr=False)
    preprocessor: SpectralPreprocessor = field(repr=False)
    preprocessor_steps: list[str] = field(default_factory=list)
    scale: bool = False

    def to_dict(self, *, include_indices: bool = True) -> dict[str, Any]:
        payload: dict[str, Any] = {
            "metrics": self.metrics.to_dict(),
            "train_metrics": self.train_metrics.to_dict(),
            "subgroups": {name: metrics.to_dict() for name, metrics in self.subgroups.items()},
            "cv": self.cv.to_dict() if self.cv is not None else None,
            "n_components": int(self.n_components),
            "n_train": int(self.n_train),
            "n_test": int(self.n_test),
            "seed": int(self.seed),
            "test_fraction": float(self.test_fraction),
            "grouped_split": bool(self.grouped),
            "outlier_count": int(self.outlier_count),
            "outlier_removal": bool(self.outlier_removal),
            "domain_status_counts": dict(self.domain_status_counts),
            "preprocessing": list(self.preprocessor_steps),
            "scale": bool(self.scale),
        }
        if self.domain_gate is not None:
            payload["domain"] = self.domain_gate.summary()
        if include_indices:
            payload["train_indices"] = [int(i) for i in self.train_indices]
            payload["test_indices"] = [int(i) for i in self.test_indices]
        return payload


def train_test_evaluate(
    X: np.ndarray,
    y: np.ndarray,
    *,
    groups: np.ndarray | None = None,
    wavelengths_nm: np.ndarray | None = None,
    test_fraction: float = 0.25,
    seed: int = 42,
    preprocessor: SpectralPreprocessor | None = None,
    n_components: int | None = None,
    max_components: int | None = None,
    cv: int = 5,
    scale: bool = False,
    remove_outliers: bool = False,
    outlier_coverage: float = 0.975,
    domain_gate: bool = True,
    domain_coverage: float = 0.95,
    domain_threshold: float | None = None,
    domain_range_margin: float = 0.05,
    physical_bounds: tuple[float, float] | None = (0.0, 1.0),
) -> EvaluationResult:
    """Run a leakage-safe grouped (or random) holdout evaluation.

    ``X`` must contain raw, unprocessed 18-band reflectance.  Preprocessing,
    outlier statistics and the domain gate are fitted on the training split
    only.  The test split is used for reporting, never for selection.
    """
    matrix = np.asarray(X, dtype=float)
    target = _as_1d(y, name="y")
    if matrix.ndim != 2:
        raise ValueError("X must be 2-D (n_samples, n_features)")
    if matrix.shape[0] != target.size:
        raise ValueError("X and y have different numbers of samples")
    if not np.all(np.isfinite(matrix)):
        raise ValueError("X contains NaN or infinity")
    n_samples = matrix.shape[0]
    if n_samples < 6:
        raise ValueError("at least six samples are required for a holdout evaluation")

    if groups is None:
        train_index, test_index = random_train_test_split(
            n_samples, test_fraction=test_fraction, seed=seed
        )
        grouped = False
        groups_array = None
    else:
        group_array = np.asarray(groups)
        if group_array.ndim != 1 or group_array.size != n_samples:
            raise ValueError("groups must be 1-D and match X")
        train_index, test_index = grouped_train_test_split(
            group_array, test_fraction=test_fraction, seed=seed
        )
        grouped = True
        groups_array = group_array

    X_train_raw = matrix[train_index]
    X_test_raw = matrix[test_index]
    y_train = target[train_index]
    y_test = target[test_index]
    groups_train = None if groups_array is None else groups_array[train_index]
    groups_test = None if groups_array is None else groups_array[test_index]

    pipeline = preprocessor if preprocessor is not None else SpectralPreprocessor()
    pipeline.fit(X_train_raw)  # training statistics only
    X_train = pipeline.transform(X_train_raw)
    X_test = pipeline.transform(X_test_raw)

    outlier_count = 0
    outlier_removal = bool(remove_outliers)
    if remove_outliers:
        detector = MahalanobisOutlierDetector(coverage=outlier_coverage)
        flags = detector.fit_predict(X_train)
        keep = ~flags
        outlier_count = int(flags.sum())
        if keep.sum() < 3:
            raise ValueError("outlier removal left fewer than three training samples")
        X_train = X_train[keep]
        X_train_raw = X_train_raw[keep]
        y_train = y_train[keep]
        if groups_train is not None:
            groups_train = groups_train[keep]

    model = PLSRModel(n_components=n_components, scale=scale)
    model.fit(
        X_train,
        y_train,
        n_components="auto" if n_components is None else n_components,
        groups=groups_train,
        cv=cv,
        seed=seed,
        max_components=max_components,
    )
    train_prediction = model.predict(X_train)
    test_prediction = model.predict(X_test)

    gate: DomainGate | None = None
    status_counts = {"in_domain": 0, "out_of_domain": 0, "unknown": 0}
    if domain_gate:
        gate = DomainGate(
            coverage=domain_coverage,
            threshold=domain_threshold,
            range_margin=domain_range_margin,
            physical_bounds=physical_bounds,
        )
        gate.fit(X_train_raw, wavelengths_nm=wavelengths_nm)
        test_results = gate.check_many(X_test_raw)
        for result in test_results:
            status_counts[result.status] = status_counts.get(result.status, 0) + 1

    subgroup = (
        subgroup_metrics(y_test, test_prediction, groups_test)
        if groups_test is not None
        else {}
    )
    return EvaluationResult(
        metrics=regression_metrics(y_test, test_prediction),
        train_metrics=regression_metrics(y_train, train_prediction),
        subgroups=subgroup,
        cv=model.cv_result_,
        n_components=int(model.n_components_ or 0),
        n_train=int(y_train.size),
        n_test=int(y_test.size),
        seed=int(seed),
        test_fraction=float(test_fraction),
        grouped=grouped,
        train_indices=np.asarray(train_index, dtype=int),
        test_indices=np.asarray(test_index, dtype=int),
        outlier_count=outlier_count,
        outlier_removal=outlier_removal,
        domain_gate=gate,
        domain_status_counts=status_counts,
        model=model,
        preprocessor=pipeline,
        preprocessor_steps=pipeline.steps(),
        scale=bool(scale),
    )


__all__ = [
    "EvaluationResult",
    "PermutationTestResult",
    "RegressionMetrics",
    "grouped_train_test_split",
    "permutation_test",
    "random_train_test_split",
    "regression_metrics",
    "subgroup_metrics",
    "train_test_evaluate",
]
