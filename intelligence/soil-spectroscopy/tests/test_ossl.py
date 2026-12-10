"""OSSL/ICRAF loader behaviour, units, wavenumbers and provenance."""

from __future__ import annotations

import csv
import json
from pathlib import Path

import numpy as np
import pytest

from agrinex_soil.ossl import (
    OSSLFormatError,
    OSSLMetadataError,
    load_ossl_csv,
)

WAVELENGTHS = np.arange(350.0, 1000.0 + 1e-9, 10.0)


def _spectrum(scale: float = 1.0) -> list[float]:
    values = 0.20 + 0.0002 * (WAVELENGTHS - 350.0)
    return [float(value * scale) for value in values]


def _write_csv(
    path: Path,
    *,
    extra_headers: list[str],
    extra_rows: list[list[str]],
    spectral_headers: list[str] | None = None,
) -> Path:
    headers = list(extra_headers) + (
        spectral_headers if spectral_headers is not None else [str(int(w)) for w in WAVELENGTHS]
    )
    with path.open("w", encoding="utf-8", newline="") as handle:
        writer = csv.writer(handle)
        writer.writerow(headers)
        writer.writerows(extra_rows)
    return path


def _base_rows(spectra_scale: float = 1.0) -> tuple[list[str], list[list[str]]]:
    headers = ["scan_id", "dataset", "site", "OC_perc", "clay", "ph_h2o"]
    rows = []
    for index, (oc, clay, ph, site) in enumerate(
        [(1.2, 25.0, 6.4, "SITE-A"), (2.1, 33.0, 7.1, "SITE-B"), (0.8, 19.5, 5.9, "SITE-A")],
        start=1,
    ):
        rows.append(
            [
                f"S-{index}",
                "DSL",
                site,
                str(oc),
                str(clay),
                str(ph),
                *[f"{v:.8f}" for v in _spectrum(spectra_scale)],
            ]
        )
    return headers, rows


def test_load_well_formed_ossl_csv(tmp_path) -> None:
    headers, rows = _base_rows()
    path = _write_csv(tmp_path / "ossl.csv", extra_headers=headers, extra_rows=rows)
    data = load_ossl_csv(
        path,
        licence="CC-BY-4.0",
        version="2024.1",
        source_url="https://doi.org/10.5281/zenodo.5759693",
        dataset_name="ICRAF-test",
    )
    assert data.n_samples == 3
    assert data.spectra.shape == (3, WAVELENGTHS.size)
    assert data.wavelengths_nm[0] == 350.0
    assert data.wavelengths_nm[-1] == 1000.0
    assert set(data.targets) == {"oc", "clay", "ph"}
    assert np.allclose(data.target("oc"), [1.2, 2.1, 0.8])
    assert list(data.groups) == ["SITE-A", "SITE-B", "SITE-A"]
    assert data.target_spec("oc").unit == "%"
    assert data.target_spec("oc").basis == "dry_weight"
    metadata = data.metadata
    assert metadata.licence == "CC-BY-4.0"
    assert metadata.version == "2024.1"
    assert metadata.source_url.startswith("https://doi.org")
    assert len(metadata.file_sha256) == 64
    assert metadata.n_rows_loaded == 3
    assert metadata.n_rows_dropped_missing == 0
    assert metadata.spectral_unit_input == "wavelength"
    assert metadata.group_source == "group_column"
    payload = data.metadata_dict()
    json.dumps(payload, allow_nan=False)
    written = data.write_metadata(tmp_path / "metadata.json")
    assert written.is_file()


def test_missing_licence_or_version_fails(tmp_path) -> None:
    headers, rows = _base_rows()
    path = _write_csv(tmp_path / "ossl.csv", extra_headers=headers, extra_rows=rows)
    with pytest.raises(OSSLMetadataError, match="licence"):
        load_ossl_csv(path, licence="", version="2024.1")
    with pytest.raises(OSSLMetadataError, match="version"):
        load_ossl_csv(path, licence="CC-BY-4.0", version="unknown")


def test_bare_ph_requires_explicit_basis(tmp_path) -> None:
    headers = ["scan_id", "dataset", "site", "OC_perc", "clay", "pH"]
    rows = []
    for index, (oc, clay, ph) in enumerate([(1.2, 25.0, 6.4), (2.1, 33.0, 7.1)], start=1):
        rows.append(
            [
                f"S-{index}",
                "DSL",
                "SITE-A",
                str(oc),
                str(clay),
                str(ph),
                *[f"{v:.8f}" for v in _spectrum()],
            ]
        )
    path = _write_csv(tmp_path / "ph.csv", extra_headers=headers, extra_rows=rows)
    with pytest.raises(OSSLFormatError, match="water or CaCl2"):
        load_ossl_csv(path, licence="CC-BY-4.0", version="1")
    data = load_ossl_csv(
        path,
        licence="CC-BY-4.0",
        version="1",
        target_specs={
            "ph": {
                "unit": "pH",
                "basis": "water_suspension_1:2.5",
                "reference_method": "electrode",
            }
        },
    )
    assert data.target_spec("ph").basis == "water_suspension_1:2.5"
    assert data.target_spec("ph").reference_method == "electrode"


