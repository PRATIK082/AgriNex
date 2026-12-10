/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_core/agx_scan.h"

#include "agx_core/agx_json.h"
#include "agx_core/agx_sha256.h"

#include <math.h>
#include <stdio.h>
#include <string.h>

void agx_reference_init(agx_reference_t *reference, const char *reference_id,
                        agx_scan_mode_t kind)
{
    if (reference == NULL) {
        return;
    }
    memset(reference, 0, sizeof(*reference));
    if (reference_id != NULL) {
        strncpy(reference->reference_id, reference_id, sizeof(reference->reference_id) - 1u);
    }
    reference->kind = kind;
    reference->gain = 16;
    reference->validity = AGX_VALIDITY_INVALID;
}

void agx_scan_init(agx_scan_record_t *scan)
{
    if (scan == NULL) {
        return;
    }
    memset(scan, 0, sizeof(*scan));
    strncpy(scan->firmware_version, AGX_FIRMWARE_VERSION,
            sizeof(scan->firmware_version) - 1u);
    scan->mode = AGX_MODE_SAMPLE;
    scan->state = AGX_STATE_IDLE;
    scan->illumination = AGX_ILLUM_WHITE;
    for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
        scan->channels[i].wavelength_nm = agx_wavelengths_nm[i];
        scan->channels[i].validity = AGX_VALIDITY_INVALID;
    }
}

static void write_led_currents(agx_jsonw_t *w, const agx_led_currents_t *currents)
{
    agx_jsonw_char(w, '{');
    agx_jsonw_key(w, "white");
    agx_jsonw_uint(w, currents->white);
    agx_jsonw_raw(w, ",\"uv\":");
    agx_jsonw_uint(w, currents->uv);
    agx_jsonw_raw(w, ",\"ir\":");
    agx_jsonw_uint(w, currents->ir);
    agx_jsonw_char(w, '}');
}

static void write_temperatures(agx_jsonw_t *w, const agx_temperatures_t *temperatures)
{
    bool first = true;

    agx_jsonw_char(w, '[');
    for (size_t i = 0; i < AGX_DEVICE_COUNT; ++i) {
        if (!temperatures->valid[i] || !isfinite(temperatures->celsius[i])) {
            continue;
        }
        if (!first) {
            agx_jsonw_char(w, ',');
        }
        agx_jsonw_double(w, temperatures->celsius[i], 2u);
        first = false;
    }
    agx_jsonw_char(w, ']');
}

static void write_reference_object(agx_jsonw_t *w, const agx_reference_t *reference,
                                   bool include_checksum)
{
    agx_jsonw_char(w, '{');
    agx_jsonw_key(w, "reference_id");
    agx_jsonw_string(w, reference->reference_id);
    agx_jsonw_raw(w, ",\"kind\":");
    agx_jsonw_string(w, agx_mode_str(reference->kind));
    agx_jsonw_raw(w, ",\"captured_at_monotonic_ms\":");
    agx_jsonw_uint(w, reference->captured_at_monotonic_ms);
    agx_jsonw_raw(w, ",\"integration_ms\":");
    agx_jsonw_double(w, reference->integration_ms, 3u);
    agx_jsonw_raw(w, ",\"gain\":");
    agx_jsonw_uint(w, reference->gain);
    agx_jsonw_raw(w, ",\"led_currents_ma\":");
    write_led_currents(w, &reference->led_currents_ma);
    agx_jsonw_raw(w, ",\"temperatures_c\":");
    write_temperatures(w, &reference->temperatures);
    agx_jsonw_raw(w, ",\"raw_counts\":[");
    for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
        if (i != 0u) {
            agx_jsonw_char(w, ',');
        }
        agx_jsonw_uint(w, reference->raw_counts[i]);
    }
    agx_jsonw_raw(w, "],\"validity\":");
    agx_jsonw_string(w, agx_validity_str(reference->validity));
    if (include_checksum && reference->checksum_present) {
        agx_jsonw_raw(w, ",\"checksum\":");
        agx_jsonw_string(w, reference->checksum);
    }
    agx_jsonw_char(w, '}');
}

