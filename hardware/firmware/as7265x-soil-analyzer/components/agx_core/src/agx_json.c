/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_core/agx_json.h"

#include <math.h>
#include <stdio.h>
#include <string.h>

static void jsonw_append(agx_jsonw_t *w, const char *s, size_t n)
{
    if (w == NULL || w->failed) {
        return;
    }
    if (s == NULL || w->cap == 0u || w->len + n >= w->cap) {
        w->failed = true;
        return;
    }
    memcpy(w->buf + w->len, s, n);
    w->len += n;
}

void agx_jsonw_init(agx_jsonw_t *w, char *buf, size_t cap)
{
    if (w == NULL) {
        return;
    }
    w->buf = buf;
    w->cap = cap;
    w->len = 0;
    w->failed = (buf == NULL || cap == 0u);
    if (!w->failed) {
        buf[0] = '\0';
    }
}

bool agx_jsonw_ok(const agx_jsonw_t *w)
{
    return w != NULL && !w->failed;
}

bool agx_jsonw_finish(agx_jsonw_t *w)
{
    if (w == NULL || w->failed || w->buf == NULL || w->len >= w->cap) {
        if (w != NULL) {
            w->failed = true;
        }
        return false;
    }
    w->buf[w->len] = '\0';
    return true;
}

void agx_jsonw_raw(agx_jsonw_t *w, const char *raw)
{
    if (raw == NULL) {
        if (w != NULL) {
            w->failed = true;
        }
        return;
    }
    jsonw_append(w, raw, strlen(raw));
}

void agx_jsonw_char(agx_jsonw_t *w, char c)
{
    jsonw_append(w, &c, 1u);
}

bool agx_json_escape(const char *src, char *dst, size_t cap)
{
    static const char hex[] = "0123456789abcdef";
    size_t out = 0;

    if (dst == NULL || cap == 0u) {
        return false;
    }
    dst[0] = '\0';
    if (src == NULL) {
        return false;
    }

    for (const unsigned char *p = (const unsigned char *)src; *p != 0u; ++p) {
        const char *rep = NULL;
        char unicode[7];
        size_t n;

        switch (*p) {
        case '"': rep = "\\\""; break;
        case '\\': rep = "\\\\"; break;
        case '\b': rep = "\\b"; break;
        case '\f': rep = "\\f"; break;
        case '\n': rep = "\\n"; break;
        case '\r': rep = "\\r"; break;
        case '\t': rep = "\\t"; break;
        default:
            if (*p < 0x20u) {
                unicode[0] = '\\';
                unicode[1] = 'u';
                unicode[2] = '0';
                unicode[3] = '0';
                unicode[4] = hex[*p >> 4];
                unicode[5] = hex[*p & 0x0Fu];
                unicode[6] = '\0';
                rep = unicode;
            }
            break;
        }

        n = (rep != NULL) ? strlen(rep) : 1u;
        if (out + n >= cap) {
            dst[cap - 1u] = '\0';
            return false;
        }
        if (rep != NULL) {
            memcpy(dst + out, rep, n);
        } else {
            dst[out] = (char)*p;
        }
        out += n;
    }
    dst[out] = '\0';
    return true;
}

void agx_jsonw_string(agx_jsonw_t *w, const char *s)
{
    char escaped[512];

    if (w == NULL || w->failed) {
        return;
    }
    if (s == NULL) {
        w->failed = true;
        return;
    }
    if (!agx_json_escape(s, escaped, sizeof(escaped))) {
        w->failed = true;
        return;
    }
    jsonw_append(w, "\"", 1u);
    jsonw_append(w, escaped, strlen(escaped));
    jsonw_append(w, "\"", 1u);
}

void agx_jsonw_key(agx_jsonw_t *w, const char *key)
{
    agx_jsonw_string(w, key);
    agx_jsonw_char(w, ':');
}

void agx_json_format_double(double value, unsigned decimals, char out[32])
{
    int written;

    if (out == NULL) {
        return;
    }
    if (!isfinite(value)) {
        strcpy(out, "null");
        return;
    }
    if (decimals > 9u) {
        decimals = 9u;
    }
    written = snprintf(out, 32, "%.*f", (int)decimals, value);
    if (written < 0 || written >= 32) {
        strcpy(out, "null");
        return;
    }
    if (strchr(out, '.') != NULL) {
        char *end = out + strlen(out);
        while (end > out && end[-1] == '0') {
            *--end = '\0';
        }
        if (end > out && end[-1] == '.') {
            *--end = '\0';
        }
    }
    if (strcmp(out, "-0") == 0) {
        strcpy(out, "0");
    }
}

void agx_jsonw_int(agx_jsonw_t *w, int64_t value)
{
    char tmp[32];
    int n = snprintf(tmp, sizeof(tmp), "%lld", (long long)value);
    if (n < 0) {
        if (w != NULL) {
            w->failed = true;
        }
        return;
    }
    jsonw_append(w, tmp, (size_t)n);
}

void agx_jsonw_uint(agx_jsonw_t *w, uint64_t value)
{
    char tmp[32];
    int n = snprintf(tmp, sizeof(tmp), "%llu", (unsigned long long)value);
    if (n < 0) {
        if (w != NULL) {
            w->failed = true;
        }
        return;
    }
    jsonw_append(w, tmp, (size_t)n);
}

void agx_jsonw_double(agx_jsonw_t *w, double value, unsigned decimals)
{
    char tmp[32];
    agx_json_format_double(value, decimals, tmp);
    agx_jsonw_raw(w, tmp);
}

