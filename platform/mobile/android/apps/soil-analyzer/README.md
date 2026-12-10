# AgriNex Soil Analyzer (Android)

Offline-first Android app for the AgriNex AS7265x 18-band soil analyser.
The app talks to the device over its isolated SoftAP, stores scans and
parameter records locally, and produces deterministic CSV and PDF exports.
It has no telemetry, no analytics and no cloud dependency.

- Package: `com.agrinex.soil`
- Min SDK: 29
- Target/compile SDK: 35
- Kotlin: 2.1
- UI: Jetpack Compose + Material 3
- Storage: Room + a content-addressed raw-scan file store
- Network: OkHttp REST v1 + optional AGX1 binary WebSocket live link

## Architecture

```
UI (Compose screens)
    -> SoilViewModel (single session view model, explicit screen state)
        -> SoilRepository / SettingsRepository
        -> DeviceConnection (REST polling + optional AGX1 live link)
        -> AssetModelRepository + SoilAnalyzer
            -> Room database
            -> filesDir/scans/<sha256>.json
            -> assets/models/*.manifest.json + coefficients
```

`AgriNexApp` creates one process-scoped `AppContainer`. The container owns
the database, repositories, OkHttp client, model loader, analyser and the
device session. `SoilViewModel` exposes state flows and launches repository
or connection work; screens never construct repositories directly.

Key behaviour:

- **Offline first.** Samples, scans and parameter records are written to Room.
  Raw device JSON is content-addressed by SHA-256 under `filesDir/scans`.
  A completed scan is stored exactly once; an existing scan ID is never
  overwritten.
- **Honest values.** Parameters without a validated model remain
  `not_measured` with a null value and a reason that names the laboratory
  method. Estimates are `estimated` and carry an uncertainty interval, model
  ID, domain status and limitations. Nothing is imputed or clamped.
- **Optional live link.** The device session uses REST polling. If the AGX1
  WebSocket is unavailable, the UI says so and keeps polling; it does not
  fabricate progress.
- **No telemetry.** No analytics SDK, no network endpoint except the entered
  local device address, no background upload.

## Screens

| Screen | Purpose |
| --- | --- |
| Home | Connection status, quick start, recent samples, installed model status |
| Device | Manual address, connect/disconnect, identity, status, calibration, diagnostics |
| New Sample | Farm/field/sample ID, date, depth, preparation, moisture, method, optional GPS, notes |
| Scan | Replicate count, dark/white capture switches, live/polled progress, QC timeline, save status |
| Spectrum | Custom Canvas chart of exactly 18 bands (410–940 nm), raw vs reflectance, no interpolation, per-band table, CSV export |
| Analysis | Parameter records grouped into chemical, physical/hydrological, biological and other, with evidence class, value/unit/basis, 90% uncertainty, domain status and not-measured reason |
| History | Room-backed sample list |
| Sample Detail | Site metadata, scans, QC, analysis summary, links to scan/spectrum/analysis/report |
| Report | Deterministic native PDF, saved through `FileProvider` and shared explicitly |
| Settings | English/Hindi language and manual device address |

Language resources exist for both `en` and `hi`. Untranslated new Hindi keys
currently fall back to English text; every key is present in both files.

## Build requirements

