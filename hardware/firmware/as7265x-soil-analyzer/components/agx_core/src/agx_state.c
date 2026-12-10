/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_core/agx_state.h"

const char *agx_sm_result_str(agx_sm_result_t result)
{
    switch (result) {
    case AGX_SM_OK: return "OK";
    case AGX_SM_ERR_BUSY: return "BUSY";
    case AGX_SM_ERR_NOT_READY: return "NOT_READY";
    case AGX_SM_ERR_INVALID_TRANSITION: return "INVALID_TRANSITION";
    default: return "UNKNOWN";
    }
}

void agx_sm_init(agx_scan_sm_t *sm)
{
    if (sm == NULL) {
        return;
    }
    sm->state = AGX_STATE_IDLE;
    sm->fault = AGX_FAULT_NONE;
    sm->need_dark = false;
    sm->need_white = false;
    sm->started_ms = 0;
    sm->stage_started_ms = 0;
    sm->transitions = 0;
}

bool agx_sm_is_active(const agx_scan_sm_t *sm)
{
    if (sm == NULL) {
        return false;
    }
    return sm->state == AGX_STATE_DARK || sm->state == AGX_STATE_WHITE ||
           sm->state == AGX_STATE_SAMPLE || sm->state == AGX_STATE_QC;
}

static void enter(agx_scan_sm_t *sm, agx_scan_state_t state, uint64_t now_ms)
{
    sm->state = state;
    sm->stage_started_ms = now_ms;
    sm->transitions++;
}

agx_sm_result_t agx_sm_begin_warmup(agx_scan_sm_t *sm, uint64_t now_ms)
{
    if (sm == NULL) {
        return AGX_SM_ERR_INVALID_TRANSITION;
    }
    if (agx_sm_is_active(sm)) {
        return AGX_SM_ERR_BUSY;
    }
    if (sm->state == AGX_STATE_WARMUP) {
        return AGX_SM_OK;
    }
    enter(sm, AGX_STATE_WARMUP, now_ms);
    sm->fault = AGX_FAULT_NONE;
    return AGX_SM_OK;
}

agx_sm_result_t agx_sm_warmup_done(agx_scan_sm_t *sm, uint64_t now_ms)
{
    if (sm == NULL || sm->state != AGX_STATE_WARMUP) {
        return AGX_SM_ERR_INVALID_TRANSITION;
    }
    enter(sm, AGX_STATE_IDLE, now_ms);
    return AGX_SM_OK;
}

agx_sm_result_t agx_sm_start(agx_scan_sm_t *sm, uint64_t now_ms,
                             bool need_dark, bool need_white)
{
    if (sm == NULL) {
        return AGX_SM_ERR_INVALID_TRANSITION;
    }
    if (agx_sm_is_active(sm)) {
        return AGX_SM_ERR_BUSY;
    }
    if (sm->state == AGX_STATE_WARMUP) {
        return AGX_SM_ERR_NOT_READY;
    }
    if (sm->state != AGX_STATE_IDLE && sm->state != AGX_STATE_COMPLETE &&
        sm->state != AGX_STATE_ABORTED && sm->state != AGX_STATE_ERROR) {
        return AGX_SM_ERR_INVALID_TRANSITION;
    }

    sm->need_dark = need_dark;
    sm->need_white = need_white;
    sm->started_ms = now_ms;
    sm->fault = AGX_FAULT_NONE;

    if (need_dark) {
        enter(sm, AGX_STATE_DARK, now_ms);
    } else if (need_white) {
        enter(sm, AGX_STATE_WHITE, now_ms);
    } else {
        enter(sm, AGX_STATE_SAMPLE, now_ms);
    }
    return AGX_SM_OK;
}

agx_sm_result_t agx_sm_stage_done(agx_scan_sm_t *sm, uint64_t now_ms)
{
    if (sm == NULL) {
        return AGX_SM_ERR_INVALID_TRANSITION;
    }
    switch (sm->state) {
    case AGX_STATE_DARK:
        if (sm->need_white) {
            enter(sm, AGX_STATE_WHITE, now_ms);
        } else {
            enter(sm, AGX_STATE_SAMPLE, now_ms);
        }
        return AGX_SM_OK;
    case AGX_STATE_WHITE:
        enter(sm, AGX_STATE_SAMPLE, now_ms);
        return AGX_SM_OK;
    case AGX_STATE_SAMPLE:
        enter(sm, AGX_STATE_QC, now_ms);
        return AGX_SM_OK;
    default:
        return AGX_SM_ERR_INVALID_TRANSITION;
    }
}

agx_sm_result_t agx_sm_complete(agx_scan_sm_t *sm, uint64_t now_ms)
{
    if (sm == NULL || sm->state != AGX_STATE_QC) {
        return AGX_SM_ERR_INVALID_TRANSITION;
    }
    enter(sm, AGX_STATE_COMPLETE, now_ms);
    sm->fault = AGX_FAULT_NONE;
    return AGX_SM_OK;
}

agx_sm_result_t agx_sm_abort(agx_scan_sm_t *sm, uint64_t now_ms)
{
    if (sm == NULL) {
        return AGX_SM_ERR_INVALID_TRANSITION;
    }
    if (sm->state == AGX_STATE_ABORTED) {
        return AGX_SM_OK;
    }
    if (!agx_sm_is_active(sm)) {
        return AGX_SM_ERR_INVALID_TRANSITION;
    }
    enter(sm, AGX_STATE_ABORTED, now_ms);
    sm->fault = AGX_FAULT_NONE;
    return AGX_SM_OK;
}

agx_sm_result_t agx_sm_fail(agx_scan_sm_t *sm, uint64_t now_ms, agx_fault_t fault)
{
    if (sm == NULL) {
        return AGX_SM_ERR_INVALID_TRANSITION;
    }
    if (sm->state == AGX_STATE_ERROR) {
        sm->fault = fault;
        return AGX_SM_OK;
    }
    enter(sm, AGX_STATE_ERROR, now_ms);
    sm->fault = (fault == AGX_FAULT_NONE) ? AGX_FAULT_INTERNAL_FAULT : fault;
    return AGX_SM_OK;
}
