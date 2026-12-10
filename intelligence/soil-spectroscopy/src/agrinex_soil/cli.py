"""Command line interface for the AgriNex 18-band soil spectroscopy package.

Subcommands
-----------
``simulate``
    Write a clearly labelled synthetic 18-band data set.
``train``
    Train PLSR on synthetic or convolved OSSL data, hold out a split, and write
    a model, evaluation and protocol manifest.
``evaluate``
    Re-evaluate a saved model on its saved holdout split.
``export``
    Assemble a hash-verified portable model bundle.
``validate-manifest``
    Validate a manifest against ``protocol/schemas/model-manifest.json``.

All randomness is seeded.  Real-world metrics are never fabricated: ``train``
reports exactly the numbers from the run, and synthetic runs remain labelled
synthetic throughout the manifest and evaluation files.
"""

from __future__ import annotations

import argparse
import csv
import json
import shutil
import sys
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Mapping, Sequence

import numpy as np

from .channels import CHANNEL_CENTERS_NM
from .domain import DomainGate
from .evaluate import (
    RegressionMetrics,
    grouped_train_test_split,
    random_train_test_split,
    regression_metrics,
    subgroup_metrics,
    train_test_evaluate,
)
from .manifest import (
    ManifestValidationError,
    build_manifest,
    read_manifest,
    sha256_file,
    validate_manifest,
    validate_manifest_file,
    verify_artifact,
    write_manifest,
)
from .ossl import OSSLData, load_ossl_csv
from .plsr import PLSRModel
from .preprocess import SpectralPreprocessor
from .simulate import (
    SyntheticDataset,
    generate_synthetic,
    simulate_scan,
    synthetic_csv_rows,
)

_PACKAGE_WARNING = (
    "18-band AS7265x estimates are screening values, not laboratory "
    "measurements. Confirm decisions with accredited laboratory methods."
)


def _utc_now() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def _write_json(path: str | Path, payload: Mapping[str, Any]) -> Path:
    destination = Path(path)
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(
        json.dumps(
            payload,
            indent=2,
            sort_keys=True,
            ensure_ascii=False,
            allow_nan=False,
        )
        + "\n",
        encoding="utf-8",
        newline="\n",
    )
    return destination


def _ensure_output_dir(path: str | Path, *, force: bool) -> Path:
    destination = Path(path)
    if destination.exists() and not destination.is_dir():
        raise ValueError(f"output path is not a directory: {destination}")
    if destination.is_dir() and any(destination.iterdir()) and not force:
        raise FileExistsError(
            f"output directory is not empty: {destination}; pass --force to overwrite"
        )
    destination.mkdir(parents=True, exist_ok=True)
    return destination


def _require_dataset_metadata(args: argparse.Namespace) -> tuple[str, str, str | None]:
    licence = getattr(args, "licence", None)
    version = getattr(args, "dataset_version", None)
    if not licence or not str(licence).strip():
        raise ValueError("--licence is required for an OSSL/ICRAF dataset")
    if not version or not str(version).strip():
        raise ValueError("--dataset-version is required for an OSSL/ICRAF dataset")
    return str(licence), str(version), getattr(args, "source_url", None)


@dataclass
class PreparedData:
    X: np.ndarray
    y: np.ndarray
    groups: np.ndarray
    wavelengths_nm: np.ndarray
    target_name: str
    target: dict[str, str]
    dataset: dict[str, Any]
    synthetic: bool
    simulation: str
    data_seed: int


def _target_spec_from_args(args: argparse.Namespace) -> dict[str, Any] | None:
    unit = getattr(args, "target_unit", None)
    basis = getattr(args, "target_basis", None)
    method = getattr(args, "target_reference_method", None)
    if unit is None and basis is None and method is None:
        return None
    if not unit or not basis:
        raise ValueError(
            "--target-unit and --target-basis must be supplied together; "
            "the loader will not guess units"
        )
    spec: dict[str, Any] = {"unit": str(unit), "basis": str(basis)}
    if method:
        spec["reference_method"] = str(method)
    return spec


