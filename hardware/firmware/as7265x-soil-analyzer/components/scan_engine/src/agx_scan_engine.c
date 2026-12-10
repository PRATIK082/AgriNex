/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_scan_engine.h"

#include "agx_device.h"
#include "agx_led_control.h"
#include "agx_storage.h"

#include "esp_log.h"
#include "esp_random.h"
#include "esp_timer.h"
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"
#include "freertos/task.h"
#include "nvs.h"

#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define AGX_WARMUP_MS 1200u
#define AGX_LED_SETTLE_MS 80u
#define AGX_SCAN_TASK_STACK 12288u
#define AGX_SATURATION_RAW 65000u
#define AGX_WHITE_MIN_RAW 500u
#define AGX_NVS_NAMESPACE "agx"

static const char *TAG = "agx_scan";

static agx_scan_record_t s_scan;
static agx_scan_record_t s_last;
static SemaphoreHandle_t s_lock;
static agx_scan_event_cb_t s_callback;
static void *s_callback_ctx;
static agx_illumination_t s_illumination = AGX_ILLUM_WHITE;
static uint32_t s_reference_sequence;

static portMUX_TYPE s_busy_lock = portMUX_INITIALIZER_UNLOCKED;
static bool s_busy;
static volatile bool s_abort;
static volatile agx_scan_state_t s_state = AGX_STATE_IDLE;
static volatile agx_fault_t s_fault = AGX_FAULT_NONE;

/* A white reference cached for capture_white=false. It is only reused when
 * integration, gain, illumination and current all match. */
static agx_reference_t s_cached_white;
static bool s_cached_white_valid;
static double s_cached_white_integration;
static uint8_t s_cached_white_gain;
static agx_illumination_t s_cached_white_illum;
static uint16_t s_cached_white_ma;

static void sync_illumination_current(uint16_t current_ma);

static uint64_t now_ms(void)
{
    return (uint64_t)(esp_timer_get_time() / 1000);
}

static void set_state(agx_scan_state_t state)
{
    s_state = state;
    s_scan.state = state;
}

static void emit_event(agx_scan_event_type_t type, agx_scan_state_t state,
                       const char *phase, uint8_t progress, uint8_t replicates_done,
                       bool qc_passed, agx_fault_t fault)
{
    if (s_callback == NULL) {
        return;
    }
    agx_scan_event_t event = {
        .type = type,
        .scan_id = s_scan.scan_id,
        .state = state,
        .phase = phase,
        .progress = progress,
        .replicates_done = replicates_done,
        .qc_passed = qc_passed,
        .fault = fault,
    };
    s_callback(&event, s_callback_ctx);
}

static void read_temperatures(agx_temperatures_t *out)
{
    double celsius[AS7265X_DEVICES] = {NAN, NAN, NAN};
    memset(out, 0, sizeof(*out));
    if (agx_device_read_temperatures(celsius) != ESP_OK) {
        return;
    }
    for (size_t i = 0; i < AS7265X_DEVICES; ++i) {
        out->valid[i] = isfinite(celsius[i]);
        out->celsius[i] = celsius[i];
    }
}

static esp_err_t measure_raw(uint16_t raw[AGX_CHANNEL_COUNT])
{
    as7265x_t *sensor = agx_device_sensor();
    if (sensor == NULL || !agx_device_sensor_present()) {
        return ESP_ERR_NOT_FOUND;
    }
    if (as7265x_measure(sensor, raw) != AS7265X_OK) {
        return ESP_FAIL;
    }
    return ESP_OK;
}

static bool raw_has_saturation(const uint16_t raw[AGX_CHANNEL_COUNT])
{
    for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
        if (raw[i] >= AGX_SATURATION_RAW) {
            return true;
        }
    }
    return false;
}

static uint16_t raw_max(const uint16_t raw[AGX_CHANNEL_COUNT])
{
    uint16_t value = 0;
    for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
        if (raw[i] > value) {
            value = raw[i];
        }
    }
    return value;
}

