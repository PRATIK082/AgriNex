/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_core/agx_qc.h"

#include "agx_core/agx_spectral.h"

#include <math.h>
#include <string.h>

void agx_qc_limits_default(agx_qc_limits_t *limits)
{
    if (limits == NULL) {
        return;
    }
    limits->min_white_delta = 1000.0;
    limits->min_sample_counts = 500.0;
    limits->min_sample_delta = 100.0;
    limits->saturation_counts = 65535.0;
    limits->max_reflectance = 1.5;
    limits->min_valid_channels = AGX_CHANNEL_COUNT;
}

static agx_validity_t validity_from_reflectance(agx_reflectance_result_t result)
{
    switch (result) {
    case AGX_REFLECTANCE_OK:
        return AGX_VALIDITY_VALID;
    case AGX_REFLECTANCE_ERR_SAMPLE_SATURATED:
        return AGX_VALIDITY_SATURATED;
    case AGX_REFLECTANCE_ERR_LOW_SIGNAL:
        return AGX_VALIDITY_LOW_SIGNAL;
    case AGX_REFLECTANCE_ERR_REFERENCE_SATURATED:
    case AGX_REFLECTANCE_ERR_ZERO_DENOMINATOR:
    case AGX_REFLECTANCE_ERR_NEGATIVE_DENOMINATOR:
    case AGX_REFLECTANCE_ERR_WHITE_TOO_LOW:
        return AGX_VALIDITY_REFERENCE_INVALID;
    case AGX_REFLECTANCE_ERR_OUT_OF_RANGE:
        return AGX_VALIDITY_OUT_OF_RANGE;
    case AGX_REFLECTANCE_ERR_INVALID_INPUT:
    default:
        return AGX_VALIDITY_INVALID;
    }
}

agx_validity_t agx_qc_eval_channel(const agx_channel_samples_t *samples,
                                   double dark, double white,
                                   const agx_qc_limits_t *limits,
                                   agx_channel_eval_t *out)
{
    agx_qc_limits_t defaults;
    agx_reflectance_limits_t refl_limits;
    agx_validity_t worst = AGX_VALIDITY_VALID;
    bool reference_bad = false;
    double snr_sum = 0.0;
    uint8_t snr_count = 0;

    if (out != NULL) {
        memset(out, 0, sizeof(*out));
        out->validity = AGX_VALIDITY_INVALID;
    }
    if (samples == NULL || out == NULL || samples->count == 0u ||
        samples->count > AGX_MAX_REPLICATES) {
        return AGX_VALIDITY_INVALID;
    }
    if (limits == NULL) {
        agx_qc_limits_default(&defaults);
        limits = &defaults;
    }
    refl_limits.min_white_delta = limits->min_white_delta;
    refl_limits.min_sample_delta = limits->min_sample_delta;
    refl_limits.saturation_counts = limits->saturation_counts;
    refl_limits.max_reflectance = limits->max_reflectance;

    if (!isfinite(dark) || !isfinite(white) || dark < 0.0 || white < 0.0 ||
        dark >= limits->saturation_counts || white >= limits->saturation_counts ||
        (white - dark) < limits->min_white_delta) {
        reference_bad = true;
    }

    for (uint8_t i = 0; i < samples->count; ++i) {
        const double raw = (double)samples->raw[i];
        double reflectance = 0.0;
        agx_reflectance_result_t result;

        if (raw > dark) {
            const double snr = (raw - dark) / sqrt(raw);
            if (isfinite(snr)) {
                snr_sum += snr;
                snr_count++;
            }
        }

        result = agx_reflectance_compute(raw, dark, white, &refl_limits, &reflectance);
        {
            const agx_validity_t mapped = validity_from_reflectance(result);
            const bool saturated = mapped == AGX_VALIDITY_SATURATED ||
                                   raw >= limits->saturation_counts;
            const bool low_signal = mapped == AGX_VALIDITY_LOW_SIGNAL ||
                                    raw < limits->min_sample_counts ||
                                    (raw - dark) < limits->min_sample_delta;

            if (saturated) {
                if (worst != AGX_VALIDITY_SATURATED &&
                    worst != AGX_VALIDITY_REFERENCE_INVALID) {
                    worst = AGX_VALIDITY_SATURATED;
                }
            } else if (mapped == AGX_VALIDITY_REFERENCE_INVALID) {
                reference_bad = true;
            } else if (low_signal) {
                if (worst == AGX_VALIDITY_VALID ||
                    worst == AGX_VALIDITY_OUT_OF_RANGE ||
                    worst == AGX_VALIDITY_INVALID) {
                    worst = AGX_VALIDITY_LOW_SIGNAL;
                }
            } else if (result == AGX_REFLECTANCE_OK) {
                out->reflectance[i] = reflectance;
                out->reflectance_valid[i] = true;
            } else if (mapped == AGX_VALIDITY_OUT_OF_RANGE) {
                if (worst == AGX_VALIDITY_VALID ||
                    worst == AGX_VALIDITY_INVALID) {
                    worst = AGX_VALIDITY_OUT_OF_RANGE;
                }
            } else if (worst == AGX_VALIDITY_VALID) {
                worst = AGX_VALIDITY_INVALID;
            }
        }
    }

    if (reference_bad) {
        worst = AGX_VALIDITY_REFERENCE_INVALID;
    }
    if (worst != AGX_VALIDITY_VALID) {
        memset(out->reflectance_valid, 0, sizeof(out->reflectance_valid));
        memset(out->reflectance, 0, sizeof(out->reflectance));
    }
    out->validity = worst;
    if (snr_count > 0u && isfinite(snr_sum)) {
        out->snr_valid = true;
        out->snr = snr_sum / (double)snr_count;
    }
    return worst;
}

