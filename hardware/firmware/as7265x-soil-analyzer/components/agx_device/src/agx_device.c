/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_device.h"

#include "agx_core/agx_core.h"
#include "agx_core/agx_json.h"
#include "as7265x_regs.h"

#include "driver/i2c.h"
#include "esp_log.h"
#include "esp_mac.h"
#include "esp_system.h"
#include "esp_timer.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "nvs.h"
#include "nvs_flash.h"

#include <math.h>
#include <stdio.h>
#include <string.h>

#define AGX_HARDWARE_REVISION "AGX-SOIL-REV-A"
#define AGX_I2C_PORT I2C_NUM_0
#define AGX_I2C_TIMEOUT_TICKS pdMS_TO_TICKS(50)
#define AGX_NVS_NAMESPACE "agx"

static const char *TAG = "agx_device";

static as7265x_t s_sensor;
static bool s_sensor_present;
static char s_device_id[24] = "AGX-SOIL-000000";
static uint8_t s_hw_version[2];
static uint32_t s_calibration_revision = 1;
static uint32_t s_boot_count;
static double s_temperatures[AS7265X_DEVICES] = {NAN, NAN, NAN};
static nvs_handle_t s_nvs;

static portMUX_TYPE s_lock = portMUX_INITIALIZER_UNLOCKED;
static uint32_t s_http_requests;
static uint32_t s_ws_frames;
static uint32_t s_scans_started;
static uint32_t s_scans_completed;
static uint32_t s_scans_failed;
static uint32_t s_storage_writes;
static char s_last_scan_id[48];

static int esp_i2c_write(void *ctx, const uint8_t *data, size_t len)
{
    i2c_port_t port = (i2c_port_t)(intptr_t)ctx;
    esp_err_t err = i2c_master_write_to_device(port, AS7265X_ADDRESS_DEFAULT, data, len,
                                               AGX_I2C_TIMEOUT_TICKS);
    return err == ESP_OK ? 0 : -1;
}

static int esp_i2c_read(void *ctx, uint8_t reg, uint8_t *out, size_t len)
{
    i2c_port_t port = (i2c_port_t)(intptr_t)ctx;
    esp_err_t err = i2c_master_write_read_device(port, AS7265X_ADDRESS_DEFAULT, &reg, 1, out,
                                                 len, AGX_I2C_TIMEOUT_TICKS);
    return err == ESP_OK ? 0 : -1;
}

static void esp_delay(void *ctx, uint32_t ms)
{
    (void)ctx;
    vTaskDelay(pdMS_TO_TICKS(ms));
}

static void load_identity(void)
{
    uint8_t mac[6] = {0};
    esp_err_t err = esp_read_mac(mac, ESP_MAC_WIFI_SOFTAP);
    if (err != ESP_OK) {
        err = esp_read_mac(mac, ESP_MAC_WIFI_STA);
    }
    if (err == ESP_OK) {
        snprintf(s_device_id, sizeof(s_device_id), "AGX-SOIL-%02X%02X%02X", mac[3], mac[4],
                 mac[5]);
    }
}

static void load_nvs(void)
{
    esp_err_t err = nvs_flash_init();
    if (err == ESP_ERR_NVS_NO_FREE_PAGES || err == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        ESP_ERROR_CHECK(nvs_flash_erase());
        err = nvs_flash_init();
    }
    if (err != ESP_OK) {
        ESP_LOGW(TAG, "NVS unavailable (%s); calibration revision is not persisted",
                 esp_err_to_name(err));
        return;
    }
    if (nvs_open(AGX_NVS_NAMESPACE, NVS_READWRITE, &s_nvs) != ESP_OK) {
        s_nvs = 0;
        return;
    }
    uint32_t value = 1;
    if (nvs_get_u32(s_nvs, "cal_rev", &value) == ESP_OK && value > 0) {
        s_calibration_revision = value;
    }
    if (nvs_get_u32(s_nvs, "boot", &s_boot_count) == ESP_OK) {
        s_boot_count++;
    } else {
        s_boot_count = 1;
    }
    (void)nvs_set_u32(s_nvs, "boot", s_boot_count);
    (void)nvs_commit(s_nvs);
}

