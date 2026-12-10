/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_storage.h"

#include "agx_core/agx_json.h"
#include "agx_device.h"

#include "esp_littlefs.h"
#include "esp_log.h"

#include <dirent.h>
#include <stdio.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

#define AGX_STORAGE_BASE "/storage"
#define AGX_STORAGE_INDEX AGX_STORAGE_BASE "/index.txt"
#define AGX_SCAN_ID_MAX_LEN 47u

static const char *TAG = "agx_storage";

typedef struct {
    char id[48];
    uint32_t sequence;
    uint64_t created_ms;
    bool qc_passed;
} entry_t;

static entry_t s_entries[AGX_STORAGE_MAX_SCANS];
static size_t s_count;

static bool id_is_safe(const char *scan_id)
{
    size_t len = 0;

    if (scan_id == NULL || scan_id[0] == '\0') {
        return false;
    }
    for (const char *p = scan_id; *p != '\0'; p++) {
        bool ok = (*p >= 'a' && *p <= 'z') || (*p >= 'A' && *p <= 'Z') ||
                  (*p >= '0' && *p <= '9') || *p == '-' || *p == '_' || *p == '.';
        if (!ok) {
            return false;
        }
        if (++len > AGX_SCAN_ID_MAX_LEN) {
            return false;
        }
    }
    return true;
}

static void scan_path(const char *scan_id, char *out, size_t cap)
{
    snprintf(out, cap, AGX_STORAGE_BASE "/%s.json", scan_id);
}

static void write_index(void)
{
    FILE *file = fopen(AGX_STORAGE_INDEX, "w");
    if (file == NULL) {
        ESP_LOGW(TAG, "Could not rewrite the scan index");
        return;
    }
    for (size_t i = 0; i < s_count; i++) {
        fprintf(file, "%s|%lu|%llu|%d\n", s_entries[i].id,
                (unsigned long)s_entries[i].sequence,
                (unsigned long long)s_entries[i].created_ms,
                s_entries[i].qc_passed ? 1 : 0);
    }
    fclose(file);
}

static void append_entry(const entry_t *entry)
{
    if (s_count == AGX_STORAGE_MAX_SCANS) {
        char path[96];
        scan_path(s_entries[0].id, path, sizeof(path));
        (void)unlink(path);
        memmove(&s_entries[0], &s_entries[1], sizeof(s_entries[0]) * (s_count - 1));
        s_count--;
    }
    s_entries[s_count++] = *entry;
}

static void read_index(void)
{
    FILE *file = fopen(AGX_STORAGE_INDEX, "r");
    if (file == NULL) {
        return;
    }
    char line[160];
    while (s_count < AGX_STORAGE_MAX_SCANS && fgets(line, sizeof(line), file) != NULL) {
        char *id = line;
        char *sequence = strchr(line, '|');
        if (sequence == NULL) {
            continue;
        }
        *sequence++ = '\0';
        char *created = strchr(sequence, '|');
        if (created == NULL) {
            continue;
        }
        *created++ = '\0';
        char *qc = strchr(created, '|');
        if (qc == NULL) {
            continue;
        }
        *qc++ = '\0';
        if (!id_is_safe(id)) {
            continue;
        }
        entry_t entry;
        memset(&entry, 0, sizeof(entry));
        snprintf(entry.id, sizeof(entry.id), "%.47s", id);
        entry.sequence = (uint32_t)strtoul(sequence, NULL, 10);
        entry.created_ms = (uint64_t)strtoull(created, NULL, 10);
        entry.qc_passed = atoi(qc) != 0;
        s_entries[s_count++] = entry;
    }
    fclose(file);
}

static void rebuild_index_from_files(void)
{
    DIR *dir = opendir(AGX_STORAGE_BASE);
    if (dir == NULL) {
        return;
    }
    struct dirent *item;
    s_count = 0;
    while (s_count < AGX_STORAGE_MAX_SCANS && (item = readdir(dir)) != NULL) {
        size_t len = strlen(item->d_name);
        if (len < 6u || len > AGX_SCAN_ID_MAX_LEN + 5u ||
            strcmp(item->d_name + len - 5u, ".json") != 0) {
            continue;
        }
        char id[48];
        snprintf(id, sizeof(id), "%.*s", (int)(len - 5u), item->d_name);
        if (!id_is_safe(id)) {
            continue;
        }
        entry_t entry;
        memset(&entry, 0, sizeof(entry));
        snprintf(entry.id, sizeof(entry.id), "%.47s", id);
        s_entries[s_count++] = entry;
    }
    closedir(dir);
    write_index();
}