def _prepare_data(
    args: argparse.Namespace,
    *,
    target_name: str,
    data_seed: int,
) -> PreparedData:
    noise_sd = 0.0 if args.noise_sd is None else float(args.noise_sd)
    gain_drift = 0.0 if args.gain_drift is None else float(args.gain_drift)
    target_noise = 0.0 if args.target_noise is None else float(args.target_noise)
    if noise_sd < 0 or gain_drift != gain_drift or target_noise < 0:
        raise ValueError("noise and target noise must be >= 0; gain drift must be finite")

    if args.synthetic:
        n_samples = 600 if args.n_samples is None else int(args.n_samples)
        n_sites = 8 if args.n_sites is None else int(args.n_sites)
        dataset = generate_synthetic(
            n_samples,
            seed=int(data_seed),
            n_sites=n_sites,
            noise_sd=noise_sd,
            gain_drift=gain_drift,
            target_noise=target_noise,
        )
        if target_name not in dataset.targets:
            raise ValueError(
                f"synthetic target {target_name!r} not available; choose "
                + ", ".join(sorted(dataset.targets))
            )
        spec = dataset.target_spec(target_name)
        target = {
            "parameter_id": dataset.parameter_id(target_name),
            "unit": spec["unit"],
            "basis": spec["basis"],
        }
        simulation = (
            "as7265x_response_v1"
            f"(noise_sd={noise_sd:g},gain_drift={gain_drift:g},"
            f"target_noise={target_noise:g},site_effect_sd=0)"
        )
        return PreparedData(
            X=np.asarray(dataset.reflectance, dtype=float),
            y=np.asarray(dataset.target(target_name), dtype=float),
            groups=np.asarray(dataset.groups),
            wavelengths_nm=np.asarray(dataset.wavelengths_nm, dtype=float),
            target_name=target_name,
            target=target,
            dataset=dict(dataset.metadata),
            synthetic=True,
            simulation=simulation,
            data_seed=int(data_seed),
        )

    if not args.dataset:
        raise ValueError("provide --dataset PATH or --synthetic")
    if target_noise != 0:
        raise ValueError("--target-noise applies only to synthetic data")
    licence, version, source_url = _require_dataset_metadata(args)
    target_column = getattr(args, "target_column", None)
    target_columns = {target_name: target_column} if target_column else None
    target_spec = _target_spec_from_args(args)
    target_specs = {target_name: target_spec} if target_spec is not None else None
    loaded: OSSLData = load_ossl_csv(
        args.dataset,
        licence=licence,
        version=version,
        source_url=source_url,
        dataset_name=getattr(args, "dataset_name", None),
        target_columns=target_columns,
        target_specs=target_specs,
        require_targets=True,
    )
    if target_name not in loaded.targets:
        available = ", ".join(sorted(loaded.targets)) or "<none>"
        raise ValueError(
            f"target {target_name!r} not found in dataset; available: {available}. "
            "Use --target-column to map it explicitly."
        )
    y = loaded.target(target_name)
    # OSSL spectra are continuous; the only legitimate route to 18 bands is the
    # channel convolution.  No raw OSSL model is applied to the device data.
    X = simulate_scan(
        loaded.wavelengths_nm,
        loaded.spectra,
        noise_sd=noise_sd,
        gain_drift=gain_drift,
        seed=int(data_seed),
    )
    spec = loaded.target_spec(target_name)
    target = {
        "parameter_id": spec.parameter_id,
        "unit": spec.unit,
        "basis": spec.basis,
    }
    simulation = (
        "as7265x_response_v1"
        f"(noise_sd={noise_sd:g},gain_drift={gain_drift:g})"
    )
    return PreparedData(
        X=np.asarray(X, dtype=float),
        y=np.asarray(y, dtype=float),
        groups=np.asarray(loaded.groups),
        wavelengths_nm=np.asarray(CHANNEL_CENTERS_NM, dtype=float),
        target_name=target_name,
        target=target,
        dataset=loaded.metadata_dict(),
        synthetic=False,
        simulation=simulation,
        data_seed=int(data_seed),
    )


