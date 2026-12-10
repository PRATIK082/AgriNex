/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_core/agx_core.h"

const uint16_t agx_wavelengths_nm[AGX_CHANNEL_COUNT] = {
    410, 435, 460, 485, 510, 535, 560, 585,
    610, 645, 680, 705, 730, 760, 810, 860, 900, 940,
};

const char *agx_status_str(agx_status_t status)
{
    switch (status) {
    case AGX_OK: return "OK";
    case AGX_ERR_INVALID_ARG: return "INVALID_ARG";
    case AGX_ERR_BUFFER_TOO_SMALL: return "BUFFER_TOO_SMALL";
    case AGX_ERR_OVERFLOW: return "OVERFLOW";
    case AGX_ERR_NOT_FOUND: return "NOT_FOUND";
    case AGX_ERR_CRC: return "CRC";
    case AGX_ERR_STATE: return "STATE";
    case AGX_ERR_BUSY: return "BUSY";
    case AGX_ERR_NOT_READY: return "NOT_READY";
    case AGX_ERR_NOT_FITTED: return "NOT_FITTED";
    case AGX_ERR_IO: return "IO";
    case AGX_ERR_TIMEOUT: return "TIMEOUT";
    case AGX_ERR_UNSUPPORTED: return "UNSUPPORTED";
    default: return "UNKNOWN";
    }
}

const char *agx_validity_str(agx_validity_t validity)
{
    switch (validity) {
    case AGX_VALIDITY_VALID: return "valid";
    case AGX_VALIDITY_INVALID: return "invalid";
    case AGX_VALIDITY_SATURATED: return "saturated";
    case AGX_VALIDITY_LOW_SIGNAL: return "low_signal";
    case AGX_VALIDITY_OUT_OF_RANGE: return "out_of_range";
    case AGX_VALIDITY_REFERENCE_INVALID: return "reference_invalid";
    default: return "invalid";
    }
}

const char *agx_mode_str(agx_scan_mode_t mode)
{
    switch (mode) {
    case AGX_MODE_DARK: return "dark";
    case AGX_MODE_WHITE: return "white";
    case AGX_MODE_SAMPLE: return "sample";
    default: return "sample";
    }
}

const char *agx_state_str(agx_scan_state_t state)
{
    switch (state) {
    case AGX_STATE_IDLE: return "idle";
    case AGX_STATE_WARMUP: return "warmup";
    case AGX_STATE_DARK: return "dark";
    case AGX_STATE_WHITE: return "white";
    case AGX_STATE_SAMPLE: return "sample";
    case AGX_STATE_QC: return "qc";
    case AGX_STATE_COMPLETE: return "complete";
    case AGX_STATE_ABORTED: return "aborted";
    case AGX_STATE_ERROR: return "error";
    default: return "error";
    }
}

const char *agx_state_str_json(agx_scan_state_t state)
{
    if (state == AGX_STATE_WARMUP) {
        return "idle";
    }
    return agx_state_str(state);
}

const char *agx_illumination_str(agx_illumination_t illumination)
{
    switch (illumination) {
    case AGX_ILLUM_WHITE: return "white";
    case AGX_ILLUM_UV: return "uv";
    case AGX_ILLUM_IR: return "ir";
    case AGX_ILLUM_AMBIENT: return "ambient";
    case AGX_ILLUM_UV_WHITE: return "uv_white";
    case AGX_ILLUM_UV_IR: return "uv_ir";
    case AGX_ILLUM_WHITE_IR: return "white_ir";
    case AGX_ILLUM_ALL: return "all";
    default: return "white";
    }
}

uint8_t agx_illumination_mask(agx_illumination_t illumination)
{
    switch (illumination) {
    case AGX_ILLUM_WHITE: return AGX_ILLUM_MASK_WHITE;
    case AGX_ILLUM_UV: return AGX_ILLUM_MASK_UV;
    case AGX_ILLUM_IR: return AGX_ILLUM_MASK_IR;
    case AGX_ILLUM_AMBIENT: return 0;
    case AGX_ILLUM_UV_WHITE: return AGX_ILLUM_MASK_UV | AGX_ILLUM_MASK_WHITE;
    case AGX_ILLUM_UV_IR: return AGX_ILLUM_MASK_UV | AGX_ILLUM_MASK_IR;
    case AGX_ILLUM_WHITE_IR: return AGX_ILLUM_MASK_WHITE | AGX_ILLUM_MASK_IR;
    case AGX_ILLUM_ALL:
        return AGX_ILLUM_MASK_WHITE | AGX_ILLUM_MASK_UV | AGX_ILLUM_MASK_IR;
    default:
        return AGX_ILLUM_MASK_WHITE;
    }
}

const char *agx_fault_str(agx_fault_t fault)
{
    switch (fault) {
    case AGX_FAULT_NONE: return "NONE";
    case AGX_FAULT_NOT_FITTED: return "NOT_FITTED";
    case AGX_FAULT_NOT_READY: return "NOT_READY";
    case AGX_FAULT_WARMUP_REQUIRED: return "WARMUP_REQUIRED";
    case AGX_FAULT_CALIBRATION_MISSING: return "CALIBRATION_MISSING";
    case AGX_FAULT_CALIBRATION_EXPIRED: return "CALIBRATION_EXPIRED";
    case AGX_FAULT_SENSOR_OPEN: return "SENSOR_OPEN";
    case AGX_FAULT_SENSOR_SHORT: return "SENSOR_SHORT";
    case AGX_FAULT_OUT_OF_RANGE: return "OUT_OF_RANGE";
    case AGX_FAULT_SATURATED: return "SATURATED";
    case AGX_FAULT_STALE: return "STALE";
    case AGX_FAULT_LOW_SIGNAL: return "LOW_SIGNAL";
    case AGX_FAULT_REFERENCE_INVALID: return "REFERENCE_INVALID";
    case AGX_FAULT_COMMUNICATION_TIMEOUT: return "COMMUNICATION_TIMEOUT";
    case AGX_FAULT_BUFFER_OVERFLOW: return "BUFFER_OVERFLOW";
    case AGX_FAULT_POWER_LOW: return "POWER_LOW";
    case AGX_FAULT_OVER_TEMPERATURE: return "OVER_TEMPERATURE";
    case AGX_FAULT_INTERNAL_FAULT: return "INTERNAL_FAULT";
    case AGX_FAULT_BUSY: return "BUSY";
    case AGX_FAULT_NOT_FOUND: return "NOT_FOUND";
    case AGX_FAULT_BAD_REQUEST: return "BAD_REQUEST";
    default: return "INTERNAL_FAULT";
    }
}
