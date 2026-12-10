"""NIPALS partial least squares regression (PLS1) in pure numpy.

The implementation is deliberately small and explicit:

* one response variable per model (train one model per soil property);
* mean-centring, optional unit-variance scaling of predictors;
* NIPALS component extraction;
* component selection by grouped or random cross-validation;
* ``.npz`` coefficient artifacts plus JSON metadata and SHA-256 verification.

No scikit-learn dependency is used.
"""

from __future__ import annotations

import hashlib
import json
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Mapping, Sequence

import numpy as np

FORMAT_VERSION = "1.0.0"


def _utc_now() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def _sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def _jsonable(value: Any) -> Any:
    """Recursively convert numpy values and NaN/inf to strict JSON values."""
    if isinstance(value, dict):
        return {str(k): _jsonable(v) for k, v in value.items()}
    if isinstance(value, (list, tuple)):
        return [_jsonable(v) for v in value]
    if isinstance(value, np.ndarray):
        return [_jsonable(v) for v in value.tolist()]
    if isinstance(value, (np.integer,)):
        return int(value)
    if isinstance(value, (np.floating, float)):
        number = float(value)
        return number if np.isfinite(number) else None
    if isinstance(value, (np.bool_, bool)):
        return bool(value)
    return value


def _validate_X(X: np.ndarray) -> np.ndarray:
    matrix = np.asarray(X, dtype=float)
    if matrix.ndim != 2:
        raise ValueError("X must be 2-D (n_samples, n_features)")
    if matrix.shape[0] < 3 or matrix.shape[1] < 1:
        raise ValueError("X must have at least 3 samples and 1 feature")
    if not np.all(np.isfinite(matrix)):
        raise ValueError("X contains NaN or infinity")
    return matrix


def _validate_y(y: np.ndarray, n_samples: int) -> np.ndarray:
    target = np.asarray(y, dtype=float)
    if target.ndim == 2 and target.shape[1] == 1:
        target = target[:, 0]
    if target.ndim != 1:
        raise ValueError("PLS1 supports a single response variable (y must be 1-D)")
    if target.size != n_samples:
        raise ValueError("X and y have different numbers of samples")
    if not np.all(np.isfinite(target)):
        raise ValueError("y contains NaN or infinity")
    if np.allclose(target, target[0]):
        raise ValueError("y is constant; regression is undefined")
    return target


def _rank(X_centred: np.ndarray) -> int:
    singular = np.linalg.svd(X_centred, compute_uv=False)
    if singular.size == 0 or singular[0] <= 0:
        return 0
    tolerance = (
        max(X_centred.shape) * np.finfo(float).eps * float(singular[0])
    )
    return int(np.sum(singular > tolerance))


def group_kfold_indices(
    groups: np.ndarray,
    *,
    n_splits: int = 5,
    seed: int = 42,
) -> list[tuple[np.ndarray, np.ndarray]]:
    """Deterministic group-preserving K-fold split.

    Every group appears in exactly one test fold.  Folds are balanced by sample
    count as far as group sizes allow.  This is the unit used for grouped
    cross-validation and for site-level holdout splits.
    """
    group_array = np.asarray(groups)
    if group_array.ndim != 1:
        raise ValueError("groups must be 1-D")
    if group_array.size < 2:
        raise ValueError("at least two samples are required")
    if int(n_splits) != n_splits or n_splits < 2:
        raise ValueError("n_splits must be an integer >= 2")
    unique, counts = np.unique(group_array, return_counts=True)
    if unique.size < 2:
        raise ValueError("at least two distinct groups are required")
    n_splits = min(int(n_splits), int(unique.size))

    rng = np.random.default_rng(seed)
    order = rng.permutation(unique.size)
    shuffled_groups = unique[order]
    shuffled_counts = counts[order]

    fold_groups: list[list[Any]] = [[] for _ in range(n_splits)]
    fold_sizes = [0] * n_splits
    # First pass guarantees every fold receives one group.
    for i in range(n_splits):
        fold_groups[i].append(shuffled_groups[i])
        fold_sizes[i] += int(shuffled_counts[i])
    # Remaining groups go to the currently smallest fold.
    for i in range(n_splits, unique.size):
        target = int(np.argmin(fold_sizes))
        fold_groups[target].append(shuffled_groups[i])
        fold_sizes[target] += int(shuffled_counts[i])

    all_indices = np.arange(group_array.size)
    folds: list[tuple[np.ndarray, np.ndarray]] = []
    for members in fold_groups:
        test_mask = np.isin(group_array, np.asarray(members, dtype=object))
        test_idx = all_indices[test_mask]
        train_idx = all_indices[~test_mask]
        if test_idx.size == 0 or train_idx.size == 0:
            raise ValueError("group split produced an empty partition")
        folds.append((train_idx, test_idx))
    return folds


