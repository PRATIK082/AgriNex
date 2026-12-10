/* SPDX-License-Identifier: Apache-2.0 */
/*
 * Scan orchestration: warm-up, dark reference, white reference (with
 * saturation retry), sample replicates, QC, checksum and storage.
 *
 * The engine owns the AS7265x for the duration of a scan. HTTP handlers must
 * never touch the sensor directly; they ask this component and receive the
 * scan id immediately. Progress and terminal events are delivered through a
 * callback so the transport layer stays replaceable.
 */
#ifndef AGX_SCAN_ENGINE_H
#define AGX_SCAN_ENGINE_H

#include "agx_core/agx_core.h"
#include "agx_core/agx_scan.h"

#include "esp_err.h"

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct {
    uint8_t replicates;           /* 1..5 */
    agx_illumination_t illumination;
    uint16_t led_current_ma;      /* 12..100, rounded by the driver */
    double integration_ms;        /* 2.78..711 */
    uint8_t gain;                 /* 1, 3, 16 or 64 */
    bool capture_dark;
    bool capture_white;
    const char *sample_id;        /* optional, copied */
} agx_scan_request_t;

typedef enum {
    AGX_SCAN_EVENT_PROGRESS = 0,
    AGX_SCAN_EVENT_COMPLETE,
    AGX_SCAN_EVENT_ABORTED,
    AGX_SCAN_EVENT_ERROR
} agx_scan_event_type_t;

typedef struct {
    agx_scan_event_type_t type;
    const char *scan_id;
    agx_scan_state_t state;
    const char *phase;            /* short machine-readable stage name */
    uint8_t progress;             /* 0..100 */
    uint8_t replicates_done;
    bool qc_passed;
    agx_fault_t fault;
} agx_scan_event_t;

typedef void (*agx_scan_event_cb_t)(const agx_scan_event_t *event, void *ctx);

esp_err_t agx_scan_engine_init(agx_scan_event_cb_t callback, void *callback_ctx);

/*
 * Starts a scan and returns the assigned id immediately. Returns
 * ESP_ERR_INVALID_STATE when a scan is already active, ESP_ERR_NOT_FOUND when
 * the sensor is absent and ESP_ERR_INVALID_ARG for an out-of-contract request.
 * The callback receives progress from the scan task.
 */
esp_err_t agx_scan_engine_start(const agx_scan_request_t *request,
                                char *scan_id_out, size_t scan_id_cap);

/* Requests an abort of the running scan. Returns ESP_ERR_NOT_FOUND when idle. */
esp_err_t agx_scan_engine_abort(void);

bool agx_scan_engine_busy(void);
agx_scan_state_t agx_scan_engine_state(void);
agx_fault_t agx_scan_engine_fault(void);

/* Copies the most recent terminal record (complete/error/aborted). */
esp_err_t agx_scan_engine_last(agx_scan_record_t *out);

/*
 * Captures a standalone reference for POST /reference/{dark,white}. White
 * references captured here use the on-board white LED; a scan captures its
 * own white reference under the scan illumination so the reflectance model is
 * physically consistent.
 */
esp_err_t agx_scan_engine_capture_reference(agx_scan_mode_t kind,
                                            agx_reference_t *out);

#ifdef __cplusplus
}
#endif

#endif /* AGX_SCAN_ENGINE_H */
