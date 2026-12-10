/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_led_control.h"

#include "agx_device.h"

#include "esp_log.h"

#include <math.h>

static const char *TAG = "agx_led";

static bool s_on;
static uint16_t s_current_ma;
static agx_illumination_t s_illumination;

esp_err_t agx_led_init(void)
{
    if (!agx_device_sensor_present()) {
        return ESP_ERR_NOT_FOUND;
    }
    s_on = false;
    s_current_ma = 0;
    s_illumination = AGX_ILLUM_WHITE;
    return agx_led_off();
}

esp_err_t agx_led_on(agx_illumination_t illumination, uint16_t current_ma)
{
    uint8_t device;

    if (!agx_device_sensor_present()) {
        return ESP_ERR_NOT_FOUND;
    }
    if (current_ma < AGX_LED_MIN_MA || current_ma > AGX_LED_MAX_MA) {
        return ESP_ERR_INVALID_ARG;
    }
    switch (illumination) {
    case AGX_ILLUM_WHITE:
        device = AS7265X_BULB_WHITE_DEVICE;
        break;
    case AGX_ILLUM_UV:
        device = AS7265X_BULB_UV_DEVICE;
        break;
    case AGX_ILLUM_IR:
        device = AS7265X_BULB_IR_DEVICE;
        break;
    default:
        return ESP_ERR_INVALID_ARG;
    }
    as7265x_t *sensor = agx_device_sensor();
    if (as7265x_set_bulb_current(sensor, current_ma) != AS7265X_OK ||
        as7265x_set_bulb(sensor, device, true) != AS7265X_OK) {
        (void)as7265x_set_bulb(sensor, device, false);
        return ESP_FAIL;
    }
    s_on = true;
    s_current_ma = current_ma;
    s_illumination = illumination;
    return ESP_OK;
}

esp_err_t agx_led_on_mask(uint8_t mask, uint16_t current_ma)
{
    mask &= (uint8_t)(AGX_ILLUM_MASK_WHITE | AGX_ILLUM_MASK_UV | AGX_ILLUM_MASK_IR);

    if (!agx_device_sensor_present()) {
        return ESP_ERR_NOT_FOUND;
    }
    if (mask == 0) {
        return agx_led_off();
    }
    if (current_ma < AGX_LED_MIN_MA || current_ma > AGX_LED_MAX_MA) {
        return ESP_ERR_INVALID_ARG;
    }
    as7265x_t *sensor = agx_device_sensor();
    if (as7265x_set_bulb_current(sensor, current_ma) != AS7265X_OK) {
        return ESP_FAIL;
    }
    if (as7265x_set_bulbs(sensor,
                          (mask & AGX_ILLUM_MASK_WHITE) != 0,
                          (mask & AGX_ILLUM_MASK_UV) != 0,
                          (mask & AGX_ILLUM_MASK_IR) != 0) != AS7265X_OK) {
        (void)as7265x_set_bulbs(sensor, false, false, false);
        return ESP_FAIL;
    }
    s_on = true;
    s_current_ma = current_ma;
    return ESP_OK;
}

esp_err_t agx_led_off(void)
{
    if (!agx_device_sensor_present()) {
        s_on = false;
        return ESP_OK;
    }
    if (as7265x_set_bulbs(agx_device_sensor(), false, false, false) != AS7265X_OK) {
        return ESP_FAIL;
    }
    s_on = false;
    return ESP_OK;
}

esp_err_t agx_led_thermal_check(void)
{
    double temperatures[AS7265X_DEVICES];
    double maximum = -INFINITY;

    if (agx_device_read_temperatures(temperatures) != ESP_OK) {
        if (s_on) {
            ESP_LOGE(TAG, "Temperature read failed while a bulb is on; forcing LEDs off");
            (void)agx_led_off();
            return ESP_ERR_INVALID_STATE;
        }
        return ESP_OK;
    }
    for (int i = 0; i < AS7265X_DEVICES; i++) {
        if (isfinite(temperatures[i]) && temperatures[i] > maximum) {
            maximum = temperatures[i];
        }
    }
    if (maximum >= AGX_LED_CUTOFF_C) {
        ESP_LOGE(TAG, "Sensor at %.1f C exceeds %.0f C; LEDs off", maximum, AGX_LED_CUTOFF_C);
        (void)agx_led_off();
        return ESP_ERR_INVALID_STATE;
    }
    if (maximum >= AGX_LED_WARN_C) {
        ESP_LOGW(TAG, "Sensor at %.1f C is close to the %.0f C cut-off", maximum,
                 AGX_LED_CUTOFF_C);
    }
    return ESP_OK;
}

bool agx_led_is_on(void)
{
    return s_on;
}

uint16_t agx_led_current_ma(void)
{
    return s_current_ma;
}
