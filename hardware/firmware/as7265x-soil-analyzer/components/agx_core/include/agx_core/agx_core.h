/* SPDX-License-Identifier: Apache-2.0 */
/*
 * Portable AgriNex firmware core.
 *
 * This header and everything under agx_core/ is plain C17. It must not
 * include ESP-IDF headers so that the code can be built and unit-tested on a
 * development host. See ../../README.md for the host test commands.
 */
#ifndef AGX_CORE_H
#define AGX_CORE_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define AGX_FIRMWARE_VERSION "0.1.0"
#define AGX_CHANNEL_COUNT 18
#define AGX_MAX_REPLICATES 5
#define AGX_DEVICE_COUNT 3

/* AS7265x channel wavelengths in ascending order. The physical allocation is
 * interleaved: AS72653 A..F = 410..535, AS72652 G..L = 560,585,645,705,900,940
 * and AS72651 R..W = 610,680,730,760,810,860. The driver maps device slots
 * into this ascending array. */
extern const uint16_t agx_wavelengths_nm[AGX_CHANNEL_COUNT];

typedef enum {
    AGX_OK = 0,
    AGX_ERR_INVALID_ARG,
    AGX_ERR_BUFFER_TOO_SMALL,
    AGX_ERR_OVERFLOW,
    AGX_ERR_NOT_FOUND,
    AGX_ERR_CRC,
    AGX_ERR_STATE,
    AGX_ERR_BUSY,
    AGX_ERR_NOT_READY,
    AGX_ERR_NOT_FITTED,
    AGX_ERR_IO,
    AGX_ERR_TIMEOUT,
    AGX_ERR_UNSUPPORTED
} agx_status_t;

const char *agx_status_str(agx_status_t status);

typedef enum {
    AGX_VALIDITY_VALID = 0,
    AGX_VALIDITY_INVALID,
    AGX_VALIDITY_SATURATED,
    AGX_VALIDITY_LOW_SIGNAL,
    AGX_VALIDITY_OUT_OF_RANGE,
    AGX_VALIDITY_REFERENCE_INVALID
} agx_validity_t;

const char *agx_validity_str(agx_validity_t validity);

typedef enum {
    AGX_MODE_DARK = 0,
    AGX_MODE_WHITE,
    AGX_MODE_SAMPLE
} agx_scan_mode_t;

const char *agx_mode_str(agx_scan_mode_t mode);

typedef enum {
    AGX_STATE_IDLE = 0,
    AGX_STATE_WARMUP,
    AGX_STATE_DARK,
    AGX_STATE_WHITE,
    AGX_STATE_SAMPLE,
    AGX_STATE_QC,
    AGX_STATE_COMPLETE,
    AGX_STATE_ABORTED,
    AGX_STATE_ERROR
} agx_scan_state_t;

const char *agx_state_str(agx_scan_state_t state);
/* JSON scan documents may only carry the protocol enum. WARMUP is a
 * device-level state and is reported as "idle" until the scan actually
 * starts; agx_state_str_json() performs that mapping. */
const char *agx_state_str_json(agx_scan_state_t state);

typedef enum {
    AGX_ILLUM_WHITE = 0,
    AGX_ILLUM_UV,
    AGX_ILLUM_IR,
    AGX_ILLUM_AMBIENT,
    AGX_ILLUM_UV_WHITE,
    AGX_ILLUM_UV_IR,
    AGX_ILLUM_WHITE_IR,
    AGX_ILLUM_ALL
} agx_illumination_t;

/* LED mask bits used by the driver and the scan engine. */
#define AGX_ILLUM_MASK_WHITE 0x01u
#define AGX_ILLUM_MASK_UV    0x02u
#define AGX_ILLUM_MASK_IR    0x04u

const char *agx_illumination_str(agx_illumination_t illumination);
/* bit0 white, bit1 UV, bit2 IR; ambient is 0. */
uint8_t agx_illumination_mask(agx_illumination_t illumination);

/* Fault names are the exact strings from protocol/schemas/error.json. */
typedef enum {
    AGX_FAULT_NONE = 0,
    AGX_FAULT_NOT_FITTED,
    AGX_FAULT_NOT_READY,
    AGX_FAULT_WARMUP_REQUIRED,
    AGX_FAULT_CALIBRATION_MISSING,
    AGX_FAULT_CALIBRATION_EXPIRED,
    AGX_FAULT_SENSOR_OPEN,
    AGX_FAULT_SENSOR_SHORT,
    AGX_FAULT_OUT_OF_RANGE,
    AGX_FAULT_SATURATED,
    AGX_FAULT_STALE,
    AGX_FAULT_LOW_SIGNAL,
    AGX_FAULT_REFERENCE_INVALID,
    AGX_FAULT_COMMUNICATION_TIMEOUT,
    AGX_FAULT_BUFFER_OVERFLOW,
    AGX_FAULT_POWER_LOW,
    AGX_FAULT_OVER_TEMPERATURE,
    AGX_FAULT_INTERNAL_FAULT,
    AGX_FAULT_BUSY,
    AGX_FAULT_NOT_FOUND,
    AGX_FAULT_BAD_REQUEST,
    AGX_FAULT_COUNT
} agx_fault_t;

const char *agx_fault_str(agx_fault_t fault);

typedef struct {
    uint16_t white;
    uint16_t uv;
    uint16_t ir;
} agx_led_currents_t;

typedef struct {
    bool valid[AGX_DEVICE_COUNT];
    double celsius[AGX_DEVICE_COUNT]; /* AS72651, AS72652, AS72653 */
} agx_temperatures_t;

#ifdef __cplusplus
}
#endif

#endif /* AGX_CORE_H */
