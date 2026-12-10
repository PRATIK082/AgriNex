"""Applicability-domain status and abstention tests."""

from __future__ import annotations

import numpy as np

from agrinex_soil.domain import (
    DomainGate,
    IN_DOMAIN,
    OUT_OF_DOMAIN,
    UNKNOWN,
    abstention_required,
)
from agrinex_soil.simulate import generate_synthetic


def test_domain_gate_in_and_far_out() -> None:
    synthetic = generate_synthetic(180, seed=15, n_sites=5)
    X = synthetic.reflectance
    gate = DomainGate(coverage=0.95).fit(X, wavelengths_nm=synthetic.wavelengths_nm)

    distances = gate.distances(X)
    centre_sample = X[int(np.argmin(distances))]
    inside = gate.check(centre_sample)
    assert inside.status == IN_DOMAIN
    assert not inside.abstain
    assert inside.mahalanobis_distance is not None

    far = np.full(18, 5.0)
    outside = gate.check(far)
    assert outside.status == OUT_OF_DOMAIN
    assert outside.abstain
    assert abstention_required(outside)
    assert outside.range_violations
    assert outside.threshold is not None

    # A non-finite spectrum is unknown, never a prediction.
    broken = centre_sample.copy()
    broken[3] = np.nan
    unknown = gate.check(broken)
    assert unknown.status == UNKNOWN
    assert unknown.abstain


def test_domain_gate_unfitted_and_batch_statuses() -> None:
    gate = DomainGate()
    result = gate.check(np.zeros(18))
    assert result.status == UNKNOWN
    assert result.abstain

    synthetic = generate_synthetic(60, seed=16, n_sites=3)
    gate.fit(synthetic.reflectance)
    batch = gate.check_many(synthetic.reflectance[:10])
    assert len(batch) == 10
    assert all(item.status in {IN_DOMAIN, OUT_OF_DOMAIN, UNKNOWN} for item in batch)
    summary = gate.summary()
    assert summary["method"] == "mahalanobis"
    assert 0.0 <= summary["coverage_train"] <= 1.0


def test_domain_state_dict_roundtrip() -> None:
    synthetic = generate_synthetic(80, seed=17, n_sites=4)
    gate = DomainGate(coverage=0.95).fit(synthetic.reflectance)
    restored = DomainGate.from_state_dict(gate.state_dict())
    sample = synthetic.reflectance[0]
    assert restored.check(sample).status == gate.check(sample).status
    assert restored.summary()["threshold"] == gate.summary()["threshold"]