void agx_qc_finalize(const agx_channel_eval_t evals[AGX_CHANNEL_COUNT],
                     const double *white_deltas,
                     const agx_qc_limits_t *limits,
                     agx_qc_result_t *out)
{
    agx_qc_limits_t defaults;
    double snr_sum = 0.0;
    uint8_t snr_count = 0;

    if (out == NULL) {
        return;
    }
    memset(out, 0, sizeof(*out));
    if (limits == NULL) {
        agx_qc_limits_default(&defaults);
        limits = &defaults;
    }
    if (evals == NULL) {
        return;
    }

    if (white_deltas != NULL) {
        double minimum = 0.0;
        bool have = false;
        bool finite = true;
        for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
            if (!isfinite(white_deltas[i])) {
                finite = false;
                break;
            }
            if (!have || white_deltas[i] < minimum) {
                minimum = white_deltas[i];
                have = true;
            }
        }
        if (finite && have) {
            out->white_delta_min_valid = true;
            out->white_delta_min = minimum;
        }
    }

    for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
        if (evals[i].validity == AGX_VALIDITY_VALID) {
            out->valid_channels++;
        } else if (evals[i].validity == AGX_VALIDITY_SATURATED) {
            if (out->saturated_count < AGX_CHANNEL_COUNT) {
                out->saturated_channels[out->saturated_count++] = agx_wavelengths_nm[i];
            }
        } else if (evals[i].validity == AGX_VALIDITY_LOW_SIGNAL) {
            if (out->low_signal_count < AGX_CHANNEL_COUNT) {
                out->low_signal_channels[out->low_signal_count++] = agx_wavelengths_nm[i];
            }
        }
        if (evals[i].snr_valid && isfinite(evals[i].snr)) {
            snr_sum += evals[i].snr;
            snr_count++;
        }
    }

    if (snr_count > 0u) {
        out->mean_snr_valid = true;
        out->mean_snr = snr_sum / (double)snr_count;
    }
    out->passed = out->valid_channels >= limits->min_valid_channels &&
                  out->white_delta_min_valid &&
                  out->white_delta_min >= limits->min_white_delta;
}
