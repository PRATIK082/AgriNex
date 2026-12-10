/* SPDX-License-Identifier: Apache-2.0 */
#ifndef AGX_STATE_H
#define AGX_STATE_H

#include "agx_core/agx_core.h"

#include <stdbool.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/*
 * Scan state machine. WARMUP is a device-level state that exists before a scan
 * starts; it is reported as "idle" in JSON. An active scan (DARK/WHITE/SAMPLE/
 * QC) rejects a second start with AGX_SM_ERR_BUSY.
 */
typedef struct {
    agx_scan_state_t state;
    agx_fault_t fault;
    bool need_dark;
    bool need_white;
    uint64_t started_ms;
    uint64_t stage_started_ms;
    uint32_t transitions;
} agx_scan_sm_t;

typedef enum {
    AGX_SM_OK = 0,
    AGX_SM_ERR_BUSY,
    AGX_SM_ERR_NOT_READY,
    AGX_SM_ERR_INVALID_TRANSITION
} agx_sm_result_t;

const char *agx_sm_result_str(agx_sm_result_t result);

void agx_sm_init(agx_scan_sm_t *sm);
bool agx_sm_is_active(const agx_scan_sm_t *sm);
agx_sm_result_t agx_sm_begin_warmup(agx_scan_sm_t *sm, uint64_t now_ms);
agx_sm_result_t agx_sm_warmup_done(agx_scan_sm_t *sm, uint64_t now_ms);
/* Starts a new scan. Duplicate starts while active return AGX_SM_ERR_BUSY. */
agx_sm_result_t agx_sm_start(agx_scan_sm_t *sm, uint64_t now_ms,
                             bool need_dark, bool need_white);
agx_sm_result_t agx_sm_stage_done(agx_scan_sm_t *sm, uint64_t now_ms);
agx_sm_result_t agx_sm_complete(agx_scan_sm_t *sm, uint64_t now_ms);
agx_sm_result_t agx_sm_abort(agx_scan_sm_t *sm, uint64_t now_ms);
agx_sm_result_t agx_sm_fail(agx_scan_sm_t *sm, uint64_t now_ms, agx_fault_t fault);

#ifdef __cplusplus
}
#endif

#endif /* AGX_STATE_H */