def _limitations(target_name: str, *, synthetic: bool, grouped: bool) -> list[str]:
    limitations = [
        "18 broad AS7265x channels (~20 nm FWHM, 410-940 nm) are a lossy "
        "projection of continuous Vis-NIR spectra; do not report laboratory accuracy.",
        _PACKAGE_WARNING,
        "Applicability domain is fitted on the training set; out-of-domain "
        "spectra must abstain rather than return a value.",
    ]
    if synthetic:
        limitations.extend(
            [
                "SYNTHETIC pipeline-validation data only: metrics measure code "
                "behaviour, not soil prediction performance.",
                "Do not deploy a model trained on synthetic data; replace it with "
                "OSSL/local calibration and paired laboratory validation (gate G4).",
            ]
        )
    else:
        limitations.append(
            "Metrics come from convolved OSSL spectra and exclude real-device "
            "illumination geometry, sample moisture, packing and drift."
        )
    if target_name == "oc":
        limitations.append(
            "Soil organic carbon has a weak, indirect Vis-NIR signal; performance "
            "is strongly soil- and site-specific."
        )
    elif target_name == "clay":
        limitations.append(
            "Diagnostic clay features (e.g. 1400/2200 nm) lie outside 410-940 nm; "
            "18-band clay estimates are weak screening proxies at best."
        )
    elif target_name == "ph":
        limitations.append(
            "pH has no direct Vis-NIR absorption; any 18-band pH model is an "
            "indirect, site-specific correlation, not a physical measurement."
        )
    if not grouped:
        limitations.append(
            "Holdout split was random rather than grouped by site; results may be "
            "optimistic if repeated scans/samples share a site."
        )
    return limitations


def _default_model_id(target_name: str, *, synthetic: bool) -> str:
    prefix = "synthetic" if synthetic else "osl18"
    return f"{prefix}-{target_name}-v1"


def _extract_metrics(metrics: RegressionMetrics) -> dict[str, Any]:
    return {
        "r2": metrics.r2,
        "rmse": metrics.rmse,
        "bias": metrics.bias,
        "rpd": metrics.rpd,
        "n_test": metrics.n,
    }


# --------------------------------------------------------------- subcommands
def cmd_simulate(args: argparse.Namespace) -> int:
    out = _ensure_output_dir(args.out, force=args.force)
    dataset = generate_synthetic(
        args.n_samples,
        seed=args.seed,
        n_sites=args.n_sites,
        noise_sd=args.noise_sd,
        gain_drift=args.gain_drift,
        target_noise=args.target_noise,
    )
    header, rows = synthetic_csv_rows(dataset)
    csv_path = out / "synthetic_bands.csv"
    with csv_path.open("w", encoding="utf-8", newline="") as handle:
        writer = csv.writer(handle)
        writer.writerow(header)
        writer.writerows(rows)
    metadata_path = _write_json(out / "synthetic_metadata.json", dataset.metadata)
    print(
        json.dumps(
            {
                "status": "ok",
                "synthetic": True,
                "warning": dataset.metadata["warning"],
                "n_samples": dataset.n_samples,
                "n_sites": args.n_sites,
                "seed": args.seed,
                "files": [str(csv_path), str(metadata_path)],
            },
            indent=2,
            sort_keys=True,
        )
    )
    return 0


