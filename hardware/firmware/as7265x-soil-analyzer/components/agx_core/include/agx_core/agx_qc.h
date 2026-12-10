/* SPDX-License-Identifier: Apache-2.0 */
#ifndef AGX_QC_H
#define AGX_QC_H

#include "agx_core/agx_core.h"

#include <stdbool.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct {
    double min_white_delta;   /* counts; per-channel (W - D) guard */
    double min_sample_counts; /* absolute raw threshold for "no light" */
    double min_sample_delta;  /* counts; (S - D) guard */
    double saturation_counts; /* raw count at/above which the ADC saturates */
    double max_reflectance;   /* plausible reflectance ceiling */
    uint8_t min_valid_channels; /* 18 is the conservative default */
} agx_qc_limits_t;

void agx_qc_limits_default(agx_qc_limits_t *limits);

typedef struct {
    uint16_t raw[AGX_MAX_REPLICATES];
    double calibrated[AGX_MAX_REPLICATES];
    uint8_t count;
    bool calibrated_valid;
} agx_channel_samples_t;

typedef struct {
    agx_validity_t validity;
    bool reflectance_valid[AGX_MAX_REPLICATES];
    double reflectance[AGX_MAX_REPLICATES];
    bool snr_valid;
    double snr; /* mean shot-noise estimate over replicates */
} agx_channel_eval_t;

typedef struct {
    bool passed;
    uint8_t valid_channels;
    /* QC channel lists use wavelength_nm, matching protocol/simulator. */
    uint16_t saturated_channels[AGX_CHANNEL_COUNT];
    uint8_t saturated_count;
    uint16_t low_signal_channels[AGX_CHANNEL_COUNT];
    uint8_t low_signal_count;
    bool mean_snr_valid;
    double mean_snr;
    bool white_delta_min_valid;
    double white_delta_min;
} agx_qc_result_t;

/*
 * Evaluate one channel. If any replicate fails, the whole channel is marked
 * invalid and every reflectance entry is suppressed (the schema invariant is
 * "validity != valid => reflectance = null"). Raw counts are never altered.
 */
agx_validity_t agx_qc_eval_channel(const agx_channel_samples_t *samples,
                                   double dark, double white,
                                   const agx_qc_limits_t *limits,
                                   agx_channel_eval_t *out);

/*
 * Aggregate 18 evaluated channels. white_deltas may be NULL when references
 * were not available; the scan then fails QC.
 */
void agx_qc_finalize(const agx_channel_eval_t evals[AGX_CHANNEL_COUNT],
                     const double *white_deltas,
                     const agx_qc_limits_t *limits,
                     agx_qc_result_t *out);

#ifdef __cplusplus
}
#endif

#endif /* AGX_QC_H */
