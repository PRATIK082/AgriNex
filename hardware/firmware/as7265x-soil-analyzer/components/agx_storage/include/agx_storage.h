/* SPDX-License-Identifier: Apache-2.0 */
/*
 * Immutable scan storage: one JSON file per completed scan on LittleFS plus a
 * small index ring. The index is metadata only; the JSON file is authoritative
 * and is never rewritten after a successful save.
 */
#ifndef AGX_STORAGE_H
#define AGX_STORAGE_H

#include "agx_core/agx_scan.h"

#include "esp_err.h"

#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

#define AGX_STORAGE_MAX_SCANS 64

esp_err_t agx_storage_init(void);
esp_err_t agx_storage_save_scan(const agx_scan_record_t *scan, const char *json, size_t len);
esp_err_t agx_storage_load_scan(const char *scan_id, char *buf, size_t cap, size_t *out_len);

/* newest-first list; `before` may be NULL. limit <= 0 means "all". */
esp_err_t agx_storage_list_json(char *buf, size_t cap, size_t *out_len, int limit,
                                const char *before);
uint32_t agx_storage_count(void);

#ifdef __cplusplus
}
#endif

#endif /* AGX_STORAGE_H */
