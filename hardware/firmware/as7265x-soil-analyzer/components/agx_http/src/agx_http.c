/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_http.h"

#include "agx_core/agx_core.h"
#include "agx_core/agx_scan.h"
#include "agx_device.h"
#include "agx_scan_engine.h"
#include "agx_storage.h"
#include "agx_ws.h"

#include "cJSON.h"
#include "esp_log.h"

#include <stdlib.h>
#include <string.h>

#define AGX_API_PREFIX "/api/v1"
#define AGX_HTTP_MAX_BODY 1024
#define AGX_HTTP_DEVICE_JSON_CAP 4096
#define AGX_HTTP_SCAN_JSON_CAP (AGX_SCAN_JSON_MAX)

static const char *TAG = "agx_http";
static httpd_handle_t s_server;

static esp_err_t send_json(httpd_req_t *req, const char *status, const char *body,
                           size_t len)
{
    httpd_resp_set_status(req, status);
    httpd_resp_set_type(req, "application/json");
    httpd_resp_set_hdr(req, "Cache-Control", "no-store");
    return httpd_resp_send(req, body, len);
}

static esp_err_t send_error(httpd_req_t *req, const char *status, const char *code,
                            const char *message)
{
    char body[192];
    snprintf(body, sizeof(body), "{\"code\":\"%s\",\"message\":\"%s\"}", code,
             message);
    return send_json(req, status, body, strlen(body));
}

static esp_err_t send_document(httpd_req_t *req, char *document, size_t len)
{
    esp_err_t err = send_json(req, "200 OK", document, len);
    free(document);
    return err;
}

static esp_err_t read_body(httpd_req_t *req, char *buf, size_t cap, size_t *out_len)
{
    size_t total = 0;
    if (req->content_len == 0 || req->content_len >= cap) {
        return ESP_ERR_INVALID_SIZE;
    }
    while (total < req->content_len) {
        int received = httpd_req_recv(req, buf + total, req->content_len - total);
        if (received == HTTPD_SOCK_ERR_TIMEOUT) {
            continue;
        }
        if (received <= 0) {
            return ESP_FAIL;
        }
        total += (size_t)received;
    }
    buf[total] = '\0';
    *out_len = total;
    return ESP_OK;
}

static char *alloc_document(size_t cap)
{
    return calloc(1, cap);
}

/* ---- GET ---------------------------------------------------------------- */

static esp_err_t handle_device(httpd_req_t *req)
{
    agx_device_note_http_request();
    char *doc = alloc_document(AGX_HTTP_DEVICE_JSON_CAP);
    if (doc == NULL) {
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "out of memory");
    }
    size_t len = 0;
    if (agx_device_info_json(doc, AGX_HTTP_DEVICE_JSON_CAP, &len) != ESP_OK) {
        free(doc);
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "device document failed");
    }
    return send_document(req, doc, len);
}

static esp_err_t handle_status(httpd_req_t *req)
{
    agx_device_note_http_request();
    char raw[2048];
    size_t len = 0;
    if (agx_device_status_json(raw, sizeof(raw), &len) != ESP_OK) {
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "status document failed");
    }

    cJSON *root = cJSON_Parse(raw);
    if (root == NULL) {
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "status parse failed");
    }
    cJSON_AddStringToObject(root, "state",
                            agx_state_str_json(agx_scan_engine_state()));
    if (agx_scan_engine_fault() == AGX_FAULT_NONE) {
        cJSON_AddNullToObject(root, "fault");
    } else {
        cJSON_AddStringToObject(root, "fault",
                                agx_fault_str(agx_scan_engine_fault()));
    }
    cJSON_AddNumberToObject(root, "calibration_revision",
                            (double)agx_device_calibration_revision());

    char *body = cJSON_PrintUnformatted(root);
    cJSON_Delete(root);
    if (body == NULL) {
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "status render failed");
    }
    esp_err_t err = send_json(req, "200 OK", body, strlen(body));
    cJSON_free(body);
    return err;
}

static esp_err_t handle_calibration(httpd_req_t *req)
{
    agx_device_note_http_request();
    char *doc = alloc_document(2048);
    if (doc == NULL) {
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "out of memory");
    }
    size_t len = 0;
    if (agx_device_calibration_json(doc, 2048, &len) != ESP_OK) {
        free(doc);
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "calibration document failed");
    }
    return send_document(req, doc, len);
}

