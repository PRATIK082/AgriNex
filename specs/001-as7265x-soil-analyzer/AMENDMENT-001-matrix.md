# Amendment 001 — Eight-State LED Matrix and Batch Capture

**Status:** implemented in firmware, protocol, Android app and report; hardware-unverified.
**Extends:** `spec.md` (US1–US6, FR-001…FR-015), `data-model.md`, `contracts/rest-v1.md`.

## Motivation

A single white-LED scan mixes surface colour, specular reflection and ambient light.
The AS7265x board has three independently switchable emitters (white 5700 K,
UV 405 nm, IR 875 nm). Measuring the same 18 channels under eight illumination
states produces a 144-point optical fingerprint that separates ambient
background, fluorescence, visible colour and NIR response.

The app must also capture a **batch of 10–15 samples** without repeating the
connection and metadata workflow for every state.

## Definitions

| State | LED mask | Wire name | Purpose |
|---|---|---|---|
| Ambient | 0x00 | `ambient` | Background only; subtract from lit readings |
| UV | 0x02 | `uv` | 405 nm fluorescence |
| White | 0x01 | `white` | 5700 K visible colourimetry |
| IR | 0x04 | `ir` | 875 nm NIR response |
| UV + White | 0x03 | `uv_white` | Fluorescence plus visible reference |
| UV + IR | 0x06 | `uv_ir` | UV/IR cross-response |
| White + IR | 0x05 | `white_ir` | Broadband visible–NIR |
| All on | 0x07 | `all` | Maximum signal for dark samples |

Order is fixed: `ambient, uv, white, ir, uv_white, uv_ir, white_ir, all`.
Channels remain the 18 wavelengths 410, 435, 460, 485, 510, 535, 560, 585,
610, 645, 680, 705, 730, 760, 810, 860, 900, 940 nm.

## User stories

- **US7 (P1) Batch capture.** An operator enters a prefix and a sample count
  (10–15). The app creates that many samples, captures all eight states for
  each, and shows progress per sample and per state.
- **US8 (P1) Matrix view.** The operator can inspect an 18 × 8 table of mean raw
  counts, see which states are missing and read the derived features.
- **US9 (P2) Matrix report.** The operator exports a deterministic PDF table
  with derived features and the laboratory parameters that the instrument
  cannot measure.

## Functional requirements

- **FR-016** The protocol and firmware shall accept all eight illumination
  names and reject unknown values.
- **FR-017** Firmware shall drive any combination of the three bulbs, and
  `ambient` shall leave all bulbs off.
- **FR-018** Every scan and reference shall record the illumination state and
  the per-bulb currents actually used.
- **FR-019** Each state shall capture its own dark and white reference under
  the same illumination; a white reference captured under a different state
  shall not be reused.
- **FR-020** The app shall create 10–15 samples per batch and capture the eight
  states in the fixed order.
- **FR-021** The app shall persist each completed scan exactly once, with its
  illumination label, before starting the next state.
- **FR-022** The app shall build the matrix by taking the latest complete scan
  per state and averaging replicates; missing cells shall remain absent.
- **FR-023** Derived features shall be labelled `derived`, include their
  formula and never be presented as a soil-property measurement.
- **FR-024** The matrix PDF shall list every derived feature with
  value/min/max/unit/evidence and a separate table of laboratory parameters
  whose values are `not_measured`.
- **FR-025** The batch shall stop on the first unrecoverable error and keep
  already-completed samples.

## Data contract

A matrix cell is `(illumination, wavelength, meanRawCounts, meanReflectance,
validity, replicates)`. A fingerprint is the ordered 8 × 18 cell map plus
derived features and warnings. The protocol remains backward compatible: a
scan without `illumination` is treated as `white`.

## Scientific boundary

The matrix improves separation and signal quality. It does **not** turn an
18-band Vis–NIR sensor into an elemental analyser:

- pH, organic carbon, N, P, K, S, B, Cu, Fe, Mg, Zn, microbial biomass,
  pathogens and aflatoxin require laboratory or biological methods.
- Any numeric estimate requires a model manifest with training provenance,
  held-out metrics, applicability domain and uncertainty.
- Reference minimum/maximum values are shown only with a named source;
  otherwise the report says **not established**.
- Market-device claims are treated as hypotheses for validation, not as
  specification.

## Acceptance

1. Firmware host tests cover mask mapping, multi-bulb control, ambient and the
   JSON illumination label.
2. Protocol schemas validate all eight states; the simulator accepts them.
3. Android JVM tests cover matrix ordering, missing states, latest-scan
   selection, no-zero substitution and derived-feature labelling.
4. A batch of 10–15 samples completes against the simulator without duplicate
   scans.
5. The matrix PDF is deterministic for identical input and lists all
   laboratory parameters as not measured.
6. Hardware bring-up confirms that each state actually lights only its
   intended emitters.
