"""Metric, split, subgroup and permutation-test behaviour."""

from __future__ import annotations

import json

import numpy as np

from agrinex_soil.evaluate import (
    grouped_train_test_split,
    permutation_test,
    random_train_test_split,
    regression_metrics,
    subgroup_metrics,
)


def test_perfect_prediction_metrics() -> None:
    truth = np.array([1.0, 2.0, 3.0, 4.0])
    metrics = regression_metrics(truth, truth.copy())
    assert metrics.r2 == 1.0
    assert metrics.rmse == 0.0
    assert metrics.mae == 0.0
    assert metrics.bias == 0.0
    assert metrics.rpd is None  # undefined at machine-perfect fit
    assert metrics.n == 4
    json.dumps(metrics.to_dict(), allow_nan=False)


def test_bias_and_residual_summary() -> None:
    truth = np.array([1.0, 2.0, 3.0, 4.0])
    prediction = truth + 0.5
    metrics = regression_metrics(truth, prediction)
    assert metrics.bias == 0.5
    assert metrics.rmse == 0.5
    assert metrics.mae == 0.5
    assert metrics.residual_summary["mean"] == 0.5
    assert metrics.residual_summary["sd"] == 0.0


def test_subgroup_metrics_cover_each_group() -> None:
    truth = np.array([0.1, 0.2, 0.3, 0.4, 0.5, 0.6])
    prediction = truth + np.array([0.0, 0.0, 0.1, 0.1, 0.2, 0.2])
    groups = np.array(["A", "A", "B", "B", "C", "C"])
    result = subgroup_metrics(truth, prediction, groups)
    assert set(result) == {"A", "B", "C"}
    assert result["A"].rmse == 0.0
    assert result["B"].rmse > 0
    assert result["C"].n == 2


def test_splits_are_deterministic_and_non_empty() -> None:
    groups = np.repeat(["site-1", "site-2", "site-3", "site-4"], 10)
    train_a, test_a = grouped_train_test_split(groups, test_fraction=0.3, seed=5)
    train_b, test_b = grouped_train_test_split(groups, test_fraction=0.3, seed=5)
    assert np.array_equal(train_a, train_b)
    assert np.array_equal(test_a, test_b)
    assert set(groups[train_a]).isdisjoint(set(groups[test_a]))
    assert train_a.size and test_a.size

    train_c, test_c = random_train_test_split(43, test_fraction=0.2, seed=5)
    assert train_c.size + test_c.size == 43
    assert set(train_c).isdisjoint(set(test_c))


def test_permutation_test_detects_association() -> None:
    rng = np.random.default_rng(31)
    truth = rng.normal(size=60)
    prediction = truth + rng.normal(0, 0.05, size=60)
    result = permutation_test(truth, prediction, n_permutations=199, seed=31)
    assert result.observed > 0.9
    assert result.p_value < 0.05
    json.dumps(result.to_dict(), allow_nan=False)
