# Soil Report Specification (V0.3)

The Android app renders one A4 PDF per sample. The report is an evidence
document, not a marketing artefact: every number is traceable to a scan, a
manifest, a laboratory result or an explicit `not_measured` state.

## Determinism

Given the same stored sample, scan, model manifests and lab results, the PDF
must be byte-identical. Therefore:

- No render time, device locale, random id or network state in the document.
- Timestamps come from the sample record (`sampled_at_utc`, `received_at_utc`).
- A fixed embedded font subset and fixed page geometry (A4, 12 mm margins).
- Tables sort by catalogue order, then `parameter_id`.
- The footer carries the report content SHA-256, not a generation timestamp.

## Structure

1. **Header** - product, report id, sample id, farm/field/zone, depth, sampling
   method, operator, UTC timestamps, device id, firmware, calibration revision.
2. **Evidence summary** - counts of measured, lab, estimated, derived and
   not-measured parameters; model ids and domain status; QC verdict.
3. **Spectrum** - 18 raw channels at their nominal wavelengths, replicate
   spread, dark/white reference identity, integration/gain/currents,
   temperatures and saturation/low-signal flags. Never interpolate gaps.
4. **Chemical parameters** - pH, EC, organic carbon, macronutrients,
   micronutrients, exchangeable cations, CEC and contaminants. Each row shows
   value, unit, basis, evidence class, method, uncertainty and source id.
5. **Physical parameters** - texture, bulk density, moisture, compaction and
   water retention; laboratory values where available.
6. **Biological parameters** - respiration, microbial biomass and enzymes;
   `not_measured` unless a laboratory result exists.
7. **Lab comparison** - measured vs estimated with bias and error when a paired
   laboratory result exists; no comparison is invented.
8. **Limitations** - the exact model domain, out-of-domain warnings, the
   18-band information limit and method-specific caveats.
9. **Recommendations** - only when crop, cultivar, growth stage, region and
   evidence quality are present; otherwise the section states why it is
   withheld. No fertilizer rate is generated from spectra alone.
10. **Appendix** - immutable raw scan JSON reference, checksum, protocol
    version, manifest SHA-256 values and a QR code for the sample id.

## Parameter states

| State | Report rendering |
|---|---|
| `measured` | value + unit + basis + device/scan id |
| `lab` | value + unit + lab method + lab result id |
| `estimated` | value + unit + model id + uncertainty + domain status |
| `derived` | value + unit + formula/inputs |
| `not_measured` | `Not measured` + reason + required method; never a zero |

Invalid, saturated or out-of-domain values are shown with their flag; they are
never silently replaced by a model estimate.

## Scientific guardrails

- 18 broad bands cannot establish available N/P/K, heavy metals or microbial
  counts; those rows stay `not_measured` without laboratory evidence.
- pH and EC are direct-electrode parameters; a spectral estimate is labelled
  `estimated` and never presented as a reference method.
- The report must not claim laboratory certainty, regulatory compliance or
  fertilizer prescription.
- Model metrics shown in the report come from the signed manifest, including
  held-out R², RMSE, bias and the supported domain.

## Acceptance checks

- [ ] Every catalogue row appears exactly once.
- [ ] Every value has unit, basis, evidence class and source.
- [ ] No `not_measured` row contains a numeric value.
- [ ] Out-of-domain estimates are visibly abstained.
- [ ] PDF text is selectable and the spectrum is vector, not a screenshot.
- [ ] Same inputs produce the same SHA-256 on two devices.
- [ ] Report works fully offline.