static agx_status_t reference_to_json_impl(const agx_reference_t *reference,
                                           bool include_checksum, char *buf,
                                           size_t cap, size_t *out_len)
{
    agx_jsonw_t w;

    if (out_len != NULL) {
        *out_len = 0;
    }
    if (reference == NULL || buf == NULL || cap == 0u) {
        return AGX_ERR_INVALID_ARG;
    }
    if (reference->kind != AGX_MODE_DARK && reference->kind != AGX_MODE_WHITE) {
        return AGX_ERR_INVALID_ARG;
    }

    agx_jsonw_init(&w, buf, cap);
    write_reference_object(&w, reference, include_checksum);

    if (!agx_jsonw_finish(&w)) {
        return AGX_ERR_BUFFER_TOO_SMALL;
    }
    if (out_len != NULL) {
        *out_len = w.len;
    }
    return AGX_OK;
}

static void write_reflectance(agx_jsonw_t *w, const agx_channel_record_t *channel,
                              uint8_t replicates)
{
    if (channel->validity != AGX_VALIDITY_VALID) {
        agx_jsonw_null(w);
        return;
    }
    for (uint8_t i = 0; i < replicates; ++i) {
        if (!channel->reflectance_present[i]) {
            agx_jsonw_null(w);
            return;
        }
    }
    agx_jsonw_char(w, '[');
    for (uint8_t i = 0; i < replicates; ++i) {
        if (i != 0u) {
            agx_jsonw_char(w, ',');
        }
        agx_jsonw_double(w, channel->reflectance[i], 6u);
    }
    agx_jsonw_char(w, ']');
}

