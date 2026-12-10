"""End-to-end CLI smoke test with deterministic synthetic data."""

from __future__ import annotations

import json

from agrinex_soil.cli import main


def test_cli_simulate_train_evaluate_export_validate(tmp_path) -> None:
    simulated = tmp_path / "simulated"
    assert (
        main(
            [
                "simulate",
                "--out",
                str(simulated),
                "--n-samples",
                "64",
                "--n-sites",
                "4",
                "--seed",
                "42",
            ]
        )
        == 0
    )
    assert (simulated / "synthetic_bands.csv").is_file()
    metadata = json.loads(
        (simulated / "synthetic_metadata.json").read_text(encoding="utf-8")
    )
    assert metadata["synthetic"] is True
    assert "SYNTHETIC" in metadata["warning"]

    run = tmp_path / "run"
    assert (
        main(
            [
                "train",
                "--synthetic",
                "--target",
                "oc",
                "--out",
                str(run),
                "--n-samples",
                "160",
                "--n-sites",
                "8",
                "--seed",
                "42",
                "--cv",
                "3",
                "--max-components",
                "6",
                "--test-fraction",
                "0.25",
            ]
        )
        == 0
    )
    for name in ("manifest.json", "model.npz", "model.json", "evaluation.json", "dataset_card.json"):
        assert (run / name).is_file(), name

    manifest = json.loads((run / "manifest.json").read_text(encoding="utf-8"))
    evaluation = json.loads((run / "evaluation.json").read_text(encoding="utf-8"))
    assert manifest["training"]["datasets"][0]["license"].startswith("LicenseRef-Synthetic")
    assert manifest["metrics"]["n_test"] == evaluation["evaluation"]["n_test"]
    assert manifest["metrics"]["r2"] == evaluation["evaluation"]["metrics"]["r2"]
    assert manifest["domain"]["method"] == "mahalanobis"
    assert len(manifest["artifacts"]["sha256"]) == 64
    assert any("SYNTHETIC" in item for item in manifest["limitations"])

    assert (
        main(
            [
                "validate-manifest",
                "--manifest",
                str(run / "manifest.json"),
            ]
        )
        == 0
    )

    assert (
        main(
            [
                "evaluate",
                "--model",
                str(run),
                "--synthetic",
                "--seed",
                "42",
            ]
        )
        == 0
    )

    exported = tmp_path / "export"
    assert (
        main(
            [
                "export",
                "--run",
                str(run),
                "--out",
                str(exported),
            ]
        )
        == 0
    )
    assert (exported / "manifest.json").is_file()
    assert (exported / "model.npz").is_file()
    export_manifest = json.loads(
        (exported / "export-manifest.json").read_text(encoding="utf-8")
    )
    assert export_manifest["model_id"] == manifest["model_id"]
    assert "manifest.json" in export_manifest["files"]
    assert "model.npz" in export_manifest["files"]
