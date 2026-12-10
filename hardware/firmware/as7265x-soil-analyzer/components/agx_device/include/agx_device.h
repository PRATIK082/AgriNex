/* SPDX-License-Identifier: Apache-2.0 */
/*
 * Device identity, AS7265x bring-up on the ESP32 I2C bus, and bounded
 * diagnostics. Everything here is ESP-IDF specific; the driver itself stays
 * portable in components/as7265x.
 */
#ifndef AGX_DEVICE_H
#define AGX_DEVICE_H

#include "as7265x.h"

#include "esp_err.h"

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#ifndef CONFIG_AGX_I2C_SDA_GPIO
#define CONFIG_AGX_I2C_SDA_GPIO 8
#endif
#ifndef CONFIG_AGX_I2C_SCL_GPIO
#define CONFIG_AGX_I2C_SCL_GPIO 9
#endif

esp_err_t agx_device_init(void);

const char *agx_device_id(void);
const char *agx_hardware_revision(void);
bool agx_device_sensor_present(void);
uint32_t agx_device_calibration_revision(void);
as7265x_t *agx_device_sensor(void);

esp_err_t agx_device_read_temperatures(double celsius[AS7265X_DEVICES]);

/* Canonical JSON documents served by the REST API. */
esp_err_t agx_device_info_json(char *buf, size_t cap, size_t *out_len);
esp_err_t agx_device_status_json(char *buf, size_t cap, size_t *out_len);
esp_err_t agx_device_calibration_json(char *buf, size_t cap, size_t *out_len);
esp_err_t agx_device_diagnostics_json(char *buf, size_t cap, size_t *out_len);

/* Counters are saturating 32-bit values; they are diagnostics, not billing. */
void agx_device_counter_inc(uint32_t *counter);
void agx_device_note_http_request(void);
void agx_device_note_ws_frame(void);
void agx_device_note_scan_started(void);
void agx_device_note_scan_completed(void);
void agx_device_note_scan_failed(void);
void agx_device_note_storage_write(void);
void agx_device_set_last_scan(const char *scan_id);

#ifdef __cplusplus
}
#endif

#endif /* AGX_DEVICE_H */