def cmd_train(args: argparse.Namespace) -> int:
    if args.snv and args.msc:
        raise ValueError("choose --snv or --msc, not both")
    out = _ensure_output_dir(args.out, force=args.force)
    prepared = _prepare_data(
        args, target_name=args.target, data_seed=int(args.seed)
    )
    if prepared.X.shape[0] < 20:
        raise ValueError("at least 20 samples are required for a manifest")
    preprocessor = SpectralPreprocessor(
        sg_window=args.sg_window,
        sg_polyorder=args.sg_polyorder,
        sg_deriv=args.sg_deriv,
        snv=args.snv,
        msc=args.msc,
    )
    result = train_test_evaluate(
        prepared.X,
        prepared.y,
        groups=prepared.groups,
        wavelengths_nm=prepared.wavelengths_nm,
        test_fraction=args.test_fraction,
        seed=args.seed,
        preprocessor=preprocessor,
        max_components=args.max_components,
        cv=args.cv,
        scale=args.scale,
        remove_outliers=args.remove_outliers,
        domain_gate=True,
        domain_coverage=args.domain_coverage,
        domain_threshold=args.domain_threshold,
        domain_range_margin=args.domain_range_margin,
    )
    if result.metrics.r2 is None:
        raise ValueError("held-out R2 is undefined (constant target); refusing manifest")
    if result.n_train < 20:
        raise ValueError(
            f"manifest requires >=20 training samples; this run has {result.n_train}"
        )
    limitations = _limitations(
        prepared.target_name, synthetic=prepared.synthetic, grouped=result.grouped
    )
    model_id = args.model_id or _default_model_id(
        prepared.target_name, synthetic=prepared.synthetic
    )
    created_at = args.created_at
    split_metadata = {
        "seed": int(result.seed),
        "test_fraction": float(result.test_fraction),
        "grouped": bool(result.grouped),
        "n_train": int(result.n_train),
        "n_test": int(result.n_test),
        "train_indices": [int(i) for i in result.train_indices],
        "test_indices": [int(i) for i in result.test_indices],
    }
    model_metadata = {
        "model_id": model_id,
        "target_name": prepared.target_name,
        "target": prepared.target,
        "synthetic": prepared.synthetic,
        "dataset": prepared.dataset,
        "simulation": prepared.simulation,
        "split": split_metadata,
        "preprocessor": result.preprocessor.state_dict(),
        "domain": (
            None if result.domain_gate is None else result.domain_gate.state_dict()
        ),
        "data_seed": int(prepared.data_seed),
        "noise_sd": 0.0 if args.noise_sd is None else float(args.noise_sd),
        "gain_drift": 0.0 if args.gain_drift is None else float(args.gain_drift),
        "target_noise": (
            0.0 if args.target_noise is None else float(args.target_noise)
        ),
        "limitations": limitations,
    }
    model_path, model_metadata_path = result.model.save(
        out / "model.npz",
        extra_metadata=model_metadata,
        created_at_utc=created_at,
    )
    manifest = build_manifest(
        model_id=model_id,
        model_version=args.model_version,
        target=prepared.target,
        preprocessing=result.preprocessor_steps,
        algorithm="nipals_pls1",
        datasets=[
            {
                "name": prepared.dataset["name"],
                "license": prepared.dataset["licence"],
                "version": prepared.dataset["version"],
                **(
                    {"url": prepared.dataset["source_url"]}
                    if prepared.dataset.get("source_url")
                    else {}
                ),
            }
        ],
        simulation=prepared.simulation,
        n_samples=result.n_train,
        split=(
            "grouped_by_site_or_dataset" if result.grouped else "random_holdout"
        ),
        metrics=_extract_metrics(result.metrics),
        domain={
            "method": "mahalanobis",
            "threshold": float(result.domain_gate.threshold_),
            "coverage_train": float(result.domain_gate.coverage_train_),
        },
        coefficients=model_path.name,
        artifact_path=model_path,
        limitations=limitations,
        created_at_utc=created_at,
    )
    manifest_path = write_manifest(manifest, out / "manifest.json")
    dataset_card_path = _write_json(out / "dataset_card.json", prepared.dataset)
    evaluation_payload = {
        "model_id": model_id,
        "model_version": args.model_version,
        "synthetic": prepared.synthetic,
        "target": prepared.target,
        "target_name": prepared.target_name,
        "dataset": prepared.dataset,
        "simulation": prepared.simulation,
        "evaluation": result.to_dict(),
        "limitations": limitations,
        "metrics_note": (
            "SYNTHETIC pipeline-validation metrics; not soil prediction accuracy."
            if prepared.synthetic
            else "Held-out metrics on convolved OSSL spectra; not device accuracy."
        ),
    }
    evaluation_path = _write_json(out / "evaluation.json", evaluation_payload)
    print(
        json.dumps(
            {
                "status": "ok",
                "synthetic": prepared.synthetic,
                "model_id": model_id,
                "target": prepared.target,
                "n_components": result.n_components,
                "n_train": result.n_train,
                "n_test": result.n_test,
                "metrics": result.metrics.to_dict(),
                "cv_selected": (
                    result.cv.selected_components if result.cv is not None else None
                ),
                "files": [
                    str(model_path),
                    str(model_metadata_path),
                    str(manifest_path),
                    str(evaluation_path),
                    str(dataset_card_path),
                ],
            },
            indent=2,
            sort_keys=True,
        )
    )
    return 0