def kfold_indices(
    n_samples: int,
    *,
    n_splits: int = 5,
    seed: int = 42,
) -> list[tuple[np.ndarray, np.ndarray]]:
    """Deterministic random K-fold split for samples without groups."""
    if int(n_samples) != n_samples or n_samples < 3:
        raise ValueError("n_samples must be an integer >= 3")
    if int(n_splits) != n_splits or n_splits < 2:
        raise ValueError("n_splits must be an integer >= 2")
    n_splits = min(int(n_splits), int(n_samples))
    rng = np.random.default_rng(seed)
    permutation = rng.permutation(int(n_samples))
    folds: list[tuple[np.ndarray, np.ndarray]] = []
    for fold in range(n_splits):
        test_idx = np.sort(permutation[fold::n_splits])
        train_idx = np.sort(np.setdiff1d(permutation, test_idx))
        if test_idx.size == 0 or train_idx.size == 0:
            raise ValueError("K-fold split produced an empty partition")
        folds.append((train_idx, test_idx))
    return folds


@dataclass
class CVResult:
    """Cross-validation curve and selected component count."""

    max_components: int
    selected_components: int
    rmse_mean: np.ndarray
    rmse_sd: np.ndarray
    r2_mean: np.ndarray
    fold_rmse: np.ndarray
    fold_r2: np.ndarray
    n_splits: int
    seed: int
    grouped: bool
    selection_rule: str = "min_mean_rmse"

    def to_dict(self) -> dict[str, Any]:
        return {
            "max_components": int(self.max_components),
            "selected_components": int(self.selected_components),
            "selection_rule": self.selection_rule,
            "rmse_mean": _jsonable(self.rmse_mean),
            "rmse_sd": _jsonable(self.rmse_sd),
            "r2_mean": _jsonable(self.r2_mean),
            "fold_rmse": _jsonable(self.fold_rmse),
            "fold_r2": _jsonable(self.fold_r2),
            "n_splits": int(self.n_splits),
            "seed": int(self.seed),
            "grouped": bool(self.grouped),
        }


def _r2(y_true: np.ndarray, y_pred: np.ndarray) -> float:
    residual = float(np.sum((y_true - y_pred) ** 2))
    total = float(np.sum((y_true - np.mean(y_true)) ** 2))
    if total <= 0:
        return float("nan")
    return 1.0 - residual / total


def _mean_ignore_nan(values: np.ndarray, axis: int = 0) -> np.ndarray:
    valid = np.isfinite(values)
    counts = valid.sum(axis=axis)
    sums = np.where(valid, values, 0.0).sum(axis=axis)
    with np.errstate(invalid="ignore", divide="ignore"):
        result = sums / counts
    return np.where(counts > 0, result, np.nan)


def _std_ignore_nan(values: np.ndarray, axis: int = 0) -> np.ndarray:
    mean = _mean_ignore_nan(values, axis=axis)
    expanded = np.expand_dims(mean, axis=axis)
    valid = np.isfinite(values)
    counts = valid.sum(axis=axis)
    squared = np.where(valid, (values - expanded) ** 2, 0.0).sum(axis=axis)
    with np.errstate(invalid="ignore", divide="ignore"):
        variance = squared / np.maximum(counts - 1, 1)
    return np.where(counts > 1, np.sqrt(variance), np.nan)


