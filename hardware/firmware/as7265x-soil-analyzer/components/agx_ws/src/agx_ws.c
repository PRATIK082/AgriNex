/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_ws.h"

#include "agx_core/agx_frame.h"
#include "agx_device.h"

#include "esp_log.h"
#include "esp_timer.h"
#include "freertos/FreeRTOS.h"
#include "freertos/queue.h"
#include "freertos/semphr.h"
#include "freertos/task.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define AGX_WS_MAX_CLIENTS 4
#define AGX_WS_QUEUE_DEPTH 24
#define AGX_WS_DEVICE_JSON_CAP 8192
#define AGX_WS_MAX_CLIENT_FRAME 4096
#define AGX_WS_HEARTBEAT_MS 10000

static const char *TAG = "agx_ws";

typedef struct {
    uint8_t *data;
    size_t len;
} ws_out_t;

static httpd_handle_t s_server;
static SemaphoreHandle_t s_clients_lock;
static int s_clients[AGX_WS_MAX_CLIENTS];
static QueueHandle_t s_queue;
static TaskHandle_t s_task;
static volatile bool s_running;
static uint32_t s_sequence;
static uint32_t s_dropped;

static void clients_init(void)
{
    for (size_t i = 0; i < AGX_WS_MAX_CLIENTS; ++i) {
        s_clients[i] = -1;
    }
}

static void client_add(int fd)
{
    xSemaphoreTake(s_clients_lock, portMAX_DELAY);
    for (size_t i = 0; i < AGX_WS_MAX_CLIENTS; ++i) {
        if (s_clients[i] == fd) {
            xSemaphoreGive(s_clients_lock);
            return;
        }
    }
    for (size_t i = 0; i < AGX_WS_MAX_CLIENTS; ++i) {
        if (s_clients[i] < 0) {
            s_clients[i] = fd;
            xSemaphoreGive(s_clients_lock);
            return;
        }
    }
    xSemaphoreGive(s_clients_lock);
    ESP_LOGW(TAG, "client limit reached; fd %d not tracked", fd);
}

static void client_remove(int fd)
{
    xSemaphoreTake(s_clients_lock, portMAX_DELAY);
    for (size_t i = 0; i < AGX_WS_MAX_CLIENTS; ++i) {
        if (s_clients[i] == fd) {
            s_clients[i] = -1;
        }
    }
    xSemaphoreGive(s_clients_lock);
}

static size_t client_snapshot(int *out)
{
    size_t count = 0;
    xSemaphoreTake(s_clients_lock, portMAX_DELAY);
    for (size_t i = 0; i < AGX_WS_MAX_CLIENTS; ++i) {
        if (s_clients[i] >= 0) {
            out[count++] = s_clients[i];
        }
    }
    xSemaphoreGive(s_clients_lock);
    return count;
}

static bool broadcast(const uint8_t *frame, size_t len)
{
    int fds[AGX_WS_MAX_CLIENTS];
    size_t count = client_snapshot(fds);
    if (count == 0) {
        return true;
    }

    httpd_ws_frame_t ws = {
        .type = HTTPD_WS_TYPE_BINARY,
        .payload = (uint8_t *)frame,
        .len = len,
    };
    bool ok = true;
    for (size_t i = 0; i < count; ++i) {
        esp_err_t err = httpd_ws_send_frame_async(s_server, fds[i], &ws);
        if (err != ESP_OK) {
            ESP_LOGW(TAG, "send to fd %d failed: %s", fds[i],
                     esp_err_to_name(err));
            client_remove(fds[i]);
            ok = false;
        } else {
            agx_device_note_ws_frame();
        }
    }
    return ok;
}

/* Encodes payload as one AGX1 frame and hands it to the broadcaster task. */
static void publish(uint8_t msg_type, const char *payload)
{
    if (!s_running || s_server == NULL) {
        return;
    }
    size_t payload_len = strlen(payload);
    size_t frame_len = agx_frame_encoded_size(payload_len);
    uint8_t *frame = malloc(frame_len);
    if (frame == NULL) {
        agx_device_counter_inc(&s_dropped);
        return;
    }
    agx_frame_result_t result = AGX_FRAME_RESULT_OK;
    size_t encoded = agx_frame_encode(msg_type, ++s_sequence, 0, payload,
                                      payload_len, frame, frame_len, &result);
    if (encoded == 0) {
        ESP_LOGW(TAG, "frame encode failed: %s", agx_frame_result_str(result));
        free(frame);
        agx_device_counter_inc(&s_dropped);
        return;
    }

    ws_out_t item = {.data = frame, .len = encoded};
    if (xQueueSend(s_queue, &item, 0) != pdTRUE) {
        ESP_LOGW(TAG, "outbound queue full; dropping frame");
        free(frame);
        agx_device_counter_inc(&s_dropped);
    }
}