static void fill_reference(agx_reference_t *reference, agx_scan_mode_t kind,
                           const char *reference_id, const uint16_t raw[AGX_CHANNEL_COUNT],
                           agx_illumination_t illumination, uint16_t current_ma,
                           agx_validity_t validity)
{
    agx_reference_init(reference, reference_id, kind);
    reference->captured_at_monotonic_ms = now_ms();
    reference->integration_ms = s_scan.integration_ms;
    reference->gain = s_scan.gain;
    const uint8_t mask = agx_illumination_mask(illumination);
    if (mask & AGX_ILLUM_MASK_WHITE) {
        reference->led_currents_ma.white = current_ma;
    }
    if (mask & AGX_ILLUM_MASK_UV) {
        reference->led_currents_ma.uv = current_ma;
    }
    if (mask & AGX_ILLUM_MASK_IR) {
        reference->led_currents_ma.ir = current_ma;
    }
    read_temperatures(&reference->temperatures);
    memcpy(reference->raw_counts, raw, sizeof(reference->raw_counts));
    reference->validity = validity;
    (void)agx_reference_update_checksum(reference);
}

static esp_err_t capture_dark(agx_reference_t *out)
{
    uint16_t raw[AGX_CHANNEL_COUNT] = {0};

    (void)agx_led_off();
    vTaskDelay(pdMS_TO_TICKS(30));
    esp_err_t err = measure_raw(raw);
    if (err != ESP_OK) {
        return err;
    }
    char id[40];
    snprintf(id, sizeof(id), "ref-dark-%04u", (unsigned)(++s_reference_sequence % 10000u));
    agx_validity_t validity =
        raw_has_saturation(raw) ? AGX_VALIDITY_SATURATED : AGX_VALIDITY_VALID;
    fill_reference(out, AGX_MODE_DARK, id, raw, AGX_ILLUM_WHITE, 0, validity);
    s_scan.has_dark = true;
    s_scan.dark = *out;
    return validity == AGX_VALIDITY_VALID ? ESP_OK : ESP_ERR_INVALID_STATE;
}

/*
 * Captures the white reference under the same illumination as the sample.
 * Saturating or too-dark references are retried by lowering/increasing
 * integration and then gain; every change is reflected in the scan record.
 */
static uint16_t illumination_current(void);

static esp_err_t capture_white(agx_reference_t *out)
{
    as7265x_t *sensor = agx_device_sensor();
    if (sensor == NULL) {
        return ESP_ERR_NOT_FOUND;
    }

    double integration = s_scan.integration_ms;
    uint8_t gain = s_scan.gain;
    uint16_t raw[AGX_CHANNEL_COUNT] = {0};
    bool saturated = false;
    bool too_dark = false;

    for (int attempt = 0; attempt < 6; ++attempt) {
        if (as7265x_set_gain(sensor, gain) != AS7265X_OK ||
            as7265x_set_integration_ms(sensor, integration) != AS7265X_OK) {
            return ESP_ERR_INVALID_ARG;
        }
        s_scan.gain = sensor->gain;
        s_scan.integration_ms = (double)sensor->integration_ms_x100 / 100.0;

        if (agx_led_on_mask(agx_illumination_mask(s_illumination), illumination_current()) != ESP_OK) {
            return ESP_ERR_INVALID_STATE;
        }
        sync_illumination_current(agx_led_current_ma());
        vTaskDelay(pdMS_TO_TICKS(AGX_LED_SETTLE_MS));
        esp_err_t err = measure_raw(raw);
        (void)agx_led_off();
        if (err != ESP_OK) {
            return err;
        }

        saturated = raw_has_saturation(raw);
        too_dark = raw_max(raw) < AGX_WHITE_MIN_RAW;
        if (!saturated && !too_dark) {
            break;
        }
        if (saturated) {
            ESP_LOGW(TAG, "white saturated (integration %.2f ms, gain %u); retrying",
                     integration, gain);
            if (integration > 3.0) {
                integration = fmax(2.78, integration / 2.0);
            } else if (gain > 1) {
                gain = gain == 64 ? 16 : gain == 16 ? 3 : 1;
            } else {
                break;
            }
        } else {
            ESP_LOGW(TAG, "white too dark (integration %.2f ms, gain %u); retrying",
                     integration, gain);
            if (integration < 711.0) {
                integration = fmin(711.0, integration * 2.0);
            } else {
                break;
            }
        }
        vTaskDelay(pdMS_TO_TICKS(20));
    }

    char id[40];
    snprintf(id, sizeof(id), "ref-white-%04u", (unsigned)(++s_reference_sequence % 10000u));
    agx_validity_t validity = AGX_VALIDITY_VALID;
    if (saturated) {
        validity = AGX_VALIDITY_SATURATED;
    } else if (too_dark) {
        validity = AGX_VALIDITY_LOW_SIGNAL;
    }
    fill_reference(out, AGX_MODE_WHITE, id, raw, s_illumination,
                   illumination_current(), validity);
    s_scan.has_white = true;
    s_scan.white = *out;
    return validity == AGX_VALIDITY_VALID ? ESP_OK : ESP_ERR_INVALID_STATE;
}