def test_custom_target_without_unit_basis_fails(tmp_path) -> None:
    headers, rows = _base_rows()
    path = _write_csv(tmp_path / "ossl.csv", extra_headers=headers, extra_rows=rows)
    with pytest.raises(OSSLFormatError, match="unit/basis"):
        load_ossl_csv(
            path,
            licence="CC-BY-4.0",
            version="1",
            target_columns={"my_soc": "OC_perc"},
        )
    data = load_ossl_csv(
        path,
        licence="CC-BY-4.0",
        version="1",
        target_columns={"my_soc": "OC_perc"},
        target_specs={"my_soc": {"unit": "%", "basis": "dry_weight"}},
    )
    assert data.target_spec("my_soc").parameter_id == "my_soc"
    assert np.allclose(data.target("my_soc"), [1.2, 2.1, 0.8])


def test_wavenumber_axis_is_converted_and_sorted(tmp_path) -> None:
    headers = ["scan_id", "dataset", "site", "OC_perc"]
    rows = []
    wavenumbers = 1.0e7 / WAVELENGTHS
    order = np.argsort(-wavenumbers)  # descending wavenumber = ascending wavelength
    spectral_headers = [f"wavenumber_{wavenumbers[i]:.2f}" for i in order]
    spectra = [_spectrum(1.0)]
    for index in range(2):
        rows.append(
            [
                f"W-{index}",
                "MIR",
                "SITE-A",
                str(1.0 + index),
                *[f"{spectra[0][i]:.8f}" for i in order],
            ]
        )
    path = _write_csv(
        tmp_path / "wavenumber.csv",
        extra_headers=headers,
        extra_rows=rows,
        spectral_headers=spectral_headers,
    )
    data = load_ossl_csv(path, licence="CC-BY-4.0", version="1")
    assert data.metadata.spectral_unit_input == "wavenumber"
    assert np.allclose(data.wavelengths_nm, WAVELENGTHS)
    assert np.allclose(data.spectra[0], _spectrum(1.0))


def test_missing_values_are_dropped_transparently(tmp_path) -> None:
    headers, rows = _base_rows()
    rows[1][3] = ""  # missing OC_perc
    path = _write_csv(tmp_path / "missing.csv", extra_headers=headers, extra_rows=rows)
    data = load_ossl_csv(path, licence="CC-BY-4.0", version="1")
    assert data.n_samples == 2
    assert data.metadata.n_rows_read == 3
    assert data.metadata.n_rows_dropped_missing == 1
    with pytest.raises(OSSLFormatError, match="missing|non-numeric"):
        load_ossl_csv(
            path, licence="CC-BY-4.0", version="1", drop_missing=False
        )


def test_spectra_scale_is_rejected_in_strict_mode(tmp_path) -> None:
    headers, rows = _base_rows(spectra_scale=100.0)
    path = _write_csv(tmp_path / "scaled.csv", extra_headers=headers, extra_rows=rows)
    with pytest.raises(OSSLFormatError, match="outside"):
        load_ossl_csv(path, licence="CC-BY-4.0", version="1")
    data = load_ossl_csv(
        path, licence="CC-BY-4.0", version="1", strict_spectra=False
    )
    assert data.n_samples == 3
    assert any("strict_spectra" in warning for warning in data.metadata.warnings)


def test_explicit_column_map_and_wavelength_filter(tmp_path) -> None:
    headers = ["SampleCode", "Dataset", "Site", "Corg"]
    rows = []
    for index in range(3):
        rows.append(
            [
                f"X-{index}",
                "DSL",
                "SITE-A",
                str(1.0 + index),
                *[f"{v:.8f}" for v in _spectrum()],
            ]
        )
    path = _write_csv(
        tmp_path / "mapped.csv", extra_headers=headers, extra_rows=rows
    )
    data = load_ossl_csv(
        path,
        licence="CC-BY-4.0",
        version="1",
        column_map={
            "scan_id": "SampleCode",
            "dataset": "Dataset",
            "group": "Site",
            "target:oc": "Corg",
        },
        wavelength_range_nm=(400.0, 500.0),
    )
    assert list(data.scan_ids) == ["X-0", "X-1", "X-2"]
    assert data.n_wavelengths == 11
    assert data.wavelengths_nm[0] == 400.0
    assert data.wavelengths_nm[-1] == 500.0
    assert data.metadata.group_source == "group_column"


def test_duplicate_scan_ids_are_rejected(tmp_path) -> None:
    headers, rows = _base_rows()
    rows[1][0] = rows[0][0]
    path = _write_csv(tmp_path / "dupes.csv", extra_headers=headers, extra_rows=rows)
    with pytest.raises(OSSLFormatError, match="duplicate scan_id"):
        load_ossl_csv(path, licence="CC-BY-4.0", version="1")