static esp_err_t handle_diagnostics(httpd_req_t *req)
{
    agx_device_note_http_request();
    char *doc = alloc_document(4096);
    if (doc == NULL) {
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "out of memory");
    }
    size_t len = 0;
    if (agx_device_diagnostics_json(doc, 4096, &len) != ESP_OK) {
        free(doc);
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "diagnostics document failed");
    }
    return send_document(req, doc, len);
}

static esp_err_t handle_scan_list(httpd_req_t *req)
{
    agx_device_note_http_request();
    size_t limit = 32;
    char before[AGX_SCAN_ID_MAX] = {0};
    char query[192];
    if (httpd_req_get_url_query_str(req, query, sizeof(query)) == ESP_OK) {
        char value[64];
        if (httpd_query_key_value(query, "limit", value, sizeof(value)) == ESP_OK) {
            unsigned long parsed = strtoul(value, NULL, 10);
            if (parsed > 0) {
                limit = parsed > 64 ? 64 : parsed;
            }
        }
        if (httpd_query_key_value(query, "before", value, sizeof(value)) ==
                ESP_OK &&
            strlen(value) < sizeof(before)) {
            strcpy(before, value);
        }
    }

    char *doc = alloc_document(16384);
    if (doc == NULL) {
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "out of memory");
    }
    size_t len = 0;
    esp_err_t err = agx_storage_list_json(doc, 16384, &len, (int)limit,
                                          before[0] != '\0' ? before : NULL);
    if (err != ESP_OK) {
        free(doc);
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "scan list failed");
    }
    return send_document(req, doc, len);
}

static esp_err_t handle_scan_get(httpd_req_t *req)
{
    agx_device_note_http_request();
    const char *prefix = AGX_API_PREFIX "/scans/";
    const char *id = req->uri + strlen(prefix);
    if (id[0] == '\0' || strlen(id) >= AGX_SCAN_ID_MAX) {
        return send_error(req, "404 Not Found", "NOT_FOUND", "unknown scan");
    }

    char *doc = alloc_document(AGX_HTTP_SCAN_JSON_CAP);
    if (doc == NULL) {
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "out of memory");
    }
    size_t len = 0;
    esp_err_t err = agx_storage_load_scan(id, doc, AGX_HTTP_SCAN_JSON_CAP, &len);
    if (err != ESP_OK) {
        free(doc);
        return send_error(req, "404 Not Found", "NOT_FOUND", "unknown scan");
    }
    return send_document(req, doc, len);
}

/* ---- POST --------------------------------------------------------------- */

static bool parse_illumination(cJSON *root, agx_illumination_t *out)
{
    cJSON *item = cJSON_GetObjectItemCaseSensitive(root, "illumination");
    if (!cJSON_IsString(item)) {
        return false;
    }
    if (strcmp(item->valuestring, "white") == 0) {
        *out = AGX_ILLUM_WHITE;
        return true;
    }
    if (strcmp(item->valuestring, "uv") == 0) {
        *out = AGX_ILLUM_UV;
        return true;
    }
    if (strcmp(item->valuestring, "ir") == 0) {
        *out = AGX_ILLUM_IR;
        return true;
    }
    if (strcmp(item->valuestring, "ambient") == 0) {
        *out = AGX_ILLUM_AMBIENT;
        return true;
    }
    if (strcmp(item->valuestring, "uv_white") == 0) {
        *out = AGX_ILLUM_UV_WHITE;
        return true;
    }
    if (strcmp(item->valuestring, "uv_ir") == 0) {
        *out = AGX_ILLUM_UV_IR;
        return true;
    }
    if (strcmp(item->valuestring, "white_ir") == 0) {
        *out = AGX_ILLUM_WHITE_IR;
        return true;
    }
    if (strcmp(item->valuestring, "all") == 0) {
        *out = AGX_ILLUM_ALL;
        return true;
    }
    return false;
}

