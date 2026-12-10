/* SPDX-License-Identifier: Apache-2.0 */
#include "test_util.h"

#include "agx_core/agx_json.h"
#include "agx_core/agx_qc.h"
#include "agx_core/agx_scan.h"

#include <stdio.h>
#include <string.h>

static char g_json[AGX_SCAN_JSON_MAX];
static char g_scratch[AGX_SCAN_JSON_MAX];

static void check_order(const char *json, const char *const *keys, size_t count)
{
    const char *previous = json;

    for (size_t i = 0; i < count; ++i) {
        const char *found = strstr(json, keys[i]);
        CHECK(found != NULL);
        if (found == NULL) {
            return;
        }
        if (i != 0u) {
            CHECK(found > previous);
        }
        previous = found;
    }
}

static void build_valid_scan(agx_scan_record_t *scan)
{
    agx_channel_samples_t samples;
    agx_channel_eval_t evals[AGX_CHANNEL_COUNT];
    agx_qc_limits_t limits;
    double white_deltas[AGX_CHANNEL_COUNT];

    agx_scan_init(scan);
    strncpy(scan->scan_id, "scan-0001-996ad8602a", sizeof(scan->scan_id) - 1u);
    strncpy(scan->device_id, "AGX-SOIL-SIM001", sizeof(scan->device_id) - 1u);
    strncpy(scan->firmware_version, "0.1.0", sizeof(scan->firmware_version) - 1u);
    scan->sequence = 1;
    scan->mode = AGX_MODE_SAMPLE;
    scan->state = AGX_STATE_COMPLETE;
    scan->created_at_monotonic_ms = 101000;
    scan->integration_ms = 27.8;
    scan->gain = 16;
    scan->led_currents_ma.white = 50;
    scan->led_currents_ma.uv = 0;
    scan->led_currents_ma.ir = 0;
    scan->temperatures.valid[0] = true;
    scan->temperatures.valid[1] = true;
    scan->temperatures.valid[2] = true;
    scan->temperatures.celsius[0] = 31.2;
    scan->temperatures.celsius[1] = 30.9;
    scan->temperatures.celsius[2] = 31.4;
    scan->replicates = 3;
    scan->calibration_revision = 1;

    scan->has_dark = true;
    agx_reference_init(&scan->dark, "ref-dark-1001", AGX_MODE_DARK);
    scan->dark.captured_at_monotonic_ms = 1001;
    scan->dark.integration_ms = 27.8;
    scan->dark.gain = 16;
    scan->dark.validity = AGX_VALIDITY_VALID;
    scan->dark.temperatures = scan->temperatures;

    scan->has_white = true;
    agx_reference_init(&scan->white, "ref-white-2001", AGX_MODE_WHITE);
    scan->white.captured_at_monotonic_ms = 2001;
    scan->white.integration_ms = 27.8;
    scan->white.gain = 16;
    scan->white.led_currents_ma.white = 50;
    scan->white.validity = AGX_VALIDITY_VALID;
    scan->white.temperatures = scan->temperatures;

    agx_qc_limits_default(&limits);
    for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
        scan->dark.raw_counts[i] = 100;
        scan->white.raw_counts[i] = 40000;
        white_deltas[i] = 39900.0;
        memset(&samples, 0, sizeof(samples));
        samples.count = 3;
        samples.calibrated_valid = true;
        for (uint8_t r = 0; r < 3; ++r) {
            samples.raw[r] = (uint16_t)(12000u + i * 10u + r * 5u);
            samples.calibrated[r] = (double)samples.raw[r] / 65535.0;
        }
        (void)agx_qc_eval_channel(&samples, 100.0, 40000.0, &limits, &evals[i]);
        scan->channels[i].replicate_count = 3;
        scan->channels[i].calibrated_valid = true;
        scan->channels[i].validity = evals[i].validity;
        scan->channels[i].snr_valid = evals[i].snr_valid;
        scan->channels[i].snr = evals[i].snr;
        for (uint8_t r = 0; r < 3; ++r) {
            scan->channels[i].raw_counts[r] = samples.raw[r];
            scan->channels[i].calibrated[r] = samples.calibrated[r];
            scan->channels[i].reflectance[r] = evals[i].reflectance[r];
            scan->channels[i].reflectance_present[r] = evals[i].reflectance_valid[r];
        }
    }
    agx_qc_finalize(evals, white_deltas, &limits, &scan->qc);

    CHECK(agx_reference_update_checksum(&scan->dark) == AGX_OK);
    CHECK(agx_reference_update_checksum(&scan->white) == AGX_OK);
}

