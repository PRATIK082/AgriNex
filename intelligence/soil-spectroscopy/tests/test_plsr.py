"""PLSR recovery, component selection, persistence and hashing tests."""

from __future__ import annotations

import json

import numpy as np
import pytest

from agrinex_soil.evaluate import grouped_train_test_split, regression_metrics
from agrinex_soil.plsr import (
    PLSRModel,
    cross_validate_n_components,
    group_kfold_indices,
    kfold_indices,
)
from agrinex_soil.simulate import generate_synthetic


def test_plsr_recovers_clean_synthetic_linear_relation() -> None:
    synthetic = generate_synthetic(240, seed=7, n_sites=6)
    X = synthetic.reflectance
    groups = synthetic.groups
    for target_name in ("oc", "clay", "ph"):
        y = synthetic.target(target_name)
        train_idx, test_idx = grouped_train_test_split(
            groups, test_fraction=0.25, seed=7
        )
        model = PLSRModel().fit(
            X[train_idx],
            y[train_idx],
            n_components="auto",
            groups=groups[train_idx],
            cv=5,
            seed=7,
            max_components=8,
        )
        prediction = model.predict(X[test_idx])
        metrics = regression_metrics(y[test_idx], prediction)
        assert metrics.r2 is not None
        assert metrics.r2 > 0.99, (target_name, metrics.r2)
        assert model.n_components_ == 4  # the generator has four latent factors
        assert model.explained_variance_y_[-1] > 0.999


def test_cross_validation_curve_and_groups() -> None:
    synthetic = generate_synthetic(180, seed=8, n_sites=6)
    result = cross_validate_n_components(
        synthetic.reflectance,
        synthetic.target("oc"),
        max_components=6,
        groups=synthetic.groups,
        cv=5,
        seed=8,
    )
    assert result.n_splits == 5
    assert result.grouped
    assert 1 <= result.selected_components <= result.max_components
    assert np.all(np.diff(result.rmse_mean) <= 1e-9)
    assert result.rmse_mean[-1] < 1e-10
    assert result.to_dict()["selected_components"] == result.selected_components


def test_kfold_splits_are_disjoint_and_group_preserving() -> None:
    synthetic = generate_synthetic(90, seed=9, n_sites=5)
    groups = synthetic.groups
    for train_idx, test_idx in group_kfold_indices(groups, n_splits=4, seed=9):
        assert set(train_idx).isdisjoint(set(test_idx))
        assert train_idx.size + test_idx.size == groups.size
        train_groups = set(groups[train_idx])
        test_groups = set(groups[test_idx])
        assert train_groups.isdisjoint(test_groups)

    for train_idx, test_idx in kfold_indices(91, n_splits=5, seed=9):
        assert set(train_idx).isdisjoint(set(test_idx))
        assert train_idx.size + test_idx.size == 91


def test_plsr_save_load_roundtrip_and_tamper_detection(tmp_path) -> None:
    synthetic = generate_synthetic(150, seed=12, n_sites=5)
    X = synthetic.reflectance
    y = synthetic.target("clay")
    model = PLSRModel().fit(X, y, n_components=3)
    artifact, metadata = model.save(tmp_path / "model.npz")
    assert artifact.is_file() and metadata.is_file()
    sidecar = json.loads(metadata.read_text(encoding="utf-8"))
    assert sidecar["artifact"]["sha256"]
    assert sidecar["algorithm"] == "nipals_pls1"

    restored = PLSRModel.load(tmp_path / "model.npz")
    assert np.allclose(restored.predict(X), model.predict(X))
    assert restored.n_components_ == 3

    # Corrupt one byte and require a hash failure.
    payload = bytearray(artifact.read_bytes())
    payload[-1] ^= 0xFF
    artifact.write_bytes(bytes(payload))
    with pytest.raises(ValueError, match="SHA-256 mismatch"):
        PLSRModel.load(tmp_path / "model.npz")


def test_requesting_more_components_than_rank_fails() -> None:
    synthetic = generate_synthetic(120, seed=13, n_sites=4)
    with pytest.raises(ValueError, match="numerical rank"):
        PLSRModel().fit(
            synthetic.reflectance,
            synthetic.target("oc"),
            n_components=18,
        )