static void set_scan_illumination_current(const agx_scan_request_t *request)
{
    const uint8_t mask = agx_illumination_mask(request->illumination);
    memset(&s_scan.led_currents_ma, 0, sizeof(s_scan.led_currents_ma));
    if (mask & AGX_ILLUM_MASK_WHITE) {
        s_scan.led_currents_ma.white = request->led_current_ma;
    }
    if (mask & AGX_ILLUM_MASK_UV) {
        s_scan.led_currents_ma.uv = request->led_current_ma;
    }
    if (mask & AGX_ILLUM_MASK_IR) {
        s_scan.led_currents_ma.ir = request->led_current_ma;
    }
}

static uint16_t illumination_current(void)
{
    if (s_scan.led_currents_ma.white != 0) {
        return s_scan.led_currents_ma.white;
    }
    if (s_scan.led_currents_ma.uv != 0) {
        return s_scan.led_currents_ma.uv;
    }
    return s_scan.led_currents_ma.ir;
}

static void sync_illumination_current(uint16_t current_ma)
{
    const uint8_t mask = agx_illumination_mask(s_illumination);
    if (mask & AGX_ILLUM_MASK_WHITE) {
        s_scan.led_currents_ma.white = current_ma;
    }
    if (mask & AGX_ILLUM_MASK_UV) {
        s_scan.led_currents_ma.uv = current_ma;
    }
    if (mask & AGX_ILLUM_MASK_IR) {
        s_scan.led_currents_ma.ir = current_ma;
    }
}

static void fail_scan(agx_fault_t fault, const char *phase, uint8_t progress)
{
    set_state(AGX_STATE_ERROR);
    s_fault = fault;
    s_scan.qc.passed = false;
    (void)agx_led_off();
    ESP_LOGE(TAG, "scan %s failed: %s (%s)", s_scan.scan_id, agx_fault_str(fault), phase);
    emit_event(AGX_SCAN_EVENT_ERROR, AGX_STATE_ERROR, phase, progress, 0, false, fault);
}

static void finish_scan(void)
{
    agx_scan_record_t *scan = &s_scan;
    char *scratch = malloc(AGX_SCAN_JSON_MAX);
    if (scratch == NULL) {
        fail_scan(AGX_FAULT_INTERNAL_FAULT, "checksum", 95);
        return;
    }
    agx_status_t checksum_status = agx_scan_update_checksum(scan, scratch, AGX_SCAN_JSON_MAX);
    free(scratch);
    if (checksum_status != AGX_OK) {
        fail_scan(AGX_FAULT_INTERNAL_FAULT, "checksum", 95);
        return;
    }

    char *json = malloc(AGX_SCAN_JSON_MAX);
    if (json == NULL) {
        fail_scan(AGX_FAULT_INTERNAL_FAULT, "storage", 95);
        return;
    }
    size_t len = 0;
    if (agx_scan_to_json(scan, json, AGX_SCAN_JSON_MAX, &len) != AGX_OK ||
        agx_storage_save_scan(scan, json, len) != ESP_OK) {
        free(json);
        fail_scan(AGX_FAULT_BUFFER_OVERFLOW, "storage", 95);
        return;
    }
    free(json);

    set_state(AGX_STATE_COMPLETE);
    s_fault = AGX_FAULT_NONE;
    agx_device_note_scan_completed();
    agx_device_note_storage_write();
    agx_device_set_last_scan(scan->scan_id);

    if (xSemaphoreTake(s_lock, portMAX_DELAY) == pdTRUE) {
        s_last = *scan;
        xSemaphoreGive(s_lock);
    }

    emit_event(AGX_SCAN_EVENT_COMPLETE, AGX_STATE_COMPLETE, "complete", 100,
               scan->replicates, scan->qc.passed, AGX_FAULT_NONE);
    ESP_LOGI(TAG, "scan %s complete (qc=%s, valid=%u/18)", scan->scan_id,
             scan->qc.passed ? "pass" : "fail", scan->qc.valid_channels);
}