def _read_model_sidecar(path: Path) -> dict[str, Any]:
    metadata_path = path / "model.json" if path.is_dir() else path.with_suffix(".json")
    return json.loads(metadata_path.read_text(encoding="utf-8"))


def cmd_evaluate(args: argparse.Namespace) -> int:
    model_path_input = Path(args.model)
    model = PLSRModel.load(model_path_input)
    sidecar = _read_model_sidecar(model_path_input)
    extra = sidecar.get("metadata", {})
    if not extra:
        raise ValueError(
            "saved model has no training metadata; retrain with this CLI version"
        )
    saved_target_name = extra.get("target_name")
    if not saved_target_name:
        raise ValueError("saved model metadata is missing target_name")
    if args.target is not None and args.target != saved_target_name:
        raise ValueError(
            f"--target {args.target!r} does not match the model target "
            f"{saved_target_name!r}"
        )
    saved_split = extra.get("split", {})
    data_seed = int(extra.get("data_seed", saved_split.get("seed", 42)))
    if args.seed is not None and args.seed != data_seed:
        raise ValueError(
            "evaluate must use the training data seed to reconstruct the same "
            f"data (saved={data_seed}, requested={args.seed})"
        )

    # Reconstruction hints for synthetic data and convolution noise.
    args.target = saved_target_name
    if args.synthetic:
        dataset_meta = extra.get("dataset", {})
        if args.n_samples is None:
            args.n_samples = int(dataset_meta.get("n_samples", 600))
        if args.n_sites is None:
            args.n_sites = int(dataset_meta.get("n_sites", 8))
        if args.noise_sd is None:
            args.noise_sd = float(extra.get("noise_sd", 0.0))
        if args.gain_drift is None:
            args.gain_drift = float(extra.get("gain_drift", 0.0))
        if args.target_noise is None:
            args.target_noise = float(extra.get("target_noise", 0.0))
    else:
        if args.noise_sd is None:
            args.noise_sd = float(extra.get("noise_sd", 0.0))
        if args.gain_drift is None:
            args.gain_drift = float(extra.get("gain_drift", 0.0))
        if args.target_noise is None:
            args.target_noise = 0.0

    prepared = _prepare_data(args, target_name=saved_target_name, data_seed=data_seed)
    if prepared.synthetic != bool(extra.get("synthetic", prepared.synthetic)):
        raise ValueError(
            "data source type does not match the model training metadata "
            f"(model synthetic={extra.get('synthetic')}, requested synthetic={prepared.synthetic})"
        )
    if prepared.target != extra.get("target"):
        raise ValueError(
            "target unit/basis resolved from the current data source does not "
            f"match the training metadata: {prepared.target} != {extra.get('target')}"
        )
    saved_dataset = extra.get("dataset", {})
    if not prepared.synthetic:
        saved_hash = saved_dataset.get("file_sha256")
        current_hash = prepared.dataset.get("file_sha256")
        if saved_hash and current_hash and saved_hash != current_hash:
            if not args.allow_dataset_mismatch:
                raise ValueError(
                    "dataset file hash differs from the training dataset; pass "
                    "--allow-dataset-mismatch only for a deliberate transfer test"
                )
        if prepared.dataset.get("n_rows_loaded") != saved_dataset.get("n_rows_loaded"):
            raise ValueError("dataset row count differs from the training dataset")

    test_indices = saved_split.get("test_indices")
    if args.resplit or not test_indices:
        split_seed = int(saved_split.get("seed", 42))
        test_fraction = float(saved_split.get("test_fraction", 0.25))
        if args.resplit_seed is not None:
            split_seed = int(args.resplit_seed)
        if args.resplit_fraction is not None:
            test_fraction = float(args.resplit_fraction)
        if bool(saved_split.get("grouped", True)):
            _, test_idx = grouped_train_test_split(
                prepared.groups, test_fraction=test_fraction, seed=split_seed
            )
        else:
            _, test_idx = random_train_test_split(
                prepared.X.shape[0], test_fraction=test_fraction, seed=split_seed
            )
        test_indices = [int(i) for i in test_idx]
    test_indices = np.asarray(test_indices, dtype=int)
    if np.any(test_indices < 0) or np.any(test_indices >= prepared.X.shape[0]):
        raise ValueError("saved test indices are outside the current dataset")
    if len(set(test_indices.tolist())) != test_indices.size:
        raise ValueError("saved test indices contain duplicates")

    pipeline_state = extra.get("preprocessor")
    if not pipeline_state:
        raise ValueError("saved model metadata has no preprocessing state")
    pipeline = SpectralPreprocessor.from_state_dict(pipeline_state)
    X_test = prepared.X[test_indices]
    y_test = prepared.y[test_indices]
    transformed = pipeline.transform(X_test)
    prediction = model.predict(transformed)
    metrics = regression_metrics(y_test, prediction)
    groups_test = prepared.groups[test_indices]
    subgroups = subgroup_metrics(y_test, prediction, groups_test)

    domain_counts = {"in_domain": 0, "out_of_domain": 0, "unknown": 0}
    domain_summary: dict[str, Any] | None = None
    domain_state = extra.get("domain")
    if domain_state:
        gate = DomainGate.from_state_dict(domain_state)
        domain_summary = gate.summary()
        for result in gate.check_many(X_test):
            domain_counts[result.status] = domain_counts.get(result.status, 0) + 1

    payload = {
        "model_id": extra.get("model_id"),
        "target": extra.get("target"),
        "target_name": saved_target_name,
        "synthetic": prepared.synthetic,
        "dataset": prepared.dataset,
        "simulation": prepared.simulation,
        "split_source": "saved_indices" if not args.resplit else "resplit",
        "n_test": int(test_indices.size),
        "metrics": metrics.to_dict(),
        "subgroups": {name: value.to_dict() for name, value in subgroups.items()},
        "domain": domain_summary,
        "domain_status_counts": domain_counts,
        "metrics_note": (
            "SYNTHETIC pipeline-validation metrics; not soil prediction accuracy."
            if prepared.synthetic
            else "Held-out metrics on convolved OSSL spectra; not device accuracy."
        ),
    }
    if args.out:
        _write_json(args.out, payload)
        print(
            json.dumps(
                {"status": "ok", "written": str(args.out), "metrics": payload["metrics"]},
                indent=2,
                sort_keys=True,
            )
        )
    else:
        print(json.dumps(payload, indent=2, sort_keys=True))
    return 0