void test_json(void)
{
    static const char *const scan_keys[] = {
        "\"scan_id\"", "\"device_id\"", "\"sequence\"", "\"mode\"", "\"state\"",
        "\"created_at_monotonic_ms\"", "\"received_at_utc\"", "\"integration_ms\"",
        "\"gain\"", "\"illumination\"", "\"led_currents_ma\"", "\"temperatures_c\"", "\"replicates\"",
        "\"references\"", "\"channels\"", "\"qc\"", "\"firmware_version\"",
        "\"calibration_revision\"", "\"raw_checksum\"",
    };
    static const char *const reference_keys[] = {
        "\"reference_id\"", "\"kind\"", "\"captured_at_monotonic_ms\"",
        "\"integration_ms\"", "\"gain\"", "\"led_currents_ma\"",
        "\"temperatures_c\"", "\"raw_counts\"", "\"validity\"", "\"checksum\"",
    };
    agx_scan_record_t scan;
    size_t length = 0;
    char reference_json[AGX_REFERENCE_JSON_MAX];

    build_valid_scan(&scan);
    CHECK(scan.qc.passed);
    CHECK_EQ_INT(scan.qc.valid_channels, 18);
    CHECK(scan.dark.checksum_present);
    CHECK_STR_CONTAINS(scan.dark.checksum, "sha256:");
    CHECK(agx_reference_verify_checksum(&scan.dark) == AGX_OK);

    CHECK(agx_scan_update_checksum(&scan, g_scratch, sizeof(g_scratch)) == AGX_OK);
    CHECK(scan.raw_checksum_present);
    CHECK_STR_CONTAINS(scan.raw_checksum, "sha256:");
    CHECK(agx_scan_verify_checksum(&scan, g_scratch, sizeof(g_scratch)) == AGX_OK);

    CHECK(agx_scan_to_json(&scan, g_json, sizeof(g_json), &length) == AGX_OK);
    CHECK(length == strlen(g_json));
    CHECK(length > 1000u);
    check_order(g_json, scan_keys, sizeof(scan_keys) / sizeof(scan_keys[0]));
    CHECK_STR_CONTAINS(g_json, "\"received_at_utc\":null");
    CHECK_STR_CONTAINS(g_json, "\"mode\":\"sample\"");
    CHECK_STR_CONTAINS(g_json, "\"state\":\"complete\"");
    CHECK_STR_CONTAINS(g_json, "\"illumination\":\"white\"");

    /* A matrix scan labels the exact LED combination it used. */
    scan.illumination = AGX_ILLUM_UV_WHITE;
    CHECK(agx_scan_to_json(&scan, g_json, sizeof(g_json), &length) == AGX_OK);
    CHECK_STR_CONTAINS(g_json, "\"illumination\":\"uv_white\"");
    scan.illumination = AGX_ILLUM_AMBIENT;
    CHECK(agx_scan_to_json(&scan, g_json, sizeof(g_json), &length) == AGX_OK);
    CHECK_STR_CONTAINS(g_json, "\"illumination\":\"ambient\"");
    scan.illumination = AGX_ILLUM_WHITE;
    CHECK_STR_CONTAINS(g_json, "\"led_currents_ma\":{\"white\":50,\"uv\":0,\"ir\":0}");
    CHECK_STR_CONTAINS(g_json, "\"temperatures_c\":[31.2,30.9,31.4]");
    CHECK_STR_CONTAINS(g_json, "\"wavelength_nm\":410");
    CHECK_STR_CONTAINS(g_json, "\"wavelength_nm\":940");
    CHECK_EQ_INT(test_count_occurrences(g_json, "\"wavelength_nm\""), 18);
    CHECK_EQ_INT(test_count_occurrences(g_json, "\"raw_counts\""), 20); /* 18 channels + 2 refs */
    CHECK_EQ_INT(test_count_occurrences(g_json, "\"reflectance\""), 18);
    CHECK_EQ_INT(test_count_occurrences(g_json, "\"calibrated\""), 18);
    CHECK_STR_CONTAINS(g_json, "\"qc\":{\"valid_channels\":18");
    CHECK_STR_CONTAINS(g_json, "\"passed\":true");

    CHECK(agx_scan_to_json(&scan, reference_json, 64, &length) == AGX_ERR_BUFFER_TOO_SMALL);

    CHECK(agx_reference_to_json(&scan.white, reference_json, sizeof(reference_json), &length) ==
          AGX_OK);
    check_order(reference_json, reference_keys,
                sizeof(reference_keys) / sizeof(reference_keys[0]));
    CHECK_STR_CONTAINS(reference_json, "\"kind\":\"white\"");
    CHECK_EQ_INT(test_count_occurrences(reference_json, "\"raw_counts\""), 1);
    CHECK_EQ_INT(test_count_occurrences(reference_json, "40000"), 18);

    /* Corrupting any raw count invalidates the scan checksum. */
    scan.channels[0].raw_counts[0] += 1u;
    CHECK(agx_scan_verify_checksum(&scan, g_scratch, sizeof(g_scratch)) == AGX_ERR_CRC);
    scan.channels[0].raw_counts[0] -= 1u;
    CHECK(agx_scan_verify_checksum(&scan, g_scratch, sizeof(g_scratch)) == AGX_OK);

    /* Invalid channel: reflectance becomes null and QC fails. */
    scan.channels[5].validity = AGX_VALIDITY_REFERENCE_INVALID;
    scan.channels[5].reflectance_present[0] = false;
    scan.qc.valid_channels = 17;
    scan.qc.passed = false;
    scan.state = AGX_STATE_ERROR;
    CHECK(agx_scan_to_json(&scan, g_json, sizeof(g_json), &length) == AGX_OK);
    CHECK_EQ_INT(test_count_occurrences(g_json, "\"reflectance\":null"), 1);
    CHECK_STR_CONTAINS(g_json, "\"validity\":\"reference_invalid\"");
    CHECK_STR_CONTAINS(g_json, "\"passed\":false");

    /* Calibrated values are null when the driver could not provide them. */
    scan.channels[0].calibrated_valid = false;
    CHECK(agx_scan_to_json(&scan, g_json, sizeof(g_json), &length) == AGX_OK);
    CHECK_EQ_INT(test_count_occurrences(g_json, "\"calibrated\":null"), 1);

    /* JSON escaping must never emit raw quotes/backslashes. */
    {
        char escaped[64];
        CHECK(agx_json_escape("a\"b\\c\n\t", escaped, sizeof(escaped)));
        CHECK_STR_EQ(escaped, "a\\\"b\\\\c\\n\\t");
        CHECK(!agx_json_escape("123456", escaped, 4));
    }

    /* Warmup is a device-level state and must never leak into scan JSON. */
    scan.state = AGX_STATE_WARMUP;
    CHECK(agx_scan_to_json(&scan, g_json, sizeof(g_json), &length) == AGX_OK);
    CHECK_STR_CONTAINS(g_json, "\"state\":\"idle\"");

    /* Replicate count must be consistent; never pad arrays. */
    scan.state = AGX_STATE_COMPLETE;
    scan.replicates = 2;
    CHECK(agx_scan_to_json(&scan, g_json, sizeof(g_json), &length) == AGX_ERR_INVALID_ARG);
}
