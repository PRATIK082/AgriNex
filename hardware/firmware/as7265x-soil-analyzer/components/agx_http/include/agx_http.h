/* SPDX-License-Identifier: Apache-2.0 */
/*
 * REST API v1 on port 80. Every response is derived from the scan engine,
 * storage ring or device identity; handlers never invent measurements.
 */
#ifndef AGX_HTTP_H
#define AGX_HTTP_H

#include "esp_err.h"
#include "esp_http_server.h"

#ifdef __cplusplus
extern "C" {
#endif

/* Starts the HTTP server, registers REST routes and the /ws/v1 WebSocket. */
esp_err_t agx_http_start(httpd_handle_t *out_server);
void agx_http_stop(void);

#ifdef __cplusplus
}
#endif

#endif /* AGX_HTTP_H */