static esp_err_t run_scan(const agx_scan_request_t *request)
{
    as7265x_t *sensor = agx_device_sensor();
    if (sensor == NULL || !agx_device_sensor_present()) {
        fail_scan(AGX_FAULT_NOT_FITTED, "sensor", 0);
        return ESP_ERR_NOT_FOUND;
    }

    set_state(AGX_STATE_WARMUP);
    emit_event(AGX_SCAN_EVENT_PROGRESS, AGX_STATE_IDLE, "warmup", 5, 0, false,
               AGX_FAULT_NONE);
    (void)agx_led_off();
    vTaskDelay(pdMS_TO_TICKS(AGX_WARMUP_MS));
    if (s_abort) {
        return ESP_ERR_INVALID_STATE;
    }

    if (as7265x_set_gain(sensor, s_scan.gain) != AS7265X_OK ||
        as7265x_set_integration_ms(sensor, s_scan.integration_ms) != AS7265X_OK) {
        fail_scan(AGX_FAULT_INTERNAL_FAULT, "config", 5);
        return ESP_FAIL;
    }
    if (agx_illumination_mask(s_illumination) != 0 &&
        as7265x_set_bulb_current(sensor, illumination_current()) != AS7265X_OK) {
        fail_scan(AGX_FAULT_INTERNAL_FAULT, "config", 5);
        return ESP_FAIL;
    }
    s_scan.gain = sensor->gain;
    s_scan.integration_ms = (double)sensor->integration_ms_x100 / 100.0;
    sync_illumination_current(sensor->bulb_current_ma);
    set_state(AGX_STATE_DARK);
    emit_event(AGX_SCAN_EVENT_PROGRESS, AGX_STATE_DARK, "dark", 12, 0, false,
               AGX_FAULT_NONE);
    if (capture_dark(&s_scan.dark) != ESP_OK) {
        fail_scan(AGX_FAULT_REFERENCE_INVALID, "dark", 15);
        return ESP_FAIL;
    }
    if (s_abort) {
        return ESP_ERR_INVALID_STATE;
    }

    set_state(AGX_STATE_WHITE);
    emit_event(AGX_SCAN_EVENT_PROGRESS, AGX_STATE_WHITE, "white", 20, 0, false,
               AGX_FAULT_NONE);
    agx_reference_t white;
    bool reused = false;
    if (!request->capture_white && s_cached_white_valid &&
        s_cached_white_integration == s_scan.integration_ms &&
        s_cached_white_gain == s_scan.gain &&
        s_cached_white_illum == s_illumination &&
        s_cached_white_ma == illumination_current()) {
        white = s_cached_white;
        s_scan.white = white;
        s_scan.has_white = true;
        reused = true;
        ESP_LOGI(TAG, "reusing cached white reference %s", white.reference_id);
    }
    if (!reused) {
        double before_integration = s_scan.integration_ms;
        uint8_t before_gain = s_scan.gain;
        esp_err_t err = capture_white(&white);
        if (s_scan.integration_ms != before_integration || s_scan.gain != before_gain) {
            /* The reflectance model needs dark and white at the same settings. */
            if (capture_dark(&s_scan.dark) != ESP_OK) {
                fail_scan(AGX_FAULT_REFERENCE_INVALID, "dark", 25);
                return ESP_FAIL;
            }
            s_scan.has_white = false;
            esp_err_t retry = capture_white(&white);
            if (retry != ESP_OK) {
                fail_scan(AGX_FAULT_REFERENCE_INVALID, "white", 25);
                return retry;
            }
            err = ESP_OK;
        }
        if (err != ESP_OK) {
            fail_scan(AGX_FAULT_REFERENCE_INVALID, "white", 25);
            return err;
        }
        s_cached_white = white;
        s_cached_white_valid = true;
        s_cached_white_integration = s_scan.integration_ms;
        s_cached_white_gain = s_scan.gain;
        s_cached_white_illum = s_illumination;
        s_cached_white_ma = illumination_current();
    }
    if (s_abort) {
        return ESP_ERR_INVALID_STATE;
    }

    set_state(AGX_STATE_SAMPLE);
    for (uint8_t replicate = 0; replicate < s_scan.replicates; ++replicate) {
        if (s_abort) {
            return ESP_ERR_INVALID_STATE;
        }
        if (agx_led_on_mask(agx_illumination_mask(s_illumination), illumination_current()) != ESP_OK) {
            fail_scan(AGX_FAULT_OVER_TEMPERATURE, "illumination", 30);
            return ESP_FAIL;
        }
        vTaskDelay(pdMS_TO_TICKS(AGX_LED_SETTLE_MS));
        uint16_t raw[AGX_CHANNEL_COUNT] = {0};
        esp_err_t err = measure_raw(raw);
        (void)agx_led_off();
        if (err != ESP_OK) {
            fail_scan(AGX_FAULT_INTERNAL_FAULT, "sample", 30);
            return err;
        }
        for (size_t channel = 0; channel < AGX_CHANNEL_COUNT; ++channel) {
            s_scan.channels[channel].raw_counts[replicate] = raw[channel];
            s_scan.channels[channel].replicate_count = replicate + 1;
            s_scan.channels[channel].calibrated_valid = false;
        }
        uint8_t progress = (uint8_t)(30u + (replicate + 1u) * 12u);
        emit_event(AGX_SCAN_EVENT_PROGRESS, AGX_STATE_SAMPLE, "sample", progress,
                   replicate + 1, false, AGX_FAULT_NONE);
        vTaskDelay(pdMS_TO_TICKS(20));
    }

    read_temperatures(&s_scan.temperatures);
    if (s_scan.has_dark) {
        s_scan.dark.temperatures = s_scan.temperatures;
    }
    if (s_scan.has_white) {
        s_scan.white.temperatures = s_scan.temperatures;
    }

    set_state(AGX_STATE_QC);
    emit_event(AGX_SCAN_EVENT_PROGRESS, AGX_STATE_QC, "qc", 92, s_scan.replicates,
               false, AGX_FAULT_NONE);

    agx_qc_limits_t limits;
    agx_qc_limits_default(&limits);
    agx_channel_eval_t evals[AGX_CHANNEL_COUNT];
    double white_deltas[AGX_CHANNEL_COUNT];

    for (size_t i = 0; i < AGX_CHANNEL_COUNT; ++i) {
        agx_channel_samples_t samples;
        memset(&samples, 0, sizeof(samples));
        samples.count = s_scan.channels[i].replicate_count;
        samples.calibrated_valid = false;
        for (size_t r = 0; r < samples.count; ++r) {
            samples.raw[r] = s_scan.channels[i].raw_counts[r];
        }
        (void)agx_qc_eval_channel(&samples, (double)s_scan.dark.raw_counts[i],
                                  (double)s_scan.white.raw_counts[i], &limits, &evals[i]);
        white_deltas[i] = (double)s_scan.white.raw_counts[i] -
                          (double)s_scan.dark.raw_counts[i];

        s_scan.channels[i].validity = evals[i].validity;
        s_scan.channels[i].snr_valid = evals[i].snr_valid;
        s_scan.channels[i].snr = evals[i].snr;
        s_scan.channels[i].calibrated_valid = false;
        for (size_t r = 0; r < AGX_MAX_REPLICATES; ++r) {
            s_scan.channels[i].reflectance_present[r] = evals[i].reflectance_valid[r];
            s_scan.channels[i].reflectance[r] =
                evals[i].reflectance_valid[r] ? evals[i].reflectance[r] : 0.0;
            s_scan.channels[i].calibrated[r] = 0.0;
        }
    }
    agx_qc_finalize(evals, white_deltas, &limits, &s_scan.qc);

    if (s_scan.qc.valid_channels == 0) {
        fail_scan(AGX_FAULT_LOW_SIGNAL, "qc", 95);
        return ESP_ERR_INVALID_STATE;
    }

    finish_scan();
    return ESP_OK;
}

