/* SPDX-License-Identifier: Apache-2.0 */
#include "test_util.h"

#include "agx_core/agx_qc.h"

#include <string.h>

static void fill_channel(agx_channel_samples_t *s, uint16_t raw, uint8_t count)
{
    memset(s, 0, sizeof(*s));
    s->count = count;
    s->calibrated_valid = true;
    for (uint8_t i = 0; i < count; ++i) {
        s->raw[i] = raw;
        s->calibrated[i] = (double)raw / 65535.0;
    }
}

static void eval_all_valid(agx_channel_eval_t evals[AGX_CHANNEL_COUNT],
                           const agx_qc_limits_t *limits)
{
    agx_channel_samples_t samples;

    for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
        fill_channel(&samples, 12000, 3);
        (void)agx_qc_eval_channel(&samples, 100.0, 40000.0, limits, &evals[i]);
    }
}

void test_qc(void)
{
    agx_qc_limits_t limits;
    agx_channel_samples_t samples;
    agx_channel_eval_t evals[AGX_CHANNEL_COUNT];
    agx_qc_result_t qc;
    double white_deltas[AGX_CHANNEL_COUNT];

    agx_qc_limits_default(&limits);
    CHECK_EQ_INT(limits.min_valid_channels, 18);

    /* All 18 channels valid, three replicates each. */
    for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
        fill_channel(&samples, 12000, 3);
        white_deltas[i] = 39900.0;
        CHECK_EQ_INT(agx_qc_eval_channel(&samples, 100.0, 40000.0, &limits, &evals[i]),
                     AGX_VALIDITY_VALID);
        CHECK(evals[i].reflectance_valid[0]);
        CHECK(evals[i].reflectance_valid[1]);
        CHECK(evals[i].reflectance_valid[2]);
        CHECK_NEAR(evals[i].reflectance[0], 11900.0 / 39900.0, 1e-12);
        CHECK(evals[i].snr_valid);
    }
    agx_qc_finalize(evals, white_deltas, &limits, &qc);
    CHECK(qc.passed);
    CHECK_EQ_INT(qc.valid_channels, 18);
    CHECK_EQ_INT(qc.saturated_count, 0);
    CHECK_EQ_INT(qc.low_signal_count, 0);
    CHECK(qc.white_delta_min_valid);
    CHECK_NEAR(qc.white_delta_min, 39900.0, 1e-9);
    CHECK(qc.mean_snr_valid);

    /* One saturated channel fails the default 18/18 policy. */
    eval_all_valid(evals, &limits);
    fill_channel(&samples, 12000, 3);
    samples.raw[2] = 65535;
    CHECK_EQ_INT(agx_qc_eval_channel(&samples, 100.0, 40000.0, &limits, &evals[2]),
                 AGX_VALIDITY_SATURATED);
    CHECK(!evals[2].reflectance_valid[0]);
    CHECK(!evals[2].reflectance_valid[1]);
    CHECK(!evals[2].reflectance_valid[2]);
    agx_qc_finalize(evals, white_deltas, &limits, &qc);
    CHECK(!qc.passed);
    CHECK_EQ_INT(qc.valid_channels, 17);
    CHECK_EQ_INT(qc.saturated_count, 1);
    CHECK_EQ_INT(qc.saturated_channels[0], 460);

    /* Relaxed policy: the count is recorded honestly but 17 is accepted. */
    limits.min_valid_channels = 17;
    agx_qc_finalize(evals, white_deltas, &limits, &qc);
    CHECK(qc.passed);
    limits.min_valid_channels = 18;

    /* Low signal: raw sample below the absolute threshold. */
    eval_all_valid(evals, &limits);
    fill_channel(&samples, 200, 3);
    CHECK_EQ_INT(agx_qc_eval_channel(&samples, 100.0, 40000.0, &limits, &evals[0]),
                 AGX_VALIDITY_LOW_SIGNAL);
    agx_qc_finalize(evals, white_deltas, &limits, &qc);
    CHECK(!qc.passed);
    CHECK_EQ_INT(qc.low_signal_count, 1);
    CHECK_EQ_INT(qc.low_signal_channels[0], 410);

    /* White-dark delta below the threshold invalidates the reference. */
    fill_channel(&samples, 12000, 3);
    for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
        white_deltas[i] = 950.0;
        CHECK_EQ_INT(agx_qc_eval_channel(&samples, 100.0, 1050.0, &limits, &evals[i]),
                     AGX_VALIDITY_REFERENCE_INVALID);
    }
    agx_qc_finalize(evals, white_deltas, &limits, &qc);
    CHECK(!qc.passed);
    CHECK_EQ_INT(qc.valid_channels, 0);
    CHECK(qc.white_delta_min_valid);
    CHECK_NEAR(qc.white_delta_min, 950.0, 1e-9);

    /* Zero and negative denominators are reference errors, not reflectance. */
    fill_channel(&samples, 12000, 1);
    CHECK_EQ_INT(agx_qc_eval_channel(&samples, 5000.0, 5000.0, &limits, &evals[0]),
                 AGX_VALIDITY_REFERENCE_INVALID);
    CHECK_EQ_INT(agx_qc_eval_channel(&samples, 5000.0, 4000.0, &limits, &evals[0]),
                 AGX_VALIDITY_REFERENCE_INVALID);

    /* Bright sample beyond the physical reflectance ceiling. */
    fill_channel(&samples, 65000, 1);
    CHECK_EQ_INT(agx_qc_eval_channel(&samples, 100.0, 40000.0, &limits, &evals[0]),
                 AGX_VALIDITY_OUT_OF_RANGE);
    CHECK(!evals[0].reflectance_valid[0]);

    /* Too few replicates or none at all is invalid, never zero-filled. */
    fill_channel(&samples, 12000, 0);
    CHECK_EQ_INT(agx_qc_eval_channel(&samples, 100.0, 40000.0, &limits, &evals[0]),
                 AGX_VALIDITY_INVALID);
    fill_channel(&samples, 12000, 6);
    CHECK_EQ_INT(agx_qc_eval_channel(&samples, 100.0, 40000.0, &limits, &evals[0]),
                 AGX_VALIDITY_INVALID);

    /* No reference data means no passed QC. */
    agx_qc_finalize(evals, NULL, &limits, &qc);
    CHECK(!qc.passed);
    CHECK(!qc.white_delta_min_valid);
}
