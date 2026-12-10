/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_wifi.h"

#include "agx_core/agx_core.h"
#include "agx_device.h"

#include "esp_check.h"
#include "esp_event.h"
#include "esp_log.h"
#include "esp_mac.h"
#include "esp_netif.h"
#include "esp_wifi.h"
#include "mdns.h"

#include <stdio.h>
#include <string.h>

#ifndef CONFIG_AGX_AP_PASSWORD
#define CONFIG_AGX_AP_PASSWORD "agrinex-soil"
#endif
#ifndef CONFIG_AGX_AP_CHANNEL
#define CONFIG_AGX_AP_CHANNEL 6
#endif

#define AGX_AP_MAX_STATIONS 4
#define AGX_MDNS_HOSTNAME "agrinex-soil"
#define AGX_MDNS_SERVICE "_agrinex-soil"
#define AGX_MDNS_PROTO "_tcp"

static const char *TAG = "agx_wifi";

static char s_ssid[33];
static bool s_started;

static void make_ssid(void)
{
    uint8_t mac[6] = {0};
    if (esp_read_mac(mac, ESP_MAC_WIFI_SOFTAP) != ESP_OK) {
        /* A stable fallback keeps discovery usable even if the MAC read
         * fails; the device id remains authoritative in /api/v1/device. */
        snprintf(s_ssid, sizeof(s_ssid), "AgriNex-Soil-000000");
        return;
    }
    snprintf(s_ssid, sizeof(s_ssid), "AgriNex-Soil-%02X%02X%02X",
             mac[3], mac[4], mac[5]);
}

static esp_err_t start_mdns(void)
{
    ESP_RETURN_ON_ERROR(mdns_init(), TAG, "mdns_init");
    ESP_RETURN_ON_ERROR(mdns_hostname_set(AGX_MDNS_HOSTNAME), TAG,
                        "mdns_hostname_set");
    ESP_RETURN_ON_ERROR(mdns_instance_name_set("AgriNex Soil Analyser"), TAG,
                        "mdns_instance_name_set");

    mdns_txt_item_t txt[] = {
        {"device_id", (char *)agx_device_id()},
        {"firmware", AGX_FIRMWARE_VERSION},
        {"proto", "agx1"},
    };
    return mdns_service_add(NULL, AGX_MDNS_SERVICE, AGX_MDNS_PROTO, 80, txt,
                            sizeof(txt) / sizeof(txt[0]));
}

esp_err_t agx_wifi_start(void)
{
    if (s_started) {
        return ESP_OK;
    }
    make_ssid();

    ESP_RETURN_ON_ERROR(esp_netif_init(), TAG, "esp_netif_init");
    esp_err_t err = esp_event_loop_create_default();
    if (err != ESP_OK && err != ESP_ERR_INVALID_STATE) {
        return err;
    }
    if (esp_netif_create_default_wifi_ap() == NULL) {
        return ESP_FAIL;
    }

    wifi_init_config_t init = WIFI_INIT_CONFIG_DEFAULT();
    ESP_RETURN_ON_ERROR(esp_wifi_init(&init), TAG, "esp_wifi_init");

    wifi_config_t config = {0};
    memcpy(config.ap.ssid, s_ssid, strlen(s_ssid));
    config.ap.ssid_len = (uint8_t)strlen(s_ssid);
    const char *password = CONFIG_AGX_AP_PASSWORD;
    if (strlen(password) < 8) {
        ESP_LOGW(TAG, "AP password shorter than 8 characters; using default");
        password = "agrinex-soil";
    }
    strncpy((char *)config.ap.password, password, sizeof(config.ap.password) - 1);
    config.ap.channel = CONFIG_AGX_AP_CHANNEL;
    config.ap.max_connection = AGX_AP_MAX_STATIONS;
    config.ap.authmode = WIFI_AUTH_WPA2_PSK;
    config.ap.pmf_cfg.required = false;

    ESP_RETURN_ON_ERROR(esp_wifi_set_mode(WIFI_MODE_AP), TAG, "set_mode");
    ESP_RETURN_ON_ERROR(esp_wifi_set_config(WIFI_IF_AP, &config), TAG,
                        "set_config");
    ESP_RETURN_ON_ERROR(esp_wifi_start(), TAG, "esp_wifi_start");

    err = start_mdns();
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "mDNS start failed: %s; IP access still works",
                 esp_err_to_name(err));
        esp_wifi_stop();
        return err;
    }

    s_started = true;
    ESP_LOGI(TAG, "SoftAP '%s' ready, host %s.local, service %s.%s",
             s_ssid, AGX_MDNS_HOSTNAME, AGX_MDNS_SERVICE, AGX_MDNS_PROTO);
    return ESP_OK;
}

void agx_wifi_stop(void)
{
    if (!s_started) {
        return;
    }
    mdns_service_remove_all();
    mdns_free();
    esp_wifi_stop();
    esp_wifi_deinit();
    s_started = false;
}

const char *agx_wifi_ssid(void)
{
    return s_ssid;
}

bool agx_wifi_ap_active(void)
{
    return s_started;
}
