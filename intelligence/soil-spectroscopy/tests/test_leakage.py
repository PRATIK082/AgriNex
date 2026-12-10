"""No-leakage tests: test data must not influence any fitted statistic."""

from __future__ import annotations

import numpy as np

from agrinex_soil.evaluate import grouped_train_test_split, train_test_evaluate
from agrinex_soil.plsr import PLSRModel
from agrinex_soil.preprocess import SpectralPreprocessor
from agrinex_soil.simulate import generate_synthetic


def test_grouped_split_never_splits_a_site() -> None:
    synthetic = generate_synthetic(150, seed=21, n_sites=6)
    for seed in range(10):
        train_idx, test_idx = grouped_train_test_split(
            synthetic.groups, test_fraction=0.3, seed=seed
        )
        train_groups = set(synthetic.groups[train_idx])
        test_groups = set(synthetic.groups[test_idx])
        assert train_groups.isdisjoint(test_groups)
        assert train_idx.size + test_idx.size == synthetic.n_samples


def test_test_labels_do_not_influence_training_or_preprocessing() -> None:
    synthetic = generate_synthetic(180, seed=22, n_sites=5)
    X = synthetic.reflectance
    y = synthetic.target("oc")
    groups = synthetic.groups

    first = train_test_evaluate(
        X,
        y,
        groups=groups,
        wavelengths_nm=synthetic.wavelengths_nm,
        seed=22,
        preprocessor=SpectralPreprocessor(msc=True),
        cv=4,
        max_components=6,
        test_fraction=0.25,
    )

    # Preprocessing and domain statistics must equal training-only fits.
    train_idx = first.train_indices
    trained_reference = first.preprocessor.msc_.reference_
    assert np.allclose(trained_reference, X[train_idx].mean(axis=0))
    assert first.domain_gate is not None
    assert np.allclose(first.domain_gate.mean_, X[train_idx].mean(axis=0))

    # Permuting held-out labels must not change coefficients or train metrics.
    permuted_y = y.copy()
    permuted_y[first.test_indices] = np.random.default_rng(999).permutation(
        y[first.test_indices]
    )
    second = train_test_evaluate(
        X,
        permuted_y,
        groups=groups,
        wavelengths_nm=synthetic.wavelengths_nm,
        seed=22,
        preprocessor=SpectralPreprocessor(msc=True),
        cv=4,
        max_components=6,
        test_fraction=0.25,
    )

    assert np.array_equal(first.train_indices, second.train_indices)
    assert np.array_equal(first.test_indices, second.test_indices)
    assert np.allclose(first.model.coef_, second.model.coef_, atol=0, rtol=0)
    assert first.model.intercept_ == second.model.intercept_
    assert first.train_metrics.rmse == second.train_metrics.rmse
    assert first.n_components == second.n_components

    # Changing test features/test labels may change test metrics, but not the
    # fitted model. This is the key separation.
    assert first.metrics.rmse != second.metrics.rmse or first.metrics.bias != second.metrics.bias


def test_saved_model_is_independent_of_validation_data(tmp_path) -> None:
    synthetic = generate_synthetic(120, seed=23, n_sites=4)
    X = synthetic.reflectance
    y = synthetic.target("ph")
    train_idx, _ = grouped_train_test_split(synthetic.groups, seed=23)
    model = PLSRModel().fit(
        X[train_idx],
        y[train_idx],
        n_components="auto",
        groups=synthetic.groups[train_idx],
        cv=4,
        seed=23,
        max_components=5,
    )
    model.save(tmp_path / "model.npz")
    loaded = PLSRModel.load(tmp_path / "model.npz")
    assert np.array_equal(loaded.coef_, model.coef_)
    assert loaded.intercept_ == model.intercept_