static uint32_t next_sequence(void)
{
    nvs_handle_t handle;
    uint32_t sequence = 1;
    if (nvs_open(AGX_NVS_NAMESPACE, NVS_READWRITE, &handle) != ESP_OK) {
        return sequence;
    }
    if (nvs_get_u32(handle, "seq", &sequence) != ESP_OK) {
        sequence = 1;
    }
    uint32_t next = sequence + 1u;
    if (nvs_set_u32(handle, "seq", next) == ESP_OK) {
        (void)nvs_commit(handle);
    }
    nvs_close(handle);
    return sequence;
}

static void scan_task(void *arg)
{
    (void)arg;
    agx_scan_request_t request = *(agx_scan_request_t *)arg;
    free(arg);

    esp_err_t err = run_scan(&request);
    if (err == ESP_ERR_INVALID_STATE && s_abort) {
        set_state(AGX_STATE_ABORTED);
        s_fault = AGX_FAULT_NONE;
        s_scan.qc.passed = false;
        (void)agx_led_off();
        agx_device_note_scan_failed();
        emit_event(AGX_SCAN_EVENT_ABORTED, AGX_STATE_ABORTED, "aborted", 0, 0, false,
                   AGX_FAULT_NONE);
        ESP_LOGW(TAG, "scan %s aborted", s_scan.scan_id);
    } else if (err != ESP_OK) {
        agx_device_note_scan_failed();
    }

    s_abort = false;
    taskENTER_CRITICAL(&s_busy_lock);
    s_busy = false;
    taskEXIT_CRITICAL(&s_busy_lock);
    vTaskDelete(NULL);
}

