/* SPDX-License-Identifier: Apache-2.0 */
#include "test_util.h"

#include <ctype.h>
#include <stdlib.h>
#include <string.h>

int g_test_failures = 0;

static int hex_nibble(char c)
{
    if (c >= '0' && c <= '9') {
        return c - '0';
    }
    if (c >= 'a' && c <= 'f') {
        return c - 'a' + 10;
    }
    if (c >= 'A' && c <= 'F') {
        return c - 'A' + 10;
    }
    return -1;
}

size_t test_hex_decode(const char *hex, uint8_t *out, size_t cap)
{
    size_t written = 0;

    if (hex == NULL || out == NULL) {
        return 0;
    }
    while (*hex != '\0') {
        int hi, lo;
        while (*hex != '\0' && isspace((unsigned char)*hex)) {
            hex++;
        }
        if (*hex == '\0') {
            break;
        }
        hi = hex_nibble(hex[0]);
        lo = (hex[1] != '\0') ? hex_nibble(hex[1]) : -1;
        if (hi < 0 || lo < 0 || written >= cap) {
            return 0;
        }
        out[written++] = (uint8_t)((hi << 4) | lo);
        hex += 2;
    }
    return written;
}

int test_count_occurrences(const char *haystack, const char *needle)
{
    int count = 0;
    size_t n;

    if (haystack == NULL || needle == NULL || needle[0] == '\0') {
        return 0;
    }
    n = strlen(needle);
    while ((haystack = strstr(haystack, needle)) != NULL) {
        count++;
        haystack += n;
    }
    return count;
}

long test_read_file(const char *path, char *out, size_t cap)
{
    FILE *f;
    size_t n;

    if (path == NULL || out == NULL || cap == 0u) {
        return -1;
    }
    f = fopen(path, "rb");
    if (f == NULL) {
        return -1;
    }
    n = fread(out, 1, cap - 1u, f);
    if (ferror(f)) {
        fclose(f);
        return -1;
    }
    out[n] = '\0';
    fclose(f);
    return (long)n;
}

int main(void)
{
    test_frames();
    test_spectral();
    test_qc();
    test_state();
    test_json();
    test_sha();
    test_as7265x();

    if (g_test_failures != 0) {
        fprintf(stderr, "\n%d host test check(s) FAILED\n", g_test_failures);
        return 1;
    }
    printf("All AgriNex agx_core host tests passed.\n");
    return 0;
}