def cmd_export(args: argparse.Namespace) -> int:
    run_dir = Path(args.run)
    manifest_path = run_dir / "manifest.json"
    if not manifest_path.is_file():
        raise FileNotFoundError(f"missing manifest: {manifest_path}")
    manifest = validate_manifest_file(manifest_path, verify_artifact_file=True)
    artifact = verify_artifact(manifest, run_dir)
    out = _ensure_output_dir(args.out, force=args.force)
    if out.resolve() == run_dir.resolve():
        raise ValueError("export destination must differ from the run directory")

    files = [manifest_path, artifact]
    for optional in ("model.json", "evaluation.json", "dataset_card.json"):
        candidate = run_dir / optional
        if candidate.is_file():
            files.append(candidate)
    hashes: dict[str, str] = {}
    for source in files:
        destination = out / source.name
        shutil.copyfile(source, destination)
        hashes[destination.name] = sha256_file(destination)
    validate_manifest_file(
        out / "manifest.json", verify_artifact_file=True
    )
    export_manifest = {
        "model_id": manifest["model_id"],
        "model_version": manifest["model_version"],
        "source_manifest_sha256": sha256_file(manifest_path),
        "files": hashes,
        "note": (
            "Portable model bundle. Verify file hashes before deployment. "
            "This bundle does not contain training data."
        ),
    }
    export_path = _write_json(out / "export-manifest.json", export_manifest)
    print(
        json.dumps(
            {
                "status": "ok",
                "model_id": manifest["model_id"],
                "files": sorted(hashes),
                "export_manifest": str(export_path),
            },
            indent=2,
            sort_keys=True,
        )
    )
    return 0