static agx_status_t scan_to_json_impl(const agx_scan_record_t *scan,
                                      bool include_checksum, char *buf,
                                      size_t cap, size_t *out_len)
{
    agx_jsonw_t w;

    if (out_len != NULL) {
        *out_len = 0;
    }
    if (scan == NULL || buf == NULL || cap == 0u) {
        return AGX_ERR_INVALID_ARG;
    }
    if (scan->replicates < 1u || scan->replicates > AGX_MAX_REPLICATES) {
        return AGX_ERR_INVALID_ARG;
    }
    for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
        if (scan->channels[i].wavelength_nm != agx_wavelengths_nm[i] ||
            scan->channels[i].replicate_count != scan->replicates) {
            return AGX_ERR_INVALID_ARG;
        }
    }

    agx_jsonw_init(&w, buf, cap);
    agx_jsonw_char(&w, '{');
    agx_jsonw_key(&w, "scan_id");
    agx_jsonw_string(&w, scan->scan_id);
    agx_jsonw_raw(&w, ",\"device_id\":");
    agx_jsonw_string(&w, scan->device_id);
    agx_jsonw_raw(&w, ",\"sequence\":");
    agx_jsonw_uint(&w, scan->sequence);
    agx_jsonw_raw(&w, ",\"mode\":");
    agx_jsonw_string(&w, agx_mode_str(scan->mode));
    agx_jsonw_raw(&w, ",\"state\":");
    agx_jsonw_string(&w, agx_state_str_json(scan->state));
    agx_jsonw_raw(&w, ",\"created_at_monotonic_ms\":");
    agx_jsonw_uint(&w, scan->created_at_monotonic_ms);
    agx_jsonw_raw(&w, ",\"received_at_utc\":");
    if (scan->received_at_utc_present) {
        agx_jsonw_string(&w, scan->received_at_utc);
    } else {
        agx_jsonw_null(&w);
    }
    agx_jsonw_raw(&w, ",\"integration_ms\":");
    agx_jsonw_double(&w, scan->integration_ms, 3u);
    agx_jsonw_raw(&w, ",\"gain\":");
    agx_jsonw_uint(&w, scan->gain);
    agx_jsonw_raw(&w, ",\"illumination\":");
    agx_jsonw_string(&w, agx_illumination_str(scan->illumination));
    agx_jsonw_raw(&w, ",\"led_currents_ma\":");
    write_led_currents(&w, &scan->led_currents_ma);
    agx_jsonw_raw(&w, ",\"temperatures_c\":");
    write_temperatures(&w, &scan->temperatures);
    agx_jsonw_raw(&w, ",\"replicates\":");
    agx_jsonw_uint(&w, scan->replicates);

    agx_jsonw_raw(&w, ",\"references\":{");
    bool first_ref = true;
    if (scan->has_dark) {
        agx_jsonw_key(&w, "dark");
        write_reference_object(&w, &scan->dark, true);
        first_ref = false;
    }
    if (scan->has_white) {
        if (!first_ref) {
            agx_jsonw_char(&w, ',');
        }
        agx_jsonw_key(&w, "white");
        write_reference_object(&w, &scan->white, true);
    }
    agx_jsonw_char(&w, '}');

    agx_jsonw_raw(&w, ",\"channels\":[");
    for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
        const agx_channel_record_t *channel = &scan->channels[i];
        if (i != 0u) {
            agx_jsonw_char(&w, ',');
        }
        agx_jsonw_char(&w, '{');
        agx_jsonw_key(&w, "wavelength_nm");
        agx_jsonw_uint(&w, channel->wavelength_nm);
        agx_jsonw_raw(&w, ",\"raw_counts\":[");
        for (uint8_t r = 0; r < scan->replicates; ++r) {
            if (r != 0u) {
                agx_jsonw_char(&w, ',');
            }
            agx_jsonw_uint(&w, channel->raw_counts[r]);
        }
        agx_jsonw_raw(&w, "],\"calibrated\":");
        if (channel->calibrated_valid) {
            agx_jsonw_char(&w, '[');
            for (uint8_t r = 0; r < scan->replicates; ++r) {
                if (r != 0u) {
                    agx_jsonw_char(&w, ',');
                }
                agx_jsonw_double(&w, channel->calibrated[r], 6u);
            }
            agx_jsonw_char(&w, ']');
        } else {
            agx_jsonw_null(&w);
        }
        agx_jsonw_raw(&w, ",\"reflectance\":");
        write_reflectance(&w, channel, scan->replicates);
        agx_jsonw_raw(&w, ",\"validity\":");
        agx_jsonw_string(&w, agx_validity_str(channel->validity));
        agx_jsonw_raw(&w, ",\"snr\":");
        if (channel->snr_valid && isfinite(channel->snr)) {
            agx_jsonw_double(&w, channel->snr, 2u);
        } else {
            agx_jsonw_null(&w);
        }
        agx_jsonw_char(&w, '}');
    }
    agx_jsonw_raw(&w, "],\"qc\":{");
    agx_jsonw_key(&w, "valid_channels");
    agx_jsonw_uint(&w, scan->qc.valid_channels);
    agx_jsonw_raw(&w, ",\"saturated_channels\":[");
    for (uint8_t i = 0; i < scan->qc.saturated_count && i < AGX_CHANNEL_COUNT; ++i) {
        if (i != 0u) {
            agx_jsonw_char(&w, ',');
        }
        agx_jsonw_uint(&w, scan->qc.saturated_channels[i]);
    }
    agx_jsonw_raw(&w, "],\"low_signal_channels\":[");
    for (uint8_t i = 0; i < scan->qc.low_signal_count && i < AGX_CHANNEL_COUNT; ++i) {
        if (i != 0u) {
            agx_jsonw_char(&w, ',');
        }
        agx_jsonw_uint(&w, scan->qc.low_signal_channels[i]);
    }
    agx_jsonw_raw(&w, "],\"mean_snr\":");
    if (scan->qc.mean_snr_valid && isfinite(scan->qc.mean_snr)) {
        agx_jsonw_double(&w, scan->qc.mean_snr, 2u);
    } else {
        agx_jsonw_null(&w);
    }
    agx_jsonw_raw(&w, ",\"white_delta_min\":");
    if (scan->qc.white_delta_min_valid && isfinite(scan->qc.white_delta_min)) {
        agx_jsonw_double(&w, scan->qc.white_delta_min, 2u);
    } else {
        agx_jsonw_null(&w);
    }
    agx_jsonw_raw(&w, ",\"passed\":");
    agx_jsonw_bool(&w, scan->qc.passed);
    agx_jsonw_char(&w, '}');

    agx_jsonw_raw(&w, ",\"firmware_version\":");
    agx_jsonw_string(&w, scan->firmware_version);
    agx_jsonw_raw(&w, ",\"calibration_revision\":");
    agx_jsonw_uint(&w, scan->calibration_revision);
    agx_jsonw_raw(&w, ",\"raw_checksum\":");
    if (include_checksum && scan->raw_checksum_present) {
        agx_jsonw_string(&w, scan->raw_checksum);
    } else {
        agx_jsonw_null(&w);
    }
    agx_jsonw_char(&w, '}');

    if (!agx_jsonw_finish(&w)) {
        return AGX_ERR_BUFFER_TOO_SMALL;
    }
    if (out_len != NULL) {
        *out_len = w.len;
    }
    return AGX_OK;
}