void agx_ws_on_scan_event(const agx_scan_event_t *event, void *ctx)
{
    (void)ctx;
    if (event == NULL) {
        return;
    }
    char payload[512];

    switch (event->type) {
    case AGX_SCAN_EVENT_PROGRESS:
        snprintf(payload, sizeof(payload),
                 "{\"scan_id\":\"%s\",\"progress\":%u,\"state\":\"%s\","
                 "\"phase\":\"%s\",\"replicates_done\":%u}",
                 event->scan_id != NULL ? event->scan_id : "",
                 (unsigned)event->progress,
                 agx_state_str_json(event->state),
                 event->phase != NULL ? event->phase : "",
                 (unsigned)event->replicates_done);
        publish(AGX_MSG_SCAN_PROGRESS, payload);
        break;
    case AGX_SCAN_EVENT_COMPLETE:
        snprintf(payload, sizeof(payload),
                 "{\"scan_id\":\"%s\",\"state\":\"complete\","
                 "\"qc_passed\":%s}",
                 event->scan_id != NULL ? event->scan_id : "",
                 event->qc_passed ? "true" : "false");
        publish(AGX_MSG_SCAN_COMPLETE, payload);
        break;
    case AGX_SCAN_EVENT_ABORTED:
        snprintf(payload, sizeof(payload),
                 "{\"scan_id\":\"%s\",\"state\":\"aborted\"}",
                 event->scan_id != NULL ? event->scan_id : "");
        publish(AGX_MSG_SCAN_ABORT, payload);
        break;
    case AGX_SCAN_EVENT_ERROR:
        snprintf(payload, sizeof(payload),
                 "{\"code\":\"%s\",\"message\":\"scan failed\"}",
                 agx_fault_str(event->fault));
        publish(AGX_MSG_ERROR, payload);
        break;
    default:
        break;
    }
}

static esp_err_t ws_handler(httpd_req_t *req)
{
    int fd = httpd_req_to_sockfd(req);
    if (req->method == HTTP_GET) {
        client_add(fd);
        agx_device_note_ws_frame();

        char *device = malloc(AGX_WS_DEVICE_JSON_CAP);
        if (device != NULL) {
            size_t len = 0;
            if (agx_device_info_json(device, AGX_WS_DEVICE_JSON_CAP, &len) ==
                ESP_OK) {
                size_t frame_len = agx_frame_encoded_size(len);
                uint8_t *frame = malloc(frame_len);
                if (frame != NULL) {
                    agx_frame_result_t result = AGX_FRAME_RESULT_OK;
                    size_t encoded = agx_frame_encode(
                        AGX_MSG_DEVICE_INFO, ++s_sequence, 0, device, len,
                        frame, frame_len, &result);
                    if (encoded > 0) {
                        httpd_ws_frame_t out = {
                            .type = HTTPD_WS_TYPE_BINARY,
                            .payload = frame,
                            .len = encoded,
                        };
                        (void)httpd_ws_send_frame(req, &out);
                        agx_device_note_ws_frame();
                    }
                    free(frame);
                }
            }
            free(device);
        }
        return ESP_OK;
    }

    httpd_ws_frame_t frame = {
        .type = HTTPD_WS_TYPE_BINARY,
        .payload = NULL,
        .len = 0,
    };
    esp_err_t err = httpd_ws_recv_frame(req, &frame, 0);
    if (err != ESP_OK) {
        return err;
    }
    if (frame.len > AGX_WS_MAX_CLIENT_FRAME) {
        client_remove(fd);
        return ESP_ERR_INVALID_SIZE;
    }
    if (frame.len == 0) {
        return ESP_OK;
    }

    uint8_t *buf = calloc(1, frame.len);
    if (buf == NULL) {
        return ESP_ERR_NO_MEM;
    }
    frame.payload = buf;
    err = httpd_ws_recv_frame(req, &frame, frame.len);
    if (err == ESP_OK) {
        agx_device_note_ws_frame();
        agx_frame_view_t view = {0};
        if (agx_frame_decode(buf, frame.len, &view) == AGX_FRAME_RESULT_OK &&
            view.msg_type == AGX_MSG_HELLO) {
            char *device = malloc(AGX_WS_DEVICE_JSON_CAP);
            if (device != NULL) {
                size_t len = 0;
                if (agx_device_info_json(device, AGX_WS_DEVICE_JSON_CAP,
                                         &len) == ESP_OK) {
                    size_t out_len = agx_frame_encoded_size(len);
                    uint8_t *out = malloc(out_len);
                    if (out != NULL) {
                        agx_frame_result_t result = AGX_FRAME_RESULT_OK;
                        size_t encoded = agx_frame_encode(
                            AGX_MSG_DEVICE_INFO, ++s_sequence, 0, device, len,
                            out, out_len, &result);
                        if (encoded > 0) {
                            httpd_ws_frame_t reply = {
                                .type = HTTPD_WS_TYPE_BINARY,
                                .payload = out,
                                .len = encoded,
                            };
                            (void)httpd_ws_send_frame(req, &reply);
                            agx_device_note_ws_frame();
                        }
                        free(out);
                    }
                }
                free(device);
            }
        }
    }
    free(buf);
    return err;
}

