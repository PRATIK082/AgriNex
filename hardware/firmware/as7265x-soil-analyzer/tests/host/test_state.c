/* SPDX-License-Identifier: Apache-2.0 */
#include "test_util.h"

#include "agx_core/agx_state.h"

void test_state(void)
{
    agx_scan_sm_t sm;

    agx_sm_init(&sm);
    CHECK_EQ_INT(sm.state, AGX_STATE_IDLE);
    CHECK(!agx_sm_is_active(&sm));
    CHECK_EQ_INT(agx_sm_stage_done(&sm, 1), AGX_SM_ERR_INVALID_TRANSITION);
    CHECK_EQ_INT(agx_sm_complete(&sm, 1), AGX_SM_ERR_INVALID_TRANSITION);
    CHECK_EQ_INT(agx_sm_abort(&sm, 1), AGX_SM_ERR_INVALID_TRANSITION);

    CHECK_EQ_INT(agx_sm_begin_warmup(&sm, 10), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_WARMUP);
    CHECK_STR_EQ(agx_state_str_json(sm.state), "idle");
    CHECK_EQ_INT(agx_sm_start(&sm, 20, true, true), AGX_SM_ERR_NOT_READY);
    CHECK_EQ_INT(agx_sm_warmup_done(&sm, 30), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_IDLE);

    CHECK_EQ_INT(agx_sm_start(&sm, 100, true, true), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_DARK);
    CHECK(agx_sm_is_active(&sm));
    CHECK_EQ_INT(sm.started_ms, 100);
    /* Duplicate start while active must be rejected. */
    CHECK_EQ_INT(agx_sm_start(&sm, 101, true, true), AGX_SM_ERR_BUSY);
    CHECK_EQ_INT(sm.state, AGX_STATE_DARK);

    CHECK_EQ_INT(agx_sm_stage_done(&sm, 110), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_WHITE);
    CHECK_EQ_INT(agx_sm_stage_done(&sm, 120), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_SAMPLE);
    CHECK_EQ_INT(agx_sm_stage_done(&sm, 130), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_QC);
    CHECK_EQ_INT(agx_sm_complete(&sm, 140), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_COMPLETE);
    CHECK(!agx_sm_is_active(&sm));

    /* A completed scan can be followed by a new one. */
    CHECK_EQ_INT(agx_sm_start(&sm, 200, false, false), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_SAMPLE);
    CHECK_EQ_INT(agx_sm_abort(&sm, 210), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_ABORTED);
    CHECK_EQ_INT(agx_sm_abort(&sm, 211), AGX_SM_OK); /* idempotent */

    CHECK_EQ_INT(agx_sm_start(&sm, 300, true, false), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_DARK);
    CHECK_EQ_INT(agx_sm_stage_done(&sm, 310), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_SAMPLE);
    CHECK_EQ_INT(agx_sm_fail(&sm, 320, AGX_FAULT_OVER_TEMPERATURE), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_ERROR);
    CHECK_EQ_INT(sm.fault, AGX_FAULT_OVER_TEMPERATURE);

    CHECK_EQ_INT(agx_sm_start(&sm, 400, true, true), AGX_SM_OK);
    CHECK_EQ_INT(agx_sm_stage_done(&sm, 410), AGX_SM_OK);
    CHECK_EQ_INT(agx_sm_stage_done(&sm, 420), AGX_SM_OK);
    CHECK_EQ_INT(agx_sm_stage_done(&sm, 430), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_QC);
    CHECK_EQ_INT(agx_sm_complete(&sm, 440), AGX_SM_OK);
    CHECK_EQ_INT(sm.state, AGX_STATE_COMPLETE);
    CHECK_EQ_INT(agx_sm_fail(&sm, 441, AGX_FAULT_LOW_SIGNAL), AGX_SM_OK);
    CHECK_EQ_INT(sm.fault, AGX_FAULT_LOW_SIGNAL);

    CHECK_STR_EQ(agx_state_str_json(AGX_STATE_COMPLETE), "complete");
    CHECK_STR_EQ(agx_state_str_json(AGX_STATE_ABORTED), "aborted");
    CHECK_STR_EQ(agx_sm_result_str(AGX_SM_ERR_BUSY), "BUSY");
}