def cross_validate_n_components(
    X: np.ndarray,
    y: np.ndarray,
    *,
    max_components: int | None = None,
    cv: int = 5,
    groups: np.ndarray | None = None,
    seed: int = 42,
    scale: bool = False,
    tol: float = 1e-10,
    max_iter: int = 500,
) -> CVResult:
    """Evaluate 1..``max_components`` PLS components by cross-validation."""
    matrix = _validate_X(X)
    target = _validate_y(y, matrix.shape[0])
    n_samples, n_features = matrix.shape

    centred_full = matrix - np.mean(matrix, axis=0)
    rank = _rank(centred_full)
    if rank < 1:
        raise ValueError("X has zero numerical rank after centring")
    if max_components is None:
        max_components = min(10, rank, n_features, n_samples - 1)
    max_components = int(max_components)
    if max_components < 1:
        raise ValueError("max_components must be >= 1")
    max_components = min(max_components, rank, n_features, n_samples - 2)
    if max_components < 1:
        raise ValueError("not enough samples for cross-validation")

    if groups is None:
        folds = kfold_indices(n_samples, n_splits=cv, seed=seed)
        grouped = False
    else:
        group_array = np.asarray(groups)
        if group_array.shape[0] != n_samples:
            raise ValueError("groups length does not match X")
        folds = group_kfold_indices(group_array, n_splits=cv, seed=seed)
        grouped = True

    fold_rmse = np.full((len(folds), max_components), np.nan, dtype=float)
    fold_r2 = np.full((len(folds), max_components), np.nan, dtype=float)
    for fold_index, (train_idx, test_idx) in enumerate(folds):
        X_train, y_train = matrix[train_idx], target[train_idx]
        X_test, y_test = matrix[test_idx], target[test_idx]
        rank_fold = min(
            _rank(X_train - np.mean(X_train, axis=0)),
            n_features,
            X_train.shape[0] - 1,
        )
        usable = min(max_components, rank_fold)
        if usable < 1:
            continue
        model = PLSRModel(
            n_components=usable,
            scale=scale,
            tol=tol,
            max_iter=max_iter,
        ).fit(X_train, y_train, n_components=usable)
        for component in range(1, usable + 1):
            prediction = model.predict(X_test, n_components=component)
            fold_rmse[fold_index, component - 1] = float(
                np.sqrt(np.mean((y_test - prediction) ** 2))
            )
            fold_r2[fold_index, component - 1] = _r2(y_test, prediction)

    rmse_mean = _mean_ignore_nan(fold_rmse, axis=0)
    rmse_sd = _std_ignore_nan(fold_rmse, axis=0)
    r2_mean = _mean_ignore_nan(fold_r2, axis=0)
    if not np.any(np.isfinite(rmse_mean)):
        raise ValueError("cross-validation produced no finite RMSE values")
    selected = int(np.nanargmin(rmse_mean)) + 1
    return CVResult(
        max_components=max_components,
        selected_components=selected,
        rmse_mean=rmse_mean,
        rmse_sd=rmse_sd,
        r2_mean=r2_mean,
        fold_rmse=fold_rmse,
        fold_r2=fold_r2,
        n_splits=len(folds),
        seed=int(seed),
        grouped=grouped,
    )


