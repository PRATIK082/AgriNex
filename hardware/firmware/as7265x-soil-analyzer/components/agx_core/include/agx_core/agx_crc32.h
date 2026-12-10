/* SPDX-License-Identifier: Apache-2.0 */
#ifndef AGX_CRC32_H
#define AGX_CRC32_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/*
 * CRC-32/ISO-HDLC (the zlib.crc32 / IEEE 802.3 variant):
 *   poly reflected 0xEDB88320, init 0xFFFFFFFF, final xor 0xFFFFFFFF.
 * Check value for "123456789" is 0xCBF43926.
 */
uint32_t agx_crc32(const void *data, size_t len);
uint32_t agx_crc32_update(uint32_t crc, const void *data, size_t len);

#ifdef __cplusplus
}
#endif

#endif /* AGX_CRC32_H */