esp_err_t agx_device_init(void)
{
    load_identity();
    load_nvs();

    i2c_config_t config = {
        .mode = I2C_MODE_MASTER,
        .sda_io_num = CONFIG_AGX_I2C_SDA_GPIO,
        .scl_io_num = CONFIG_AGX_I2C_SCL_GPIO,
        .sda_pullup_en = GPIO_PULLUP_ENABLE,
        .scl_pullup_en = GPIO_PULLUP_ENABLE,
        .master.clk_speed = 100000,
    };
    esp_err_t err = i2c_param_config(AGX_I2C_PORT, &config);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "I2C parameter configuration failed: %s", esp_err_to_name(err));
        return err;
    }
    err = i2c_driver_install(AGX_I2C_PORT, I2C_MODE_MASTER, 0, 0, 0);
    if (err != ESP_OK && err != ESP_ERR_INVALID_STATE) {
        ESP_LOGE(TAG, "I2C driver install failed: %s", esp_err_to_name(err));
        return err;
    }

    as7265x_bus_t bus = {
        .write = esp_i2c_write,
        .read = esp_i2c_read,
        .delay_ms = esp_delay,
        .ctx = (void *)(intptr_t)AGX_I2C_PORT,
    };
    if (as7265x_init(&s_sensor, &bus) != AS7265X_OK) {
        ESP_LOGE(TAG, "AS7265x context initialisation failed");
        return ESP_ERR_INVALID_STATE;
    }

    /* The triad reloads its firmware from EEPROM at power-on; allow at least
     * one second before treating a NACK as a hard fault. */
    vTaskDelay(pdMS_TO_TICKS(1200));
    for (int attempt = 0; attempt < 5 && !s_sensor_present; attempt++) {
        bool present = false;
        if (as7265x_probe(&s_sensor, &s_hw_version[0], &s_hw_version[1], &present) ==
                AS7265X_OK &&
            present) {
            s_sensor_present = true;
            break;
        }
        vTaskDelay(pdMS_TO_TICKS(300));
    }
    if (!s_sensor_present) {
        ESP_LOGE(TAG, "AS7265x not detected or a satellite is missing; scans are disabled");
        return ESP_ERR_NOT_FOUND;
    }

    ESP_LOGI(TAG, "AS7265x %02X%02X detected", s_hw_version[0], s_hw_version[1]);
    if (as7265x_reset(&s_sensor) != AS7265X_OK ||
        as7265x_set_gain(&s_sensor, 16) != AS7265X_OK ||
        as7265x_set_integration_ms(&s_sensor, 140.0) != AS7265X_OK ||
        as7265x_set_bulb_current(&s_sensor, 50) != AS7265X_OK) {
        ESP_LOGW(TAG, "AS7265x configured with reduced confidence after a setup error");
    }
    return ESP_OK;
}

const char *agx_device_id(void)
{
    return s_device_id;
}

const char *agx_hardware_revision(void)
{
    return AGX_HARDWARE_REVISION;
}

bool agx_device_sensor_present(void)
{
    return s_sensor_present;
}

uint32_t agx_device_calibration_revision(void)
{
    return s_calibration_revision;
}

as7265x_t *agx_device_sensor(void)
{
    return &s_sensor;
}

esp_err_t agx_device_read_temperatures(double celsius[AS7265X_DEVICES])
{
    if (celsius == NULL) {
        return ESP_ERR_INVALID_ARG;
    }
    if (!s_sensor_present ||
        as7265x_read_temperature(&s_sensor, celsius) != AS7265X_OK) {
        for (int i = 0; i < AS7265X_DEVICES; i++) {
            celsius[i] = NAN;
        }
        return ESP_ERR_INVALID_STATE;
    }
    taskENTER_CRITICAL(&s_lock);
    memcpy(s_temperatures, celsius, sizeof(s_temperatures));
    taskEXIT_CRITICAL(&s_lock);
    return ESP_OK;
}

static void counter_inc_locked(uint32_t *counter)
{
    if (*counter != UINT32_MAX) {
        (*counter)++;
    }
}

void agx_device_counter_inc(uint32_t *counter)
{
    if (counter == NULL) {
        return;
    }
    taskENTER_CRITICAL(&s_lock);
    counter_inc_locked(counter);
    taskEXIT_CRITICAL(&s_lock);
}

void agx_device_note_http_request(void)
{
    agx_device_counter_inc(&s_http_requests);
}

void agx_device_note_ws_frame(void)
{
    agx_device_counter_inc(&s_ws_frames);
}

void agx_device_note_scan_started(void)
{
    agx_device_counter_inc(&s_scans_started);
}

void agx_device_note_scan_completed(void)
{
    agx_device_counter_inc(&s_scans_completed);
}