static esp_err_t handle_scan_start(httpd_req_t *req)
{
    agx_device_note_http_request();
    char body[AGX_HTTP_MAX_BODY];
    size_t len = 0;
    if (read_body(req, body, sizeof(body), &len) != ESP_OK) {
        return send_error(req, "400 Bad Request", "BAD_REQUEST", "invalid body");
    }

    cJSON *root = cJSON_Parse(body);
    if (root == NULL) {
        return send_error(req, "400 Bad Request", "BAD_REQUEST", "invalid JSON");
    }

    agx_scan_request_t request = {
        .replicates = 3,
        .illumination = AGX_ILLUM_WHITE,
        .led_current_ma = 50,
        .integration_ms = 140.0,
        .gain = 16,
        .capture_dark = true,
        .capture_white = true,
        .sample_id = NULL,
    };
    bool valid = true;
    cJSON *item = NULL;

    item = cJSON_GetObjectItemCaseSensitive(root, "replicates");
    if (cJSON_IsNumber(item)) {
        int value = item->valueint;
        if (value < 1 || value > AGX_MAX_REPLICATES) {
            valid = false;
        } else {
            request.replicates = (uint8_t)value;
        }
    }
    item = cJSON_GetObjectItemCaseSensitive(root, "mode");
    if (cJSON_IsString(item) && strcmp(item->valuestring, "sample") != 0) {
        valid = false;
    }
    if (cJSON_HasObjectItem(root, "illumination") &&
        !parse_illumination(root, &request.illumination)) {
        valid = false;
    }
    item = cJSON_GetObjectItemCaseSensitive(root, "led_current_ma");
    if (cJSON_IsNumber(item)) {
        int value = item->valueint;
        if (value < 12 || value > 100) {
            valid = false;
        } else {
            request.led_current_ma = (uint16_t)value;
        }
    }
    item = cJSON_GetObjectItemCaseSensitive(root, "integration_ms");
    if (cJSON_IsNumber(item)) {
        double value = item->valuedouble;
        if (value < 2.78 || value > 711.0) {
            valid = false;
        } else {
            request.integration_ms = value;
        }
    }
    item = cJSON_GetObjectItemCaseSensitive(root, "gain");
    if (cJSON_IsNumber(item)) {
        int value = item->valueint;
        if (value != 1 && value != 3 && value != 16 && value != 64) {
            valid = false;
        } else {
            request.gain = (uint8_t)value;
        }
    }
    item = cJSON_GetObjectItemCaseSensitive(root, "capture_dark");
    if (cJSON_IsBool(item)) {
        request.capture_dark = cJSON_IsTrue(item);
    }
    item = cJSON_GetObjectItemCaseSensitive(root, "capture_white");
    if (cJSON_IsBool(item)) {
        request.capture_white = cJSON_IsTrue(item);
    }
    item = cJSON_GetObjectItemCaseSensitive(root, "sample_id");
    if (cJSON_IsString(item)) {
        request.sample_id = item->valuestring;
    }

    if (!valid) {
        cJSON_Delete(root);
        return send_error(req, "400 Bad Request", "BAD_REQUEST",
                          "request outside contract");
    }
    if (!agx_device_sensor_present()) {
        cJSON_Delete(root);
        return send_error(req, "503 Service Unavailable", "NOT_READY",
                          "spectrometer not ready");
    }

    char scan_id[AGX_SCAN_ID_MAX] = {0};
    esp_err_t err = agx_scan_engine_start(&request, scan_id, sizeof(scan_id));
    cJSON_Delete(root);

    if (err == ESP_ERR_INVALID_STATE) {
        return send_error(req, "409 Conflict", "BUSY", "scan already running");
    }
    if (err == ESP_ERR_INVALID_ARG) {
        return send_error(req, "400 Bad Request", "BAD_REQUEST",
                          "request outside contract");
    }
    if (err != ESP_OK) {
        return send_error(req, "503 Service Unavailable", "NOT_READY",
                          "scan engine unavailable");
    }

    char response[128];
    snprintf(response, sizeof(response),
             "{\"scan_id\":\"%s\",\"state\":\"%s\"}", scan_id,
             agx_state_str_json(agx_scan_engine_state()));
    esp_err_t sent = send_json(req, "202 Accepted", response, strlen(response));
    return sent;
}

static esp_err_t handle_scan_abort(httpd_req_t *req)
{
    agx_device_note_http_request();
    const char *prefix = AGX_API_PREFIX "/scan/";
    const char *id = req->uri + strlen(prefix);
    const char *suffix = strstr(id, "/abort");
    if (suffix == NULL || suffix[strlen("/abort")] != '\0' ||
        (size_t)(suffix - id) >= AGX_SCAN_ID_MAX) {
        return send_error(req, "404 Not Found", "NOT_FOUND", "unknown scan");
    }
    esp_err_t err = agx_scan_engine_abort();
    if (err == ESP_ERR_NOT_FOUND) {
        return send_error(req, "404 Not Found", "NOT_FOUND", "no active scan");
    }
    if (err != ESP_OK) {
        return send_error(req, "409 Conflict", "BUSY", "abort not accepted");
    }
    char response[128];
    snprintf(response, sizeof(response),
             "{\"scan_id\":\"%.*s\",\"state\":\"aborted\"}", (int)(suffix - id),
             id);
    return send_json(req, "200 OK", response, strlen(response));
}

