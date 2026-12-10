"""Shared test configuration and synthetic fixtures."""

from __future__ import annotations

import sys
from pathlib import Path

PACKAGE_ROOT = Path(__file__).resolve().parents[1]
SRC = PACKAGE_ROOT / "src"
if str(SRC) not in sys.path:
    sys.path.insert(0, str(SRC))

REPO_ROOT = Path(__file__).resolve().parents[3]
PROTOCOL_SCHEMAS = REPO_ROOT / "protocol" / "schemas"

import numpy as np
import pytest

from agrinex_soil.simulate import SyntheticDataset, generate_synthetic


@pytest.fixture(scope="session")
def synthetic() -> SyntheticDataset:
    """Small noise-free synthetic set with known linear targets."""
    return generate_synthetic(240, seed=7, n_sites=6)


@pytest.fixture()
def synthetic_small() -> SyntheticDataset:
    return generate_synthetic(120, seed=11, n_sites=5)
