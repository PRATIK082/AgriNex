/* SPDX-License-Identifier: Apache-2.0 */
#ifndef AGX_SCAN_H
#define AGX_SCAN_H

#include "agx_core/agx_core.h"
#include "agx_core/agx_qc.h"

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define AGX_SCAN_JSON_MAX 32768u
#define AGX_REFERENCE_JSON_MAX 2048u
#define AGX_SCAN_ID_MAX 48u
#define AGX_DEVICE_ID_MAX 24u
#define AGX_CHECKSUM_MAX 72u

typedef struct {
    char reference_id[40];
    agx_scan_mode_t kind; /* AGX_MODE_DARK or AGX_MODE_WHITE */
    uint64_t captured_at_monotonic_ms;
    double integration_ms;
    uint8_t gain;
    agx_led_currents_t led_currents_ma;
    agx_temperatures_t temperatures;
    uint16_t raw_counts[AGX_CHANNEL_COUNT];
    agx_validity_t validity;
    bool checksum_present;
    char checksum[AGX_CHECKSUM_MAX];
} agx_reference_t;

typedef struct {
    uint16_t wavelength_nm;
    uint16_t raw_counts[AGX_MAX_REPLICATES];
    double calibrated[AGX_MAX_REPLICATES];
    double reflectance[AGX_MAX_REPLICATES];
    bool reflectance_present[AGX_MAX_REPLICATES];
    uint8_t replicate_count;
    bool calibrated_valid;
    agx_validity_t validity;
    bool snr_valid;
    double snr;
} agx_channel_record_t;

typedef struct {
    char scan_id[AGX_SCAN_ID_MAX];
    char device_id[AGX_DEVICE_ID_MAX];
    uint32_t sequence;
    agx_scan_mode_t mode;
    agx_scan_state_t state;
    uint64_t created_at_monotonic_ms;
    bool received_at_utc_present;
    char received_at_utc[32];
    double integration_ms;
    uint8_t gain;
    agx_illumination_t illumination;
    agx_led_currents_t led_currents_ma;
    agx_temperatures_t temperatures;
    uint8_t replicates;
    bool has_dark;
    bool has_white;
    agx_reference_t dark;
    agx_reference_t white;
    agx_channel_record_t channels[AGX_CHANNEL_COUNT];
    agx_qc_result_t qc;
    char firmware_version[16];
    uint32_t calibration_revision;
    bool raw_checksum_present;
    char raw_checksum[AGX_CHECKSUM_MAX];
} agx_scan_record_t;

void agx_reference_init(agx_reference_t *reference, const char *reference_id,
                        agx_scan_mode_t kind);
void agx_scan_init(agx_scan_record_t *scan);

/*
 * Emits the canonical JSON field order used by protocol/schemas/scan.json and
 * protocol/vectors/sample-scan.json. The buffer should be at least
 * AGX_SCAN_JSON_MAX bytes (the function also works with a smaller buffer and
 * returns AGX_ERR_BUFFER_TOO_SMALL instead of truncating).
 */
agx_status_t agx_scan_to_json(const agx_scan_record_t *scan, char *buf,
                              size_t cap, size_t *out_len);
agx_status_t agx_reference_to_json(const agx_reference_t *reference, char *buf,
                                   size_t cap, size_t *out_len);

/*
 * Checksums are SHA-256 over the canonical JSON with the checksum field
 * omitted, prefixed with "sha256:". This follows data-model.md; the simulator
 * fixture's raw_checksum construction is not normative.
 */
agx_status_t agx_reference_update_checksum(agx_reference_t *reference);
agx_status_t agx_reference_verify_checksum(const agx_reference_t *reference);
agx_status_t agx_scan_update_checksum(agx_scan_record_t *scan, char *scratch,
                                      size_t scratch_cap);
agx_status_t agx_scan_verify_checksum(const agx_scan_record_t *scan, char *scratch,
                                      size_t scratch_cap);

#ifdef __cplusplus
}
#endif

#endif /* AGX_SCAN_H */
