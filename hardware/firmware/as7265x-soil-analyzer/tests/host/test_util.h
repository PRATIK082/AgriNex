/* SPDX-License-Identifier: Apache-2.0 */
#ifndef AGX_TEST_UTIL_H
#define AGX_TEST_UTIL_H

#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

extern int g_test_failures;

#define CHECK(cond)                                                          \
    do {                                                                     \
        if (!(cond)) {                                                       \
            fprintf(stderr, "FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond); \
            g_test_failures++;                                               \
        }                                                                    \
    } while (0)

#define CHECK_EQ_INT(actual, expected)                                       \
    do {                                                                     \
        long long a_ = (long long)(actual);                                  \
        long long e_ = (long long)(expected);                                \
        if (a_ != e_) {                                                      \
            fprintf(stderr, "FAIL %s:%d: %s == %s (%lld != %lld)\n",        \
                    __FILE__, __LINE__, #actual, #expected, a_, e_);         \
            g_test_failures++;                                               \
        }                                                                    \
    } while (0)

#define CHECK_NEAR(actual, expected, tolerance)                              \
    do {                                                                     \
        double a_ = (double)(actual);                                        \
        double e_ = (double)(expected);                                      \
        double t_ = (double)(tolerance);                                     \
        if (!(a_ >= e_ - t_ && a_ <= e_ + t_)) {                             \
            fprintf(stderr, "FAIL %s:%d: %s %.9f != %.9f +/- %.9f\n",       \
                    __FILE__, __LINE__, #actual, a_, e_, t_);                \
            g_test_failures++;                                               \
        }                                                                    \
    } while (0)

#define CHECK_STR_EQ(actual, expected)                                       \
    do {                                                                     \
        const char *a_ = (actual);                                           \
        const char *e_ = (expected);                                         \
        if (a_ == NULL || e_ == NULL || strcmp(a_, e_) != 0) {               \
            fprintf(stderr, "FAIL %s:%d: %s == %s (\"%s\" != \"%s\")\n",    \
                    __FILE__, __LINE__, #actual, #expected,                  \
                    a_ ? a_ : "(null)", e_ ? e_ : "(null)");                 \
            g_test_failures++;                                               \
        }                                                                    \
    } while (0)

#define CHECK_STR_CONTAINS(haystack, needle)                                 \
    do {                                                                     \
        const char *h_ = (haystack);                                         \
        const char *n_ = (needle);                                           \
        if (h_ == NULL || n_ == NULL || strstr(h_, n_) == NULL) {            \
            fprintf(stderr, "FAIL %s:%d: missing substring %s\n",            \
                    __FILE__, __LINE__, n_ ? n_ : "(null)");                 \
            g_test_failures++;                                               \
        }                                                                    \
    } while (0)

/* Helpers implemented in test_main.c. */
size_t test_hex_decode(const char *hex, uint8_t *out, size_t cap);
int test_count_occurrences(const char *haystack, const char *needle);
/* Returns length or -1. */
long test_read_file(const char *path, char *out, size_t cap);

void test_frames(void);
void test_spectral(void);
void test_qc(void);
void test_state(void);
void test_json(void);
void test_sha(void);
void test_as7265x(void);

#endif /* AGX_TEST_UTIL_H */
