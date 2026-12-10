/* SPDX-License-Identifier: Apache-2.0 */
#include "test_util.h"

#include "agx_core/agx_spectral.h"

#include <math.h>

void test_spectral(void)
{
    agx_reflectance_limits_t limits;
    double r = -1.0;

    agx_reflectance_limits_default(&limits);
    CHECK_NEAR(limits.min_white_delta, 1000.0, 1e-9);
    CHECK_NEAR(limits.min_sample_delta, 100.0, 1e-9);
    CHECK_NEAR(limits.saturation_counts, 65535.0, 1e-9);
    CHECK_NEAR(limits.max_reflectance, 1.5, 1e-9);

    CHECK_EQ_INT(agx_reflectance_compute(12000.0, 100.0, 40000.0, &limits, &r),
                 AGX_REFLECTANCE_OK);
    CHECK_NEAR(r, 11900.0 / 39900.0, 1e-12);

    r = -1.0;
    CHECK_EQ_INT(agx_reflectance_compute(12000.0, 5000.0, 5000.0, &limits, &r),
                 AGX_REFLECTANCE_ERR_ZERO_DENOMINATOR);
    CHECK_NEAR(r, 0.0, 0.0);

    CHECK_EQ_INT(agx_reflectance_compute(12000.0, 5000.0, 4000.0, &limits, &r),
                 AGX_REFLECTANCE_ERR_NEGATIVE_DENOMINATOR);
    CHECK_EQ_INT(agx_reflectance_compute(12000.0, 1000.0, 1500.0, &limits, &r),
                 AGX_REFLECTANCE_ERR_WHITE_TOO_LOW);
    CHECK_EQ_INT(agx_reflectance_compute(65535.0, 100.0, 40000.0, &limits, &r),
                 AGX_REFLECTANCE_ERR_SAMPLE_SATURATED);
    CHECK_EQ_INT(agx_reflectance_compute(12000.0, 100.0, 65535.0, &limits, &r),
                 AGX_REFLECTANCE_ERR_REFERENCE_SATURATED);
    CHECK_EQ_INT(agx_reflectance_compute(150.0, 100.0, 40000.0, &limits, &r),
                 AGX_REFLECTANCE_ERR_LOW_SIGNAL);
    CHECK_EQ_INT(agx_reflectance_compute(50.0, 100.0, 40000.0, &limits, &r),
                 AGX_REFLECTANCE_ERR_OUT_OF_RANGE);
    CHECK_EQ_INT(agx_reflectance_compute(-1.0, 100.0, 40000.0, &limits, &r),
                 AGX_REFLECTANCE_ERR_INVALID_INPUT);
    CHECK_EQ_INT(agx_reflectance_compute(NAN, 100.0, 40000.0, &limits, &r),
                 AGX_REFLECTANCE_ERR_INVALID_INPUT);
    CHECK_EQ_INT(agx_reflectance_compute(INFINITY, 100.0, 40000.0, &limits, &r),
                 AGX_REFLECTANCE_ERR_INVALID_INPUT);

    /* The denominator is the limiting factor: a very bright sample can exceed
     * the physical ceiling instead of being silently clamped. */
    CHECK_EQ_INT(agx_reflectance_compute(65000.0, 100.0, 40000.0, &limits, &r),
                 AGX_REFLECTANCE_ERR_OUT_OF_RANGE);

    CHECK_STR_EQ(agx_reflectance_result_str(AGX_REFLECTANCE_ERR_ZERO_DENOMINATOR),
                 "ZERO_DENOMINATOR");
}
