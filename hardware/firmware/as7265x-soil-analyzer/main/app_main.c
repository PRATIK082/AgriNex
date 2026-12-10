/* SPDX-License-Identifier: Apache-2.0 */
/*
 * AgriNex Soil Analyser firmware entry point.
 *
 * Boot order matters: identity and sensor bring-up first, then storage and the
 * HTTP/WebSocket transports, then the scan engine callback wiring, then the
 * isolated SoftAP. A missing spectrometer never blocks the API: /device and
 * /status stay truthful and /scan returns NOT_READY.
 */
#include "agx_device.h"
#include "agx_http.h"
#include "agx_led_control.h"
#include "agx_scan_engine.h"
#include "agx_storage.h"
#include "agx_wifi.h"
#include "agx_ws.h"

#include "esp_log.h"
#include "nvs_flash.h"

static const char *TAG = "app_main";

static esp_err_t init_nvs(void)
{
    esp_err_t err = nvs_flash_init();
    if (err == ESP_ERR_NVS_NO_FREE_PAGES || err == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        ESP_ERROR_CHECK(nvs_flash_erase());
        err = nvs_flash_init();
    }
    return err;
}

void app_main(void)
{
    ESP_ERROR_CHECK(init_nvs());

    esp_err_t err = agx_device_init();
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "device init failed: %s", esp_err_to_name(err));
    }
    ESP_LOGI(TAG, "device %s, sensor %s", agx_device_id(),
             agx_device_sensor_present() ? "present" : "NOT FITTED");

    err = agx_storage_init();
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "scan storage unavailable: %s", esp_err_to_name(err));
    }

    err = agx_led_init();
    if (err != ESP_OK) {
        ESP_LOGW(TAG, "illumination unavailable: %s", esp_err_to_name(err));
    }

    httpd_handle_t server = NULL;
    err = agx_http_start(&server);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "HTTP server failed: %s", esp_err_to_name(err));
    }

    err = agx_scan_engine_init(agx_ws_on_scan_event, NULL);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "scan engine init failed: %s", esp_err_to_name(err));
    }

    err = agx_wifi_start();
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "SoftAP failed: %s", esp_err_to_name(err));
        return;
    }
    ESP_LOGI(TAG, "ready: join '%s' and open http://agrinex-soil.local/",
             agx_wifi_ssid());
}
