/* SPDX-License-Identifier: Apache-2.0 */
/*
 * AGX1 WebSocket bridge at /ws/v1. Scan-engine events are encoded as AGX1
 * binary frames and broadcast to connected phones. The component is also the
 * scan-engine callback, so HTTP handlers and WebSocket clients observe the
 * same scan lifecycle.
 */
#ifndef AGX_WS_H
#define AGX_WS_H

#include "agx_scan_engine.h"

#include "esp_err.h"
#include "esp_http_server.h"

#ifdef __cplusplus
extern "C" {
#endif

/* Registers /ws/v1 on an already started HTTP server and starts the
 * broadcaster task. */
esp_err_t agx_ws_init(httpd_handle_t server);
void agx_ws_stop(void);

/* Callback compatible with agx_scan_engine_init(). */
void agx_ws_on_scan_event(const agx_scan_event_t *event, void *ctx);

#ifdef __cplusplus
}
#endif

#endif /* AGX_WS_H */