static void broadcaster_task(void *arg)
{
    (void)arg;
    ws_out_t item;
    while (s_running) {
        if (xQueueReceive(s_queue, &item, pdMS_TO_TICKS(AGX_WS_HEARTBEAT_MS)) ==
            pdTRUE) {
            (void)broadcast(item.data, item.len);
            free(item.data);
            continue;
        }
        char payload[96];
        int64_t uptime_ms = esp_timer_get_time() / 1000;
        snprintf(payload, sizeof(payload),
                 "{\"uptime_ms\":%lld,\"state\":\"%s\"}",
                 (long long)uptime_ms,
                 agx_state_str_json(agx_scan_engine_state()));
        size_t payload_len = strlen(payload);
        size_t frame_len = agx_frame_encoded_size(payload_len);
        uint8_t *frame = malloc(frame_len);
        if (frame != NULL) {
            agx_frame_result_t result = AGX_FRAME_RESULT_OK;
            size_t encoded = agx_frame_encode(AGX_MSG_HEARTBEAT, ++s_sequence,
                                              0, payload, payload_len, frame,
                                              frame_len, &result);
            if (encoded > 0) {
                (void)broadcast(frame, encoded);
            }
            free(frame);
        }
    }
    s_task = NULL;
    vTaskDelete(NULL);
}

esp_err_t agx_ws_init(httpd_handle_t server)
{
    if (server == NULL || s_running) {
        return ESP_ERR_INVALID_ARG;
    }
    s_server = server;
    s_clients_lock = xSemaphoreCreateMutex();
    s_queue = xQueueCreate(AGX_WS_QUEUE_DEPTH, sizeof(ws_out_t));
    if (s_clients_lock == NULL || s_queue == NULL) {
        return ESP_ERR_NO_MEM;
    }
    clients_init();

    httpd_uri_t uri = {
        .uri = "/ws/v1",
        .method = HTTP_GET,
        .handler = ws_handler,
        .user_ctx = NULL,
        .is_websocket = true,
        .handle_ws_control_frames = false,
        .supported_subprotocol = NULL,
    };
    esp_err_t err = httpd_register_uri_handler(server, &uri);
    if (err != ESP_OK) {
        return err;
    }

    s_running = true;
    if (xTaskCreate(broadcaster_task, "agx_ws", 4096, NULL, 5, &s_task) !=
        pdPASS) {
        s_running = false;
        return ESP_ERR_NO_MEM;
    }
    ESP_LOGI(TAG, "WebSocket /ws/v1 ready");
    return ESP_OK;
}

void agx_ws_stop(void)
{
    if (!s_running) {
        return;
    }
    s_running = false;
    while (s_task != NULL) {
        vTaskDelay(pdMS_TO_TICKS(10));
    }
    ws_out_t item;
    while (xQueueReceive(s_queue, &item, 0) == pdTRUE) {
        free(item.data);
    }
    vQueueDelete(s_queue);
    s_queue = NULL;
    vSemaphoreDelete(s_clients_lock);
    s_clients_lock = NULL;
    s_server = NULL;
}
