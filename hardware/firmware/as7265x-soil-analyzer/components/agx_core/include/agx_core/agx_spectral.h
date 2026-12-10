/* SPDX-License-Identifier: Apache-2.0 */
#ifndef AGX_SPECTRAL_H
#define AGX_SPECTRAL_H

#include <stdbool.h>

#ifdef __cplusplus
extern "C" {
#endif

/*
 * Reflectance model: R = (S - D) / (W - D)
 *
 * All arguments are raw 16-bit detector counts. The function returns a status
 * instead of clamping: invalid, saturated, low-signal or out-of-range data
 * never produces a plausible reflectance value.
 */
typedef struct {
    double min_white_delta;  /* (W - D) must be at least this many counts */
    double min_sample_delta; /* (S - D) must be at least this many counts */
    double saturation_counts;/* raw count at/above which the ADC is saturated */
    double max_reflectance;  /* largest physically plausible reflectance */
} agx_reflectance_limits_t;

void agx_reflectance_limits_default(agx_reflectance_limits_t *limits);

typedef enum {
    AGX_REFLECTANCE_OK = 0,
    AGX_REFLECTANCE_ERR_INVALID_INPUT,
    AGX_REFLECTANCE_ERR_ZERO_DENOMINATOR,
    AGX_REFLECTANCE_ERR_NEGATIVE_DENOMINATOR,
    AGX_REFLECTANCE_ERR_WHITE_TOO_LOW,
    AGX_REFLECTANCE_ERR_REFERENCE_SATURATED,
    AGX_REFLECTANCE_ERR_SAMPLE_SATURATED,
    AGX_REFLECTANCE_ERR_LOW_SIGNAL,
    AGX_REFLECTANCE_ERR_OUT_OF_RANGE
} agx_reflectance_result_t;

const char *agx_reflectance_result_str(agx_reflectance_result_t result);

agx_reflectance_result_t agx_reflectance_compute(double sample, double dark,
                                                 double white,
                                                 const agx_reflectance_limits_t *limits,
                                                 double *out_reflectance);

#ifdef __cplusplus
}
#endif

#endif /* AGX_SPECTRAL_H */