void agx_device_note_scan_failed(void)
{
    agx_device_counter_inc(&s_scans_failed);
}

void agx_device_note_storage_write(void)
{
    agx_device_counter_inc(&s_storage_writes);
}

void agx_device_set_last_scan(const char *scan_id)
{
    if (scan_id == NULL) {
        return;
    }
    taskENTER_CRITICAL(&s_lock);
    snprintf(s_last_scan_id, sizeof(s_last_scan_id), "%s", scan_id);
    taskEXIT_CRITICAL(&s_lock);
}

esp_err_t agx_device_info_json(char *buf, size_t cap, size_t *out_len)
{
    if (buf == NULL || out_len == NULL) {
        return ESP_ERR_INVALID_ARG;
    }
    agx_jsonw_t writer;
    agx_jsonw_init(&writer, buf, cap);
    agx_jsonw_char(&writer, '{');
    agx_jsonw_key(&writer, "device_id");
    agx_jsonw_string(&writer, s_device_id);
    agx_jsonw_raw(&writer, ",\"hardware_revision\":");
    agx_jsonw_string(&writer, AGX_HARDWARE_REVISION);
    agx_jsonw_raw(&writer, ",\"firmware_version\":");
    agx_jsonw_string(&writer, AGX_FIRMWARE_VERSION);
    agx_jsonw_raw(&writer, ",\"sensor\":{\"model\":\"AS7265x\",\"channels\":18,"
                           "\"wavelengths_nm\":[");
    for (size_t i = 0; i < AGX_CHANNEL_COUNT; i++) {
        if (i != 0u) {
            agx_jsonw_char(&writer, ',');
        }
        agx_jsonw_uint(&writer, agx_wavelengths_nm[i]);
    }
    agx_jsonw_raw(&writer, "]},\"capabilities\":{\"illumination\":[\"white\",\"uv\",\"ir\",\"ambient\",\"uv_white\",\"uv_ir\",\"white_ir\",\"all\"],"
                           "\"softap\":true,\"mdns\":\"agrinex-soil.local\","
                           "\"max_replicates\":5},\"calibration_revision\":");
    agx_jsonw_uint(&writer, s_calibration_revision);
    agx_jsonw_raw(&writer, ",\"uptime_ms\":");
    agx_jsonw_uint(&writer, (uint64_t)(esp_timer_get_time() / 1000));
    agx_jsonw_char(&writer, '}');
    if (!agx_jsonw_finish(&writer)) {
        return ESP_ERR_INVALID_SIZE;
    }
    *out_len = writer.len;
    return ESP_OK;
}

esp_err_t agx_device_status_json(char *buf, size_t cap, size_t *out_len)
{
    if (buf == NULL || out_len == NULL) {
        return ESP_ERR_INVALID_ARG;
    }
    double temperatures[AS7265X_DEVICES];
    (void)agx_device_read_temperatures(temperatures);

    agx_jsonw_t writer;
    agx_jsonw_init(&writer, buf, cap);
    agx_jsonw_char(&writer, '{');
    agx_jsonw_key(&writer, "device_id");
    agx_jsonw_string(&writer, s_device_id);
    agx_jsonw_raw(&writer, ",\"sensor_present\":");
    agx_jsonw_bool(&writer, s_sensor_present);
    agx_jsonw_raw(&writer, ",\"sensor_hw_version\":");
    if (s_sensor_present) {
        char version[8];
        snprintf(version, sizeof(version), "%02X%02X", s_hw_version[0], s_hw_version[1]);
        agx_jsonw_string(&writer, version);
    } else {
        agx_jsonw_null(&writer);
    }
    agx_jsonw_raw(&writer, ",\"temperatures_c\":[");
    for (int i = 0; i < AS7265X_DEVICES; i++) {
        if (i != 0) {
            agx_jsonw_char(&writer, ',');
        }
        agx_jsonw_double(&writer, temperatures[i], 1u);
    }
    agx_jsonw_raw(&writer, "],\"uptime_ms\":");
    agx_jsonw_uint(&writer, (uint64_t)(esp_timer_get_time() / 1000));
    agx_jsonw_raw(&writer, ",\"free_heap_bytes\":");
    agx_jsonw_uint(&writer, esp_get_free_heap_size());
    agx_jsonw_char(&writer, '}');
    if (!agx_jsonw_finish(&writer)) {
        return ESP_ERR_INVALID_SIZE;
    }
    *out_len = writer.len;
    return ESP_OK;
}

