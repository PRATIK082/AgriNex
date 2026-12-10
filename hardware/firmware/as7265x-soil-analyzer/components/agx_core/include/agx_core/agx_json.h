/* SPDX-License-Identifier: Apache-2.0 */
#ifndef AGX_JSON_H
#define AGX_JSON_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/*
 * Small deterministic JSON writer. No dynamic allocation, no locale-dependent
 * number formatting and no implicit precision changes: callers choose the
 * number of decimals. NaN and infinities are written as null, never as a
 * plausible-looking number.
 */
typedef struct {
    char *buf;
    size_t cap; /* capacity including the trailing NUL */
    size_t len;
    bool failed;
} agx_jsonw_t;

void agx_jsonw_init(agx_jsonw_t *w, char *buf, size_t cap);
bool agx_jsonw_ok(const agx_jsonw_t *w);
bool agx_jsonw_finish(agx_jsonw_t *w);

void agx_jsonw_raw(agx_jsonw_t *w, const char *raw);
void agx_jsonw_char(agx_jsonw_t *w, char c);
void agx_jsonw_string(agx_jsonw_t *w, const char *s);
void agx_jsonw_key(agx_jsonw_t *w, const char *key); /* writes "key": */
void agx_jsonw_int(agx_jsonw_t *w, int64_t value);
void agx_jsonw_uint(agx_jsonw_t *w, uint64_t value);
void agx_jsonw_double(agx_jsonw_t *w, double value, unsigned decimals);
void agx_jsonw_bool(agx_jsonw_t *w, bool value);
void agx_jsonw_null(agx_jsonw_t *w);

/* Escape a JSON string body (without surrounding quotes). Returns false when
 * the destination is too small; the destination is always NUL terminated. */
bool agx_json_escape(const char *src, char *dst, size_t cap);

/* Number formatting used by the scan/reference writers. The buffer must hold
 * at least 32 bytes. Non-finite values produce "null". */
void agx_json_format_double(double value, unsigned decimals, char out[32]);

#define AGX_JSON_DOC_MAX_FIELDS 24

/*
 * Canonical JSON object builder for AGX1 frame payloads. Keys are emitted in
 * ascending byte order, as required by protocol/binary/AGX1.md, independent of
 * the order in which they were added. Values are copied into a caller-supplied
 * arena; keys must remain valid for the lifetime of the document (string
 * literals are expected). Duplicate keys are rejected.
 */
typedef struct {
    char *arena;
    size_t arena_cap;
    size_t arena_used;
    struct {
        const char *key;
        const char *value;
    } fields[AGX_JSON_DOC_MAX_FIELDS];
    size_t count;
    bool failed;
} agx_json_doc_t;

void agx_json_doc_init(agx_json_doc_t *doc, char *arena, size_t arena_cap);
bool agx_json_doc_add_raw(agx_json_doc_t *doc, const char *key, const char *raw_json);
bool agx_json_doc_add_string(agx_json_doc_t *doc, const char *key, const char *value);
bool agx_json_doc_add_int(agx_json_doc_t *doc, const char *key, int64_t value);
bool agx_json_doc_add_uint(agx_json_doc_t *doc, const char *key, uint64_t value);
bool agx_json_doc_add_double(agx_json_doc_t *doc, const char *key, double value,
                             unsigned decimals);
bool agx_json_doc_add_bool(agx_json_doc_t *doc, const char *key, bool value);
bool agx_json_doc_add_null(agx_json_doc_t *doc, const char *key);
/* Returns bytes written excluding the NUL, or 0 on failure. */
size_t agx_json_doc_emit(const agx_json_doc_t *doc, char *out, size_t cap);

#ifdef __cplusplus
}
#endif

#endif /* AGX_JSON_H */