esp_err_t agx_scan_engine_init(agx_scan_event_cb_t callback, void *callback_ctx)
{
    s_callback = callback;
    s_callback_ctx = callback_ctx;
    s_lock = xSemaphoreCreateMutex();
    if (s_lock == NULL) {
        return ESP_ERR_NO_MEM;
    }
    agx_scan_init(&s_scan);
    agx_scan_init(&s_last);
    set_state(AGX_STATE_IDLE);
    return ESP_OK;
}

esp_err_t agx_scan_engine_start(const agx_scan_request_t *request,
                                char *scan_id_out, size_t scan_id_cap)
{
    if (request == NULL || scan_id_out == NULL || scan_id_cap < 8) {
        return ESP_ERR_INVALID_ARG;
    }
    if (request->replicates < 1 || request->replicates > AGX_MAX_REPLICATES ||
        request->led_current_ma < AGX_LED_MIN_MA ||
        request->led_current_ma > AGX_LED_MAX_MA ||
        !(request->integration_ms >= 2.78 && request->integration_ms <= 711.0) ||
        (request->gain != 1 && request->gain != 3 && request->gain != 16 &&
         request->gain != 64)) {
        return ESP_ERR_INVALID_ARG;
    }
    if (!agx_device_sensor_present()) {
        return ESP_ERR_NOT_FOUND;
    }

    taskENTER_CRITICAL(&s_busy_lock);
    if (s_busy) {
        taskEXIT_CRITICAL(&s_busy_lock);
        return ESP_ERR_INVALID_STATE;
    }
    s_busy = true;
    taskEXIT_CRITICAL(&s_busy_lock);

    agx_scan_init(&s_scan);
    s_scan.sequence = next_sequence();
    snprintf(s_scan.scan_id, sizeof(s_scan.scan_id), "scan-%04u-%08x",
             (unsigned)(s_scan.sequence % 10000u), (unsigned)esp_random());
    strncpy(s_scan.device_id, agx_device_id(), sizeof(s_scan.device_id) - 1u);
    s_scan.mode = AGX_MODE_SAMPLE;
    s_scan.state = AGX_STATE_WARMUP;
    s_scan.created_at_monotonic_ms = now_ms();
    s_scan.received_at_utc_present = false;
    s_scan.integration_ms = request->integration_ms;
    s_scan.gain = request->gain;
    s_scan.replicates = request->replicates;
    s_illumination = request->illumination;
    s_scan.calibration_revision = agx_device_calibration_revision();
    set_scan_illumination_current(request);
    agx_device_note_scan_started();
    set_state(AGX_STATE_WARMUP);
    s_fault = AGX_FAULT_NONE;
    s_abort = false;

    snprintf(scan_id_out, scan_id_cap, "%s", s_scan.scan_id);

    agx_scan_request_t *task_arg = malloc(sizeof(*task_arg));
    if (task_arg == NULL) {
        taskENTER_CRITICAL(&s_busy_lock);
        s_busy = false;
        taskEXIT_CRITICAL(&s_busy_lock);
        return ESP_ERR_NO_MEM;
    }
    *task_arg = *request;
    task_arg->sample_id = NULL;
    if (xTaskCreate(scan_task, "agx_scan", AGX_SCAN_TASK_STACK, task_arg, 6, NULL) !=
        pdPASS) {
        free(task_arg);
        taskENTER_CRITICAL(&s_busy_lock);
        s_busy = false;
        taskEXIT_CRITICAL(&s_busy_lock);
        return ESP_ERR_NO_MEM;
    }
    return ESP_OK;
}