esp_err_t agx_device_calibration_json(char *buf, size_t cap, size_t *out_len)
{
    if (buf == NULL || out_len == NULL) {
        return ESP_ERR_INVALID_ARG;
    }
    agx_jsonw_t writer;
    agx_jsonw_init(&writer, buf, cap);
    agx_jsonw_char(&writer, '{');
    agx_jsonw_key(&writer, "calibration_revision");
    agx_jsonw_uint(&writer, s_calibration_revision);
    agx_jsonw_raw(&writer, ",\"reflectance_model\":\"R=(S-D)/(W-D) per scan\","
                           "\"photometric_reference\":\"per-scan dark and white captures\","
                           "\"factory_calibrated_counts_used\":false,"
                           "\"note\":\"Factory calibrated counts are read but not yet used for "
                           "reflectance; raw counts are always stored.\"}");
    if (!agx_jsonw_finish(&writer)) {
        return ESP_ERR_INVALID_SIZE;
    }
    *out_len = writer.len;
    return ESP_OK;
}

static const char *reset_reason_str(esp_reset_reason_t reason)
{
    switch (reason) {
    case ESP_RST_POWERON:
        return "power_on";
    case ESP_RST_EXT:
        return "external";
    case ESP_RST_SW:
        return "software";
    case ESP_RST_PANIC:
        return "panic";
    case ESP_RST_INT_WDT:
        return "interrupt_watchdog";
    case ESP_RST_TASK_WDT:
        return "task_watchdog";
    case ESP_RST_WDT:
        return "watchdog";
    case ESP_RST_DEEPSLEEP:
        return "deep_sleep";
    case ESP_RST_BROWNOUT:
        return "brownout";
    case ESP_RST_SDIO:
        return "sdio";
    default:
        return "unknown";
    }
}

esp_err_t agx_device_diagnostics_json(char *buf, size_t cap, size_t *out_len)
{
    if (buf == NULL || out_len == NULL) {
        return ESP_ERR_INVALID_ARG;
    }
    uint32_t http_requests;
    uint32_t ws_frames;
    uint32_t scans_started;
    uint32_t scans_completed;
    uint32_t scans_failed;
    uint32_t storage_writes;
    char last_scan_id[sizeof(s_last_scan_id)];

    taskENTER_CRITICAL(&s_lock);
    http_requests = s_http_requests;
    ws_frames = s_ws_frames;
    scans_started = s_scans_started;
    scans_completed = s_scans_completed;
    scans_failed = s_scans_failed;
    storage_writes = s_storage_writes;
    snprintf(last_scan_id, sizeof(last_scan_id), "%s", s_last_scan_id);
    taskEXIT_CRITICAL(&s_lock);

    agx_jsonw_t writer;
    agx_jsonw_init(&writer, buf, cap);
    agx_jsonw_char(&writer, '{');
    agx_jsonw_key(&writer, "reset_reason");
    agx_jsonw_string(&writer, reset_reason_str(esp_reset_reason()));
    agx_jsonw_raw(&writer, ",\"boot_count\":");
    agx_jsonw_uint(&writer, s_boot_count);
    agx_jsonw_raw(&writer, ",\"http_requests\":");
    agx_jsonw_uint(&writer, http_requests);
    agx_jsonw_raw(&writer, ",\"ws_frames\":");
    agx_jsonw_uint(&writer, ws_frames);
    agx_jsonw_raw(&writer, ",\"scans_started\":");
    agx_jsonw_uint(&writer, scans_started);
    agx_jsonw_raw(&writer, ",\"scans_completed\":");
    agx_jsonw_uint(&writer, scans_completed);
    agx_jsonw_raw(&writer, ",\"scans_failed\":");
    agx_jsonw_uint(&writer, scans_failed);
    agx_jsonw_raw(&writer, ",\"storage_writes\":");
    agx_jsonw_uint(&writer, storage_writes);
    agx_jsonw_raw(&writer, ",\"last_scan_id\":");
    if (last_scan_id[0] != '\0') {
        agx_jsonw_string(&writer, last_scan_id);
    } else {
        agx_jsonw_null(&writer);
    }
    agx_jsonw_raw(&writer, ",\"free_heap_bytes\":");
    agx_jsonw_uint(&writer, esp_get_free_heap_size());
    agx_jsonw_raw(&writer, ",\"station_connected\":false}");
    if (!agx_jsonw_finish(&writer)) {
        return ESP_ERR_INVALID_SIZE;
    }
    *out_len = writer.len;
    return ESP_OK;
}
