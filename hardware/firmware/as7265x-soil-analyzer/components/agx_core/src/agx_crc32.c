/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_core/agx_crc32.h"

uint32_t agx_crc32_update(uint32_t crc, const void *data, size_t len)
{
    const uint8_t *p = (const uint8_t *)data;

    if (p == NULL && len != 0u) {
        return crc;
    }

    while (len-- > 0u) {
        crc ^= (uint32_t)(*p++);
        for (unsigned bit = 0; bit < 8u; ++bit) {
            uint32_t mask = (uint32_t)0u - (crc & 1u);
            crc = (crc >> 1) ^ (0xEDB88320u & mask);
        }
    }
    return crc;
}

uint32_t agx_crc32(const void *data, size_t len)
{
    return agx_crc32_update(0xFFFFFFFFu, data, len) ^ 0xFFFFFFFFu;
}