- JDK 17 or newer (Android Studio's bundled JBR works)
- Android SDK Platform 35 and Build Tools compatible with AGP 8.7.3
- Gradle 8.9 (the repository intentionally contains no Gradle wrapper)
- Network access on first build for Gradle/AndroidX dependencies

From this directory:

```bash
export JAVA_HOME="/path/to/jdk-17-or-newer"
export ANDROID_HOME="/path/to/Android/Sdk"
gradle :app:assembleDebug
```

Or import the project in Android Studio and build the `debug` variant.

### Verification performed

This completion pass used Android Studio's bundled JDK (21.0.8) and the
installed Android SDK (Platform 35, auto-installed by Gradle) and ran:

- `:app:compileDebugKotlin` — passed
- `:app:testDebugUnitTest` — 28 tests, 0 failures
- `:app:assembleDebug` — passed
- `:app:assembleRelease` — passed (unsigned release APK)
- `:app:lintDebug` — passed with non-blocking warnings

No physical AgriNex hardware, SoftAP or AS7265x sensor was available, so
network, timing, optical calibration and live WebSocket behaviour are
**not hardware-validated**. The app must be tested against a real device
before any field use.

The authoring environment did not have `java` or `gradle` on `PATH` by
default; the checks above used the Android Studio JBR and a temporary Gradle
8.9 installation. A machine without a JDK 17+ and Android SDK 35 cannot build
the project until those are installed.

## Tests

```bash
gradle :app:testDebugUnitTest
```

JVM tests under `app/src/test/kotlin` cover pure logic only:

- AGX1 frame encode/decode, CRC rejection, stream resynchronisation,
  sequence deduplication, gaps and uint32 wrap
- Scan JSON decoding with 18 channels and null reflectance values
- Reflectance math: zero/tiny white delta, negative ratio, validity
  classification, mean with missing values
- PLSR prediction shape, finite checks and 90% uncertainty interval
- Applicability domain in/out/unknown paths, including range and
  Mahalanobis methods
- Model manifest/artefact validation and unsafe path rejection
- Parameter catalogue completeness and ID uniqueness

## Models and provenance

Models live in `app/src/main/assets/models/`. Each model has:

1. a `*.manifest.json` with target parameter, sensor band set, preprocessing,
   algorithm, training data provenance, metrics, domain definition and
   limitations;
2. a coefficient JSON whose SHA-256 must match `artifacts.sha256` in the
   manifest.

`AssetModelRepository` verifies the byte-level SHA-256 before use.
`ModelValidator` rejects wrong band sets, non-PLSR algorithms, missing
provenance, inconsistent domain statistics, malformed coefficients and
unsafe asset paths. `SoilAnalyzer` applies the manifest preprocessing, checks
the applicability domain, runs single-target PLSR and reports an uncertainty
interval from the manifest RMSE. Out-of-domain, failed-QC, missing-reference
and missing-model cases produce `not_measured` records with explicit reasons.

The shipped `soc-demo-v1` model is a **synthetic demonstration artefact**.
It exercises the pipeline; it is not a validated soil carbon model and must
not drive fertiliser, irrigation or land-management decisions.

## Exports

- **Spectrum CSV**: one row per measured band, all replicates preserved,
  missing reflectance is empty/`null` rather than a substituted number.
- **PDF report**: native `android.graphics.pdf.PdfDocument`, A4, text-wrapped,
  page-numbered and content-driven. It includes site/sample metadata, scan QC,
  an 18-band raw-count chart, chemical/physical/biological/other sections,
  every record's evidence class, uncertainty, domain status and reason,
  limitations, and a raw-count appendix. It adds no current timestamp or
  random identifier, so the same stored record produces the same document.
- Files are written under `cacheDir/exports` and `cacheDir/reports` and shared
  read-only through the app's `FileProvider`.

## Known limitations

- No hardware validation: no real AS7265x, LED driver, SoftAP or AGX1
  WebSocket has been exercised by this codebase in this pass.
- The only bundled model is a synthetic demo. Real deployments need
  site-specific training, independent validation and a released manifest.
- The repository does not include a Gradle wrapper; use Android Studio or a
  local Gradle 8.9+ installation.
- The app is portrait/landscape agnostic but the PDF layout is fixed A4;
  very long notes or limitation strings will paginate rather than truncate.
- Hindi translations for newly added UI strings intentionally fall back to
  English; keys are complete in both resource files.
- mDNS discovery is not implemented; the device address is entered manually
  or supplied by the debug simulator default.
- The device API is unauthenticated and intended only for its isolated
  SoftAP. Do not bridge that network to a wider network.