agx_status_t agx_scan_to_json(const agx_scan_record_t *scan, char *buf,
                              size_t cap, size_t *out_len)
{
    return scan_to_json_impl(scan, true, buf, cap, out_len);
}

agx_status_t agx_reference_to_json(const agx_reference_t *reference, char *buf,
                                   size_t cap, size_t *out_len)
{
    return reference_to_json_impl(reference, true, buf, cap, out_len);
}

static agx_status_t checksum_of(const char *data, size_t len, char out[AGX_CHECKSUM_MAX])
{
    char hex[AGX_SHA256_HEX_SIZE];
    int n;

    if (data == NULL || out == NULL) {
        return AGX_ERR_INVALID_ARG;
    }
    agx_sha256_hex(data, len, hex);
    n = snprintf(out, AGX_CHECKSUM_MAX, "sha256:%s", hex);
    if (n < 0 || (size_t)n >= AGX_CHECKSUM_MAX) {
        return AGX_ERR_OVERFLOW;
    }
    return AGX_OK;
}

agx_status_t agx_reference_update_checksum(agx_reference_t *reference)
{
    char buf[AGX_REFERENCE_JSON_MAX];
    char checksum[AGX_CHECKSUM_MAX];
    size_t len = 0;
    agx_status_t status;

    if (reference == NULL) {
        return AGX_ERR_INVALID_ARG;
    }
    status = reference_to_json_impl(reference, false, buf, sizeof(buf), &len);
    if (status != AGX_OK) {
        return status;
    }
    status = checksum_of(buf, len, checksum);
    if (status != AGX_OK) {
        return status;
    }
    memcpy(reference->checksum, checksum, sizeof(checksum));
    reference->checksum_present = true;
    return AGX_OK;
}

agx_status_t agx_reference_verify_checksum(const agx_reference_t *reference)
{
    char buf[AGX_REFERENCE_JSON_MAX];
    char checksum[AGX_CHECKSUM_MAX];
    size_t len = 0;
    agx_status_t status;

    if (reference == NULL || !reference->checksum_present) {
        return AGX_ERR_INVALID_ARG;
    }
    status = reference_to_json_impl(reference, false, buf, sizeof(buf), &len);
    if (status != AGX_OK) {
        return status;
    }
    status = checksum_of(buf, len, checksum);
    if (status != AGX_OK) {
        return status;
    }
    return (strcmp(checksum, reference->checksum) == 0) ? AGX_OK : AGX_ERR_CRC;
}

agx_status_t agx_scan_update_checksum(agx_scan_record_t *scan, char *scratch,
                                      size_t scratch_cap)
{
    char checksum[AGX_CHECKSUM_MAX];
    size_t len = 0;
    agx_status_t status;

    if (scan == NULL) {
        return AGX_ERR_INVALID_ARG;
    }
    status = scan_to_json_impl(scan, false, scratch, scratch_cap, &len);
    if (status != AGX_OK) {
        return status;
    }
    status = checksum_of(scratch, len, checksum);
    if (status != AGX_OK) {
        return status;
    }
    memcpy(scan->raw_checksum, checksum, sizeof(checksum));
    scan->raw_checksum_present = true;
    return AGX_OK;
}

agx_status_t agx_scan_verify_checksum(const agx_scan_record_t *scan, char *scratch,
                                      size_t scratch_cap)
{
    char checksum[AGX_CHECKSUM_MAX];
    size_t len = 0;
    agx_status_t status;

    if (scan == NULL || !scan->raw_checksum_present) {
        return AGX_ERR_INVALID_ARG;
    }
    status = scan_to_json_impl(scan, false, scratch, scratch_cap, &len);
    if (status != AGX_OK) {
        return status;
    }
    status = checksum_of(scratch, len, checksum);
    if (status != AGX_OK) {
        return status;
    }
    return (strcmp(checksum, scan->raw_checksum) == 0) ? AGX_OK : AGX_ERR_CRC;
}