esp_err_t agx_scan_engine_abort(void)
{
    if (!s_busy) {
        return ESP_ERR_NOT_FOUND;
    }
    s_abort = true;
    return ESP_OK;
}

bool agx_scan_engine_busy(void)
{
    return s_busy;
}

agx_scan_state_t agx_scan_engine_state(void)
{
    return s_state;
}

agx_fault_t agx_scan_engine_fault(void)
{
    return s_fault;
}

esp_err_t agx_scan_engine_last(agx_scan_record_t *out)
{
    if (out == NULL) {
        return ESP_ERR_INVALID_ARG;
    }
    if (xSemaphoreTake(s_lock, portMAX_DELAY) != pdTRUE) {
        return ESP_ERR_TIMEOUT;
    }
    *out = s_last;
    xSemaphoreGive(s_lock);
    return ESP_OK;
}

esp_err_t agx_scan_engine_capture_reference(agx_scan_mode_t kind,
                                            agx_reference_t *out)
{
    if (out == NULL || (kind != AGX_MODE_DARK && kind != AGX_MODE_WHITE)) {
        return ESP_ERR_INVALID_ARG;
    }
    if (s_busy) {
        return ESP_ERR_INVALID_STATE;
    }
    if (!agx_device_sensor_present()) {
        return ESP_ERR_NOT_FOUND;
    }
    taskENTER_CRITICAL(&s_busy_lock);
    if (s_busy) {
        taskEXIT_CRITICAL(&s_busy_lock);
        return ESP_ERR_INVALID_STATE;
    }
    s_busy = true;
    taskEXIT_CRITICAL(&s_busy_lock);

    /* Standalone reference captures run with fixed settings. Preserve the
     * configuration of any previous scan so a later sample scan is not
     * silently reinterpreted with these reference settings. */
    const uint8_t saved_gain = s_scan.gain;
    const double saved_integration = s_scan.integration_ms;
    const agx_led_currents_t saved_currents = s_scan.led_currents_ma;
    const bool saved_has_dark = s_scan.has_dark;
    const bool saved_has_white = s_scan.has_white;
    const agx_illumination_t saved_illumination = s_illumination;

    esp_err_t result = ESP_FAIL;
    as7265x_t *sensor = agx_device_sensor();
    if (as7265x_set_gain(sensor, 16) == AS7265X_OK &&
        as7265x_set_integration_ms(sensor, 140.0) == AS7265X_OK) {
        s_scan.gain = sensor->gain;
        s_scan.integration_ms = (double)sensor->integration_ms_x100 / 100.0;
        if (kind == AGX_MODE_DARK) {
            result = capture_dark(out);
        } else {
            if (as7265x_set_bulb_current(sensor, 50) == AS7265X_OK) {
                s_illumination = AGX_ILLUM_WHITE;
                s_scan.led_currents_ma.white = sensor->bulb_current_ma;
                s_scan.led_currents_ma.uv = 0;
                s_scan.led_currents_ma.ir = 0;
                result = capture_white(out);
            }
        }
    }
    (void)agx_led_off();

    s_scan.gain = saved_gain;
    s_scan.integration_ms = saved_integration;
    s_scan.led_currents_ma = saved_currents;
    s_scan.has_dark = saved_has_dark;
    s_scan.has_white = saved_has_white;
    s_illumination = saved_illumination;
    /* The white cache now belongs to the reference settings, not to the
     * restored sample configuration. Force a fresh white capture next time. */
    s_cached_white_valid = false;

    taskENTER_CRITICAL(&s_busy_lock);
    s_busy = false;
    taskEXIT_CRITICAL(&s_busy_lock);
    return result;
}