def cmd_validate_manifest(args: argparse.Namespace) -> int:
    manifest = read_manifest(args.manifest)
    validate_manifest(manifest, schema_path=args.schema)
    if not args.no_artifact_check:
        verify_artifact(
            manifest,
            args.base_dir if args.base_dir is not None else Path(args.manifest).parent,
        )
    print(
        json.dumps(
            {
                "status": "ok",
                "model_id": manifest["model_id"],
                "model_version": manifest["model_version"],
                "artifact_sha256": manifest["artifacts"]["sha256"],
            },
            indent=2,
            sort_keys=True,
        )
    )
    return 0


# ------------------------------------------------------------------- parser
def _add_data_source(parser: argparse.ArgumentParser) -> None:
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument("--dataset", type=Path, help="OSSL/ICRAF CSV export")
    group.add_argument(
        "--synthetic",
        action="store_true",
        help="use the clearly labelled synthetic generator",
    )


def _add_ossl_metadata(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--licence", help="dataset licence (required with --dataset)")
    parser.add_argument(
        "--dataset-version", help="dataset version (required with --dataset)"
    )
    parser.add_argument("--source-url", help="dataset source URL / DOI record")
    parser.add_argument("--dataset-name", help="override dataset name")
    parser.add_argument(
        "--target-column", help="explicit source column for the selected target"
    )
    parser.add_argument("--target-unit", help="explicit target unit")
    parser.add_argument("--target-basis", help="explicit target basis")
    parser.add_argument(
        "--target-reference-method",
        help="reference laboratory method for the target",
    )


def _add_simulation(parser: argparse.ArgumentParser) -> None:
    parser.add_argument(
        "--noise-sd",
        type=float,
        default=None,
        help="additive 18-band noise standard deviation",
    )
    parser.add_argument(
        "--gain-drift",
        type=float,
        default=None,
        help="relative linear gain drift, e.g. 0.01 for plus/minus one percent",
    )


def _add_preprocessing(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--sg-window", type=int, default=None, help="Savitzky-Golay window")
    parser.add_argument("--sg-polyorder", type=int, default=2)
    parser.add_argument("--sg-deriv", type=int, default=0)
    parser.add_argument("--snv", action="store_true", help="standard normal variate")
    parser.add_argument("--msc", action="store_true", help="multiplicative scatter correction")
    parser.add_argument(
        "--scale", action="store_true", help="unit-variance scale predictors"
    )


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="agrinex-soil",
        description="Honest 18-band soil spectroscopy research tooling.",
    )
    subparsers = parser.add_subparsers(dest="command", required=True)

    simulate = subparsers.add_parser("simulate", help="write synthetic 18-band data")
    simulate.add_argument("--out", type=Path, required=True)
    simulate.add_argument("--n-samples", type=int, default=600)
    simulate.add_argument("--n-sites", type=int, default=8)
    simulate.add_argument("--seed", type=int, default=42)
    simulate.add_argument("--noise-sd", type=float, default=0.0)
    simulate.add_argument("--gain-drift", type=float, default=0.0)
    simulate.add_argument("--target-noise", type=float, default=0.0)
    simulate.add_argument("--force", action="store_true")
    simulate.set_defaults(func=cmd_simulate)

    train = subparsers.add_parser("train", help="train and evaluate a PLSR model")
    _add_data_source(train)
    train.add_argument("--target", default="oc")
    train.add_argument("--out", type=Path, required=True)
    train.add_argument("--model-id")
    train.add_argument("--model-version", default="0.1.0")
    train.add_argument("--seed", type=int, default=42)
    train.add_argument("--test-fraction", type=float, default=0.25)
    train.add_argument("--cv", type=int, default=5)
    train.add_argument("--max-components", type=int, default=10)
    train.add_argument("--remove-outliers", action="store_true")
    train.add_argument("--domain-coverage", type=float, default=0.95)
    train.add_argument("--domain-threshold", type=float, default=None)
    train.add_argument("--domain-range-margin", type=float, default=0.05)
    train.add_argument("--created-at", help="ISO-8601 UTC timestamp")
    train.add_argument("--n-samples", type=int, default=600)
    train.add_argument("--n-sites", type=int, default=8)
    train.add_argument("--target-noise", type=float, default=0.0)
    train.add_argument("--force", action="store_true")
    _add_ossl_metadata(train)
    _add_simulation(train)
    _add_preprocessing(train)
    train.set_defaults(func=cmd_train)

    evaluate = subparsers.add_parser(
        "evaluate", help="re-evaluate a saved model on its saved holdout split"
    )
    evaluate.add_argument("--model", type=Path, required=True)
    _add_data_source(evaluate)
    evaluate.add_argument("--target")
    evaluate.add_argument("--out", type=Path)
    evaluate.add_argument("--seed", type=int, default=None)
    evaluate.add_argument("--n-samples", type=int, default=None)
    evaluate.add_argument("--n-sites", type=int, default=None)
    evaluate.add_argument("--target-noise", type=float, default=None)
    evaluate.add_argument("--resplit", action="store_true")
    evaluate.add_argument("--resplit-seed", type=int, default=None)
    evaluate.add_argument("--resplit-fraction", type=float, default=None)
    evaluate.add_argument("--allow-dataset-mismatch", action="store_true")
    _add_ossl_metadata(evaluate)
    _add_simulation(evaluate)
    evaluate.set_defaults(func=cmd_evaluate)

    export = subparsers.add_parser("export", help="copy a hash-verified model bundle")
    export.add_argument("--run", type=Path, required=True)
    export.add_argument("--out", type=Path, required=True)
    export.add_argument("--force", action="store_true")
    export.set_defaults(func=cmd_export)

    validate = subparsers.add_parser(
        "validate-manifest", help="validate against the frozen protocol schema"
    )
    validate.add_argument("--manifest", type=Path, required=True)
    validate.add_argument("--schema", type=Path)
    validate.add_argument("--base-dir", type=Path)
    validate.add_argument("--no-artifact-check", action="store_true")
    validate.set_defaults(func=cmd_validate_manifest)
    return parser


def main(argv: Sequence[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    try:
        return int(args.func(args))
    except (ValueError, OSError, KeyError) as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":  # pragma: no cover
    raise SystemExit(main())