static esp_err_t handle_reference(httpd_req_t *req, agx_scan_mode_t kind)
{
    agx_device_note_http_request();
    if (!agx_device_sensor_present()) {
        return send_error(req, "503 Service Unavailable", "NOT_READY",
                          "spectrometer not ready");
    }
    agx_reference_t reference;
    esp_err_t err = agx_scan_engine_capture_reference(kind, &reference);
    if (err == ESP_ERR_INVALID_STATE) {
        return send_error(req, "409 Conflict", "BUSY", "scan already running");
    }
    if (err != ESP_OK) {
        return send_error(req, "503 Service Unavailable", "NOT_READY",
                          "reference capture failed");
    }
    char doc[AGX_REFERENCE_JSON_MAX];
    size_t len = 0;
    if (agx_reference_to_json(&reference, doc, sizeof(doc), &len) != AGX_OK) {
        return send_error(req, "500 Internal Server Error", "INTERNAL_FAULT",
                          "reference render failed");
    }
    return send_json(req, "200 OK", doc, len);
}

static esp_err_t handle_reference_dark(httpd_req_t *req)
{
    return handle_reference(req, AGX_MODE_DARK);
}

static esp_err_t handle_reference_white(httpd_req_t *req)
{
    return handle_reference(req, AGX_MODE_WHITE);
}

static esp_err_t register_routes(httpd_handle_t server)
{
    static const httpd_uri_t routes[] = {
        {.uri = AGX_API_PREFIX "/device", .method = HTTP_GET,
         .handler = handle_device},
        {.uri = AGX_API_PREFIX "/status", .method = HTTP_GET,
         .handler = handle_status},
        {.uri = AGX_API_PREFIX "/calibration", .method = HTTP_GET,
         .handler = handle_calibration},
        {.uri = AGX_API_PREFIX "/diagnostics", .method = HTTP_GET,
         .handler = handle_diagnostics},
        {.uri = AGX_API_PREFIX "/scans", .method = HTTP_GET,
         .handler = handle_scan_list},
        {.uri = AGX_API_PREFIX "/scans/*", .method = HTTP_GET,
         .handler = handle_scan_get},
        {.uri = AGX_API_PREFIX "/scan", .method = HTTP_POST,
         .handler = handle_scan_start},
        {.uri = AGX_API_PREFIX "/scan/*", .method = HTTP_POST,
         .handler = handle_scan_abort},
        {.uri = AGX_API_PREFIX "/reference/dark", .method = HTTP_POST,
         .handler = handle_reference_dark},
        {.uri = AGX_API_PREFIX "/reference/white", .method = HTTP_POST,
         .handler = handle_reference_white},
    };
    for (size_t i = 0; i < sizeof(routes) / sizeof(routes[0]); ++i) {
        esp_err_t err = httpd_register_uri_handler(server, &routes[i]);
        if (err != ESP_OK) {
            ESP_LOGE(TAG, "register %s failed: %s", routes[i].uri,
                     esp_err_to_name(err));
            return err;
        }
    }
    return ESP_OK;
}

esp_err_t agx_http_start(httpd_handle_t *out_server)
{
    if (out_server == NULL || s_server != NULL) {
        return ESP_ERR_INVALID_ARG;
    }
    httpd_config_t config = HTTPD_DEFAULT_CONFIG();
    config.server_port = 80;
    config.uri_match_fn = httpd_uri_match_wildcard;
    config.max_uri_handlers = 16;

    httpd_handle_t server = NULL;
    esp_err_t err = httpd_start(&server, &config);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "httpd_start failed: %s", esp_err_to_name(err));
        return err;
    }
    err = register_routes(server);
    if (err != ESP_OK) {
        httpd_stop(server);
        return err;
    }
    err = agx_ws_init(server);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "WebSocket init failed: %s", esp_err_to_name(err));
        httpd_stop(server);
        return err;
    }
    s_server = server;
    *out_server = server;
    ESP_LOGI(TAG, "REST API listening on http://agrinex-soil.local/api/v1");
    return ESP_OK;
}

void agx_http_stop(void)
{
    if (s_server == NULL) {
        return;
    }
    agx_ws_stop();
    httpd_stop(s_server);
    s_server = NULL;
}
