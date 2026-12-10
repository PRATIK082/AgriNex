/* SPDX-License-Identifier: Apache-2.0 */
#ifndef AGX_SHA256_H
#define AGX_SHA256_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define AGX_SHA256_DIGEST_SIZE 32
#define AGX_SHA256_HEX_SIZE 65

typedef struct {
    uint32_t state[8];
    uint64_t bit_count;
    uint8_t block[64];
    size_t block_len;
} agx_sha256_ctx_t;

void agx_sha256_init(agx_sha256_ctx_t *ctx);
void agx_sha256_update(agx_sha256_ctx_t *ctx, const void *data, size_t len);
void agx_sha256_final(agx_sha256_ctx_t *ctx, uint8_t digest[AGX_SHA256_DIGEST_SIZE]);

/* Convenience helpers. The hex buffer is always NUL terminated. */
void agx_sha256(const void *data, size_t len, uint8_t digest[AGX_SHA256_DIGEST_SIZE]);
void agx_sha256_hex(const void *data, size_t len, char hex[AGX_SHA256_HEX_SIZE]);

#ifdef __cplusplus
}
#endif

#endif /* AGX_SHA256_H */
