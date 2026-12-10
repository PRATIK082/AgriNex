/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_core/agx_spectral.h"

#include <math.h>
#include <stddef.h>

void agx_reflectance_limits_default(agx_reflectance_limits_t *limits)
{
    if (limits == NULL) {
        return;
    }
    limits->min_white_delta = 1000.0;
    limits->min_sample_delta = 100.0;
    limits->saturation_counts = 65535.0;
    limits->max_reflectance = 1.5;
}

const char *agx_reflectance_result_str(agx_reflectance_result_t result)
{
    switch (result) {
    case AGX_REFLECTANCE_OK: return "OK";
    case AGX_REFLECTANCE_ERR_INVALID_INPUT: return "INVALID_INPUT";
    case AGX_REFLECTANCE_ERR_ZERO_DENOMINATOR: return "ZERO_DENOMINATOR";
    case AGX_REFLECTANCE_ERR_NEGATIVE_DENOMINATOR: return "NEGATIVE_DENOMINATOR";
    case AGX_REFLECTANCE_ERR_WHITE_TOO_LOW: return "WHITE_TOO_LOW";
    case AGX_REFLECTANCE_ERR_REFERENCE_SATURATED: return "REFERENCE_SATURATED";
    case AGX_REFLECTANCE_ERR_SAMPLE_SATURATED: return "SAMPLE_SATURATED";
    case AGX_REFLECTANCE_ERR_LOW_SIGNAL: return "LOW_SIGNAL";
    case AGX_REFLECTANCE_ERR_OUT_OF_RANGE: return "OUT_OF_RANGE";
    default: return "UNKNOWN";
    }
}

agx_reflectance_result_t agx_reflectance_compute(double sample, double dark,
                                                 double white,
                                                 const agx_reflectance_limits_t *limits,
                                                 double *out_reflectance)
{
    agx_reflectance_limits_t defaults;
    double denominator;
    double delta;
    double reflectance;

    if (limits == NULL) {
        agx_reflectance_limits_default(&defaults);
        limits = &defaults;
    }
    if (out_reflectance != NULL) {
        *out_reflectance = 0.0;
    }
    if (!isfinite(sample) || !isfinite(dark) || !isfinite(white) ||
        sample < 0.0 || dark < 0.0 || white < 0.0) {
        return AGX_REFLECTANCE_ERR_INVALID_INPUT;
    }
    if (sample >= limits->saturation_counts) {
        return AGX_REFLECTANCE_ERR_SAMPLE_SATURATED;
    }
    if (white >= limits->saturation_counts) {
        return AGX_REFLECTANCE_ERR_REFERENCE_SATURATED;
    }

    denominator = white - dark;
    if (denominator == 0.0) {
        return AGX_REFLECTANCE_ERR_ZERO_DENOMINATOR;
    }
    if (denominator < 0.0) {
        return AGX_REFLECTANCE_ERR_NEGATIVE_DENOMINATOR;
    }
    if (denominator < limits->min_white_delta) {
        return AGX_REFLECTANCE_ERR_WHITE_TOO_LOW;
    }

    delta = sample - dark;
    if (delta < 0.0) {
        return AGX_REFLECTANCE_ERR_OUT_OF_RANGE;
    }
    if (delta < limits->min_sample_delta) {
        return AGX_REFLECTANCE_ERR_LOW_SIGNAL;
    }

    reflectance = delta / denominator;
    if (!isfinite(reflectance) || reflectance < 0.0 ||
        reflectance > limits->max_reflectance) {
        return AGX_REFLECTANCE_ERR_OUT_OF_RANGE;
    }
    if (out_reflectance != NULL) {
        *out_reflectance = reflectance;
    }
    return AGX_REFLECTANCE_OK;
}