class PLSRModel:
    """PLS1 regression fitted with the NIPALS algorithm."""

    def __init__(
        self,
        n_components: int | None = None,
        *,
        scale: bool = False,
        tol: float = 1e-10,
        max_iter: int = 500,
    ) -> None:
        if n_components is not None and (int(n_components) != n_components or n_components < 1):
            raise ValueError("n_components must be a positive integer or None")
        if not np.isfinite(tol) or tol <= 0:
            raise ValueError("tol must be finite and > 0")
        if int(max_iter) != max_iter or max_iter < 1:
            raise ValueError("max_iter must be a positive integer")
        self.requested_components = None if n_components is None else int(n_components)
        self.scale = bool(scale)
        self.tol = float(tol)
        self.max_iter = int(max_iter)

        self.n_components_: int | None = None
        self.n_features_in_: int | None = None
        self.x_mean_: np.ndarray | None = None
        self.x_scale_: np.ndarray | None = None
        self.y_mean_: float | None = None
        self.w_: np.ndarray | None = None
        self.p_: np.ndarray | None = None
        self.q_: np.ndarray | None = None
        self.coef_: np.ndarray | None = None
        self.intercept_: float | None = None
        self.explained_variance_x_: np.ndarray | None = None
        self.explained_variance_y_: np.ndarray | None = None
        self.cv_result_: CVResult | None = None
        self.saved_cv_: dict[str, Any] | None = None

    # ------------------------------------------------------------------ fit
    def fit(
        self,
        X: np.ndarray,
        y: np.ndarray,
        *,
        n_components: int | str | None = None,
        groups: np.ndarray | None = None,
        cv: int = 5,
        seed: int = 42,
        max_components: int | None = None,
    ) -> "PLSRModel":
        """Fit the model.

        ``n_components`` may be an integer or ``None``/``"auto"``.  Automatic
        selection runs cross-validation on the supplied training data, grouped
        by ``groups`` when provided.  Validation data must not be passed here.
        """
        matrix = _validate_X(X)
        target = _validate_y(y, matrix.shape[0])
        n_samples, n_features = matrix.shape

        if n_components is None:
            n_components = self.requested_components
        if isinstance(n_components, str):
            if n_components.lower() != "auto":
                raise ValueError("n_components string must be 'auto'")
            n_components = None
        if n_components is None:
            if max_components is None:
                centred = matrix - np.mean(matrix, axis=0)
                max_components = min(10, _rank(centred), n_features, n_samples - 2)
            cv_result = cross_validate_n_components(
                matrix,
                target,
                max_components=max_components,
                cv=cv,
                groups=groups,
                seed=seed,
                scale=self.scale,
                tol=self.tol,
                max_iter=self.max_iter,
            )
            self.cv_result_ = cv_result
            n_components = cv_result.selected_components
        else:
            if int(n_components) != n_components or n_components < 1:
                raise ValueError("n_components must be a positive integer")
            n_components = int(n_components)
            self.cv_result_ = None

        self._fit_fixed(matrix, target, int(n_components))
        return self

    def _fit_fixed(self, X: np.ndarray, y: np.ndarray, n_components: int) -> None:
        n_samples, n_features = X.shape
        x_mean = np.mean(X, axis=0)
        X_centred = X - x_mean
        if self.scale:
            x_scale = np.std(X_centred, axis=0, ddof=1)
            if np.any(x_scale <= 0) or not np.all(np.isfinite(x_scale)):
                raise ValueError("cannot scale constant or non-finite features")
            X_centred = X_centred / x_scale
        else:
            x_scale = np.ones(n_features, dtype=float)

        y_mean = float(np.mean(y))
        y_centred = y - y_mean
        rank = _rank(X_centred)
        if n_components > rank:
            raise ValueError(
                f"requested {n_components} components but X has numerical rank {rank}"
            )

        X_residual = X_centred.copy()
        y_residual = y_centred.copy()
        total_x = float(np.sum(X_centred**2))
        total_y = float(np.sum(y_centred**2))
        w_matrix = np.zeros((n_features, n_components), dtype=float)
        p_matrix = np.zeros((n_features, n_components), dtype=float)
        q_vector = np.zeros(n_components, dtype=float)
        ev_x = np.zeros(n_components, dtype=float)
        ev_y = np.zeros(n_components, dtype=float)

        for component in range(n_components):
            variances = np.var(X_residual, axis=0)
            start = int(np.argmax(variances))
            t = X_residual[:, start].copy()
            if np.linalg.norm(t) <= self.tol:
                raise ValueError(
                    f"X rank exhausted before component {component + 1}"
                )
            for _ in range(self.max_iter):
                p = X_residual.T @ t
                p_norm = float(np.linalg.norm(p))
                if p_norm <= self.tol:
                    break
                p = p / p_norm
                t_new = X_residual @ p
                if np.linalg.norm(t_new) <= self.tol:
                    raise ValueError("NIPALS collapsed to a zero score vector")
                if np.linalg.norm(t_new - t) <= self.tol * max(np.linalg.norm(t_new), 1.0):
                    t = t_new
                    break
                t = t_new
            w = X_residual.T @ t
            w_norm = float(np.linalg.norm(w))
            if w_norm <= self.tol:
                raise ValueError("NIPALS produced a zero weight vector")
            w = w / w_norm
            t = X_residual @ w
            denominator = float(t @ t)
            if denominator <= self.tol:
                raise ValueError("NIPALS produced a zero squared score norm")
            p = X_residual.T @ t / denominator
            q = float((y_residual @ t) / denominator)

            # Deterministic sign: largest-|w| element positive.
            pivot = int(np.argmax(np.abs(w)))
            if w[pivot] < 0:
                w = -w
                t = -t
                p = -p
                q = -q

            w_matrix[:, component] = w
            p_matrix[:, component] = p
            q_vector[component] = q
            X_residual = X_residual - np.outer(t, p)
            y_residual = y_residual - q * t
            ev_x[component] = 1.0 - float(np.sum(X_residual**2)) / total_x
            ev_y[component] = (
                1.0 - float(np.sum(y_residual**2)) / total_y
                if total_y > 0
                else 0.0
            )

        self.n_components_ = n_components
        self.n_features_in_ = n_features
        self.x_mean_ = x_mean
        self.x_scale_ = x_scale
        self.y_mean_ = y_mean
        self.w_ = w_matrix
        self.p_ = p_matrix
        self.q_ = q_vector
        self.explained_variance_x_ = np.clip(ev_x, 0.0, 1.0)
        self.explained_variance_y_ = np.clip(ev_y, 0.0, 1.0)
        coefficients, intercept = self._coefficients_for(n_components)
        self.coef_ = coefficients
        self.intercept_ = intercept

    def _coefficients_for(self, n_components: int) -> tuple[np.ndarray, float]:
        if (
            self.w_ is None
            or self.p_ is None
            or self.q_ is None
            or self.x_mean_ is None
            or self.x_scale_ is None
            or self.y_mean_ is None
        ):
            raise RuntimeError("model is not fitted")
        if not 1 <= n_components <= self.w_.shape[1]:
            raise ValueError(
                f"n_components must be in 1..{self.w_.shape[1]}, got {n_components}"
            )
        W = self.w_[:, :n_components]
        P = self.p_[:, :n_components]
        Q = self.q_[:n_components]
        # PLS coefficients in the centred/scaled space.
        w_star = W @ np.linalg.pinv(P.T @ W)
        coef_scaled = w_star @ Q
        coef = coef_scaled / self.x_scale_
        intercept = float(self.y_mean_ - self.x_mean_ @ coef)
        return np.asarray(coef, dtype=float), intercept

    # -------------------------------------------------------------- predict
    def predict(self, X: np.ndarray, *, n_components: int | None = None) -> np.ndarray:
        """Predict the response for 2-D ``X``."""
        if self.coef_ is None or self.intercept_ is None or self.n_features_in_ is None:
            raise RuntimeError("model is not fitted")
        matrix = np.asarray(X, dtype=float)
        if matrix.ndim != 2:
            raise ValueError("X must be 2-D (n_samples, n_features)")
        if matrix.shape[1] != self.n_features_in_:
            raise ValueError(
                f"X has {matrix.shape[1]} features; model expects {self.n_features_in_}"
            )
        if not np.all(np.isfinite(matrix)):
            raise ValueError("X contains NaN or infinity")
        if n_components is None or n_components == self.n_components_:
            coefficients, intercept = self.coef_, self.intercept_
        else:
            coefficients, intercept = self._coefficients_for(int(n_components))
        return np.asarray(matrix @ coefficients + intercept, dtype=float)

    # --------------------------------------------------------------- save
    def to_metadata(self) -> dict[str, Any]:
        if self.n_components_ is None or self.explained_variance_x_ is None:
            raise RuntimeError("model is not fitted")
        return {
            "format_version": FORMAT_VERSION,
            "algorithm": "nipals_pls1",
            "n_components": int(self.n_components_),
            "n_features": int(self.n_features_in_),
            "scale": bool(self.scale),
            "tol": float(self.tol),
            "max_iter": int(self.max_iter),
            "explained_variance_x": _jsonable(self.explained_variance_x_),
            "explained_variance_y": _jsonable(self.explained_variance_y_),
            "cv": self.cv_result_.to_dict() if self.cv_result_ is not None else self.saved_cv_,
        }

    def save(
        self,
        path: str | Path,
        *,
        extra_metadata: Mapping[str, Any] | None = None,
        created_at_utc: str | None = None,
    ) -> tuple[Path, Path]:
        """Write ``model.npz`` and companion JSON metadata.

        ``path`` may be a directory or a ``.npz`` file path.  Returns the two
        written paths.  The artifact hash in the JSON is the SHA-256 of the
        ``.npz`` file and can be checked on load.
        """
        if self.n_components_ is None:
            raise RuntimeError("cannot save an unfitted model")
        destination = Path(path)
        if destination.suffix.lower() == ".npz":
            npz_path = destination
            metadata_path = destination.with_suffix(".json")
        else:
            destination.mkdir(parents=True, exist_ok=True)
            npz_path = destination / "model.npz"
            metadata_path = destination / "model.json"
        npz_path.parent.mkdir(parents=True, exist_ok=True)

        np.savez_compressed(
            npz_path,
            w=self.w_,
            p=self.p_,
            q=self.q_,
            x_mean=self.x_mean_,
            x_scale=self.x_scale_,
            y_mean=np.asarray([self.y_mean_], dtype=float),
            coef=self.coef_,
            intercept=np.asarray([self.intercept_], dtype=float),
            explained_variance_x=self.explained_variance_x_,
            explained_variance_y=self.explained_variance_y_,
        )
        artifact_sha256 = _sha256_file(npz_path)
        metadata = self.to_metadata()
        metadata["artifact"] = {
            "file": npz_path.name,
            "sha256": artifact_sha256,
        }
        metadata["created_at_utc"] = created_at_utc or _utc_now()
        if extra_metadata:
            metadata["metadata"] = _jsonable(dict(extra_metadata))
        metadata_path.write_text(
            json.dumps(metadata, indent=2, sort_keys=True, allow_nan=False) + "\n",
            encoding="utf-8",
        )
        return npz_path, metadata_path

    @staticmethod
    def _resolve_paths(path: str | Path) -> tuple[Path, Path]:
        source = Path(path)
        if source.is_dir() or source.suffix.lower() != ".npz":
            npz_path = source / "model.npz"
            metadata_path = source / "model.json"
        else:
            npz_path = source
            metadata_path = source.with_suffix(".json")
        if not npz_path.is_file():
            raise FileNotFoundError(f"missing model artifact: {npz_path}")
        if not metadata_path.is_file():
            raise FileNotFoundError(f"missing model metadata: {metadata_path}")
        return npz_path, metadata_path

    @classmethod
    def load(
        cls,
        path: str | Path,
        *,
        verify_sha256: bool = True,
    ) -> "PLSRModel":
        """Load a model saved by :meth:`save` and verify its artifact hash."""
        npz_path, metadata_path = cls._resolve_paths(path)
        metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
        if metadata.get("format_version") != FORMAT_VERSION:
            raise ValueError(
                f"unsupported model format {metadata.get('format_version')!r}; "
                f"expected {FORMAT_VERSION!r}"
            )
        if metadata.get("algorithm") != "nipals_pls1":
            raise ValueError(f"unsupported algorithm {metadata.get('algorithm')!r}")
        artifact = metadata.get("artifact", {})
        if verify_sha256:
            expected = artifact.get("sha256")
            if expected is None:
                raise ValueError("model metadata has no artifact SHA-256")
            actual = _sha256_file(npz_path)
            if actual != expected:
                raise ValueError(
                    f"model artifact SHA-256 mismatch: expected {expected}, got {actual}"
                )

        with np.load(npz_path, allow_pickle=False) as archive:
            w = np.asarray(archive["w"], dtype=float)
            p = np.asarray(archive["p"], dtype=float)
            q = np.asarray(archive["q"], dtype=float)
            x_mean = np.asarray(archive["x_mean"], dtype=float)
            x_scale = np.asarray(archive["x_scale"], dtype=float)
            y_mean = float(np.asarray(archive["y_mean"], dtype=float)[0])
            coef = np.asarray(archive["coef"], dtype=float)
            intercept = float(np.asarray(archive["intercept"], dtype=float)[0])
            ev_x = np.asarray(archive["explained_variance_x"], dtype=float)
            ev_y = np.asarray(archive["explained_variance_y"], dtype=float)

        n_components = int(metadata["n_components"])
        if w.shape != (x_mean.size, n_components):
            raise ValueError("model artifact shapes are inconsistent")
        model = cls(
            n_components=n_components,
            scale=bool(metadata["scale"]),
            tol=float(metadata.get("tol", 1e-10)),
            max_iter=int(metadata.get("max_iter", 500)),
        )
        model.n_components_ = n_components
        model.n_features_in_ = int(x_mean.size)
        model.x_mean_ = x_mean
        model.x_scale_ = x_scale
        model.y_mean_ = y_mean
        model.w_ = w
        model.p_ = p
        model.q_ = q
        model.coef_ = coef
        model.intercept_ = intercept
        model.explained_variance_x_ = ev_x
        model.explained_variance_y_ = ev_y
        model.saved_cv_ = metadata.get("cv")
        return model

    def summary(self) -> dict[str, Any]:
        if self.n_components_ is None:
            raise RuntimeError("model is not fitted")
        return {
            "algorithm": "nipals_pls1",
            "n_components": int(self.n_components_),
            "n_features": int(self.n_features_in_),
            "scale": bool(self.scale),
            "explained_variance_x": _jsonable(self.explained_variance_x_),
            "explained_variance_y": _jsonable(self.explained_variance_y_),
            "cv": self.cv_result_.to_dict() if self.cv_result_ is not None else self.saved_cv_,
        }


__all__ = [
    "CVResult",
    "FORMAT_VERSION",
    "PLSRModel",
    "cross_validate_n_components",
    "group_kfold_indices",
    "kfold_indices",
]