esp_err_t agx_storage_init(void)
{
    esp_vfs_littlefs_conf_t config = {
        .base_path = AGX_STORAGE_BASE,
        .partition_label = "storage",
        .format_if_mount_failed = true,
        .dont_mount = false,
    };
    esp_err_t err = esp_vfs_littlefs_register(&config);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "LittleFS mount failed: %s", esp_err_to_name(err));
        return err;
    }
    size_t total = 0;
    size_t used = 0;
    if (esp_littlefs_info("storage", &total, &used) == ESP_OK) {
        ESP_LOGI(TAG, "LittleFS: %u/%u bytes used", (unsigned)used, (unsigned)total);
    }
    s_count = 0;
    read_index();
    if (s_count == 0) {
        rebuild_index_from_files();
    }
    ESP_LOGI(TAG, "%u stored scan(s)", (unsigned)s_count);
    return ESP_OK;
}

esp_err_t agx_storage_save_scan(const agx_scan_record_t *scan, const char *json, size_t len)
{
    if (scan == NULL || json == NULL || len == 0u || !id_is_safe(scan->scan_id)) {
        return ESP_ERR_INVALID_ARG;
    }
    char path[96];
    scan_path(scan->scan_id, path, sizeof(path));

    FILE *file = fopen(path, "wb");
    if (file == NULL) {
        return ESP_FAIL;
    }
    size_t written = fwrite(json, 1, len, file);
    if (fclose(file) != 0 || written != len) {
        (void)unlink(path);
        return ESP_FAIL;
    }

    entry_t entry;
    memset(&entry, 0, sizeof(entry));
    snprintf(entry.id, sizeof(entry.id), "%.47s", scan->scan_id);
    entry.sequence = scan->sequence;
    entry.created_ms = scan->created_at_monotonic_ms;
    entry.qc_passed = scan->qc.passed;
    append_entry(&entry);
    write_index();
    agx_device_note_storage_write();
    return ESP_OK;
}

esp_err_t agx_storage_load_scan(const char *scan_id, char *buf, size_t cap, size_t *out_len)
{
    if (scan_id == NULL || buf == NULL || out_len == NULL || !id_is_safe(scan_id) ||
        cap < 2u) {
        return ESP_ERR_INVALID_ARG;
    }
    char path[96];
    scan_path(scan_id, path, sizeof(path));
    FILE *file = fopen(path, "rb");
    if (file == NULL) {
        return ESP_ERR_NOT_FOUND;
    }
    if (fseek(file, 0, SEEK_END) != 0) {
        fclose(file);
        return ESP_FAIL;
    }
    long size = ftell(file);
    if (size < 0 || (size_t)size >= cap) {
        fclose(file);
        return ESP_ERR_INVALID_SIZE;
    }
    rewind(file);
    size_t read = fread(buf, 1, (size_t)size, file);
    fclose(file);
    if (read != (size_t)size) {
        return ESP_FAIL;
    }
    buf[read] = '\0';
    *out_len = read;
    return ESP_OK;
}

esp_err_t agx_storage_list_json(char *buf, size_t cap, size_t *out_len, int limit,
                                const char *before)
{
    if (buf == NULL || out_len == NULL) {
        return ESP_ERR_INVALID_ARG;
    }
    size_t start = s_count;
    if (before != NULL && before[0] != '\0') {
        for (size_t i = 0; i < s_count; i++) {
            if (strcmp(s_entries[i].id, before) == 0) {
                start = i;
                break;
            }
        }
    }
    agx_jsonw_t writer;
    agx_jsonw_init(&writer, buf, cap);
    agx_jsonw_raw(&writer, "{\"scans\":[");
    int emitted = 0;
    for (size_t i = start; i > 0; i--) {
        if (limit > 0 && emitted >= limit) {
            break;
        }
        const entry_t *entry = &s_entries[i - 1u];
        if (emitted != 0) {
            agx_jsonw_char(&writer, ',');
        }
        agx_jsonw_char(&writer, '{');
        agx_jsonw_key(&writer, "scan_id");
        agx_jsonw_string(&writer, entry->id);
        agx_jsonw_raw(&writer, ",\"sequence\":");
        agx_jsonw_uint(&writer, entry->sequence);
        agx_jsonw_raw(&writer, ",\"state\":\"complete\",\"created_at_monotonic_ms\":");
        agx_jsonw_uint(&writer, entry->created_ms);
        agx_jsonw_raw(&writer, ",\"qc_passed\":");
        agx_jsonw_bool(&writer, entry->qc_passed);
        agx_jsonw_char(&writer, '}');
        emitted++;
    }
    agx_jsonw_raw(&writer, "],\"count\":");
    agx_jsonw_uint(&writer, (uint64_t)s_count);
    agx_jsonw_char(&writer, '}');
    if (!agx_jsonw_finish(&writer)) {
        return ESP_ERR_INVALID_SIZE;
    }
    *out_len = writer.len;
    return ESP_OK;
}

uint32_t agx_storage_count(void)
{
    return (uint32_t)s_count;
}