void agx_jsonw_bool(agx_jsonw_t *w, bool value)
{
    agx_jsonw_raw(w, value ? "true" : "false");
}

void agx_jsonw_null(agx_jsonw_t *w)
{
    agx_jsonw_raw(w, "null");
}

void agx_json_doc_init(agx_json_doc_t *doc, char *arena, size_t arena_cap)
{
    if (doc == NULL) {
        return;
    }
    doc->arena = arena;
    doc->arena_cap = arena_cap;
    doc->arena_used = 0;
    doc->count = 0;
    doc->failed = (arena == NULL || arena_cap == 0u);
}

static bool doc_find(const agx_json_doc_t *doc, const char *key)
{
    for (size_t i = 0; i < doc->count; ++i) {
        if (strcmp(doc->fields[i].key, key) == 0) {
            return true;
        }
    }
    return false;
}

static bool doc_store(agx_json_doc_t *doc, const char *key, const char *value)
{
    size_t n;

    if (doc == NULL || doc->failed || key == NULL || value == NULL) {
        if (doc != NULL) {
            doc->failed = true;
        }
        return false;
    }
    if (doc->count >= AGX_JSON_DOC_MAX_FIELDS || doc_find(doc, key)) {
        doc->failed = true;
        return false;
    }
    n = strlen(value) + 1u;
    if (doc->arena_used + n > doc->arena_cap) {
        doc->failed = true;
        return false;
    }
    memcpy(doc->arena + doc->arena_used, value, n);
    doc->fields[doc->count].key = key;
    doc->fields[doc->count].value = doc->arena + doc->arena_used;
    doc->count++;
    doc->arena_used += n;
    return true;
}

bool agx_json_doc_add_raw(agx_json_doc_t *doc, const char *key, const char *raw_json)
{
    if (raw_json == NULL || raw_json[0] == '\0') {
        if (doc != NULL) {
            doc->failed = true;
        }
        return false;
    }
    return doc_store(doc, key, raw_json);
}

bool agx_json_doc_add_string(agx_json_doc_t *doc, const char *key, const char *value)
{
    size_t start;
    agx_jsonw_t w;

    if (doc == NULL || doc->failed || key == NULL || value == NULL) {
        if (doc != NULL) {
            doc->failed = true;
        }
        return false;
    }
    if (doc->count >= AGX_JSON_DOC_MAX_FIELDS || doc_find(doc, key)) {
        doc->failed = true;
        return false;
    }
    start = doc->arena_used;
    agx_jsonw_init(&w, doc->arena + start, doc->arena_cap - start);
    agx_jsonw_string(&w, value);
    if (!agx_jsonw_finish(&w)) {
        doc->failed = true;
        return false;
    }
    doc->fields[doc->count].key = key;
    doc->fields[doc->count].value = doc->arena + start;
    doc->count++;
    doc->arena_used = start + w.len + 1u;
    return true;
}

bool agx_json_doc_add_int(agx_json_doc_t *doc, const char *key, int64_t value)
{
    char tmp[32];
    int n = snprintf(tmp, sizeof(tmp), "%lld", (long long)value);
    if (n < 0) {
        if (doc != NULL) {
            doc->failed = true;
        }
        return false;
    }
    return doc_store(doc, key, tmp);
}

bool agx_json_doc_add_uint(agx_json_doc_t *doc, const char *key, uint64_t value)
{
    char tmp[32];
    int n = snprintf(tmp, sizeof(tmp), "%llu", (unsigned long long)value);
    if (n < 0) {
        if (doc != NULL) {
            doc->failed = true;
        }
        return false;
    }
    return doc_store(doc, key, tmp);
}

bool agx_json_doc_add_double(agx_json_doc_t *doc, const char *key, double value,
                             unsigned decimals)
{
    char tmp[32];
    agx_json_format_double(value, decimals, tmp);
    return doc_store(doc, key, tmp);
}

bool agx_json_doc_add_bool(agx_json_doc_t *doc, const char *key, bool value)
{
    return doc_store(doc, key, value ? "true" : "false");
}

bool agx_json_doc_add_null(agx_json_doc_t *doc, const char *key)
{
    return doc_store(doc, key, "null");
}

size_t agx_json_doc_emit(const agx_json_doc_t *doc, char *out, size_t cap)
{
    size_t order[AGX_JSON_DOC_MAX_FIELDS];
    agx_jsonw_t w;
    size_t i;

    if (doc == NULL || doc->failed || doc->count > AGX_JSON_DOC_MAX_FIELDS) {
        return 0;
    }
    for (i = 0; i < doc->count; ++i) {
        order[i] = i;
    }
    /* Insertion sort: documents have at most 24 fields. */
    for (i = 1; i < doc->count; ++i) {
        size_t current = order[i];
        size_t j = i;
        while (j > 0 && strcmp(doc->fields[order[j - 1u]].key,
                               doc->fields[current].key) > 0) {
            order[j] = order[j - 1u];
            --j;
        }
        order[j] = current;
    }

    agx_jsonw_init(&w, out, cap);
    agx_jsonw_char(&w, '{');
    for (i = 0; i < doc->count; ++i) {
        const size_t idx = order[i];
        if (i != 0u) {
            agx_jsonw_char(&w, ',');
        }
        agx_jsonw_key(&w, doc->fields[idx].key);
        agx_jsonw_raw(&w, doc->fields[idx].value);
    }
    agx_jsonw_char(&w, '}');
    if (!agx_jsonw_finish(&w)) {
        return 0;
    }
    return w.len;
}
