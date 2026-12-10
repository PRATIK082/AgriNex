/* SPDX-License-Identifier: Apache-2.0 */
#include "test_util.h"

#include "agx_core/agx_crc32.h"
#include "agx_core/agx_sha256.h"

#include <string.h>

void test_sha(void)
{
    char hex[AGX_SHA256_HEX_SIZE];
    uint8_t digest[AGX_SHA256_DIGEST_SIZE];
    agx_sha256_ctx_t ctx;

    agx_sha256_hex("", 0, hex);
    CHECK_STR_EQ(hex, "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");

    agx_sha256_hex("abc", 3, hex);
    CHECK_STR_EQ(hex, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");

    agx_sha256_hex("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq", 56, hex);
    CHECK_STR_EQ(hex, "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1");

    /* Streaming in deliberately awkward chunks must match one-shot. */
    agx_sha256_init(&ctx);
    agx_sha256_update(&ctx, "abcdbcdecdefdefgefghfghi", 24);
    agx_sha256_update(&ctx, "ghijhijkijkljklmklmnlmnomnopnopq", 32);
    agx_sha256_final(&ctx, digest);
    agx_sha256_hex("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq", 56, hex);
    for (size_t i = 0; i < AGX_SHA256_DIGEST_SIZE; ++i) {
        char byte_hex[3];
        snprintf(byte_hex, sizeof(byte_hex), "%02x", digest[i]);
        CHECK(memcmp(hex + i * 2, byte_hex, 2) == 0);
    }

    CHECK_EQ_INT(agx_crc32("123456789", 9), 0xCBF43926u);
}
