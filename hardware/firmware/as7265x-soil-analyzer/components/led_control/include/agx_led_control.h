/* SPDX-License-Identifier: Apache-2.0 */
/*
 * Illumination control with a thermal guard. The on-board white/UV/IR LEDs are
 * driven by the AS7265x LED_CONFIG registers; this component owns the policy
 * (one bulb at a time, current limits, temperature cut-off) while the portable
 * driver owns the register writes.
 */
#ifndef AGX_LED_CONTROL_H
#define AGX_LED_CONTROL_H

#include "agx_core/agx_core.h"

#include "esp_err.h"

#include <stdbool.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define AGX_LED_WARN_C 50.0
#define AGX_LED_CUTOFF_C 60.0
#define AGX_LED_MIN_MA 12u
#define AGX_LED_MAX_MA 100u

esp_err_t agx_led_init(void);

/* Turns on exactly one illuminator. The driver rounds the requested current to
 * the nearest hardware step; the rounded value is what the scan records. */
esp_err_t agx_led_on(agx_illumination_t illumination, uint16_t current_ma);

/**
 * Enable an arbitrary combination of white, UV and IR bulbs.
 *
 * @param mask bit 0 = white, bit 1 = UV, bit 2 = IR; 0 turns every bulb off.
 * @param current_ma 12..100 mA, applied to every enabled bulb.
 */
esp_err_t agx_led_on_mask(uint8_t mask, uint16_t current_ma);
esp_err_t agx_led_off(void);

/* Returns ESP_ERR_INVALID_STATE and forces the LEDs off when any chip exceeds
 * the cut-off. Callers must treat that as a failed illumination stage. */
esp_err_t agx_led_thermal_check(void);

bool agx_led_is_on(void);
uint16_t agx_led_current_ma(void);

#ifdef __cplusplus
}
#endif

#endif /* AGX_LED_CONTROL_H */
