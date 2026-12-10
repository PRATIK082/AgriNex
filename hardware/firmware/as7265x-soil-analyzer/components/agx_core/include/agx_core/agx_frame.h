/* SPDX-License-Identifier: Apache-2.0 */
#ifndef AGX_FRAME_H
#define AGX_FRAME_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define AGX_FRAME_HEADER_SIZE 16u
#define AGX_FRAME_CRC_SIZE 4u
#define AGX_FRAME_OVERHEAD (AGX_FRAME_HEADER_SIZE + AGX_FRAME_CRC_SIZE)
#define AGX_FRAME_MAX_PAYLOAD (1024u * 1024u)
#define AGX_FRAME_VERSION 1u

#define AGX_MSG_HELLO 0x01u
#define AGX_MSG_DEVICE_INFO 0x02u
#define AGX_MSG_STATUS 0x03u
#define AGX_MSG_SCAN_START 0x10u
#define AGX_MSG_SCAN_PROGRESS 0x11u
#define AGX_MSG_SCAN_COMPLETE 0x12u
#define AGX_MSG_SCAN_ABORT 0x13u
#define AGX_MSG_REFERENCE_CAPTURE 0x20u
#define AGX_MSG_HEARTBEAT 0x7Eu
#define AGX_MSG_ERROR 0x7Fu

typedef enum {
    AGX_FRAME_RESULT_OK = 0,
    AGX_FRAME_RESULT_SHORT,
    AGX_FRAME_RESULT_MAGIC,
    AGX_FRAME_RESULT_VERSION,
    AGX_FRAME_RESULT_FLAGS,
    AGX_FRAME_RESULT_LENGTH,
    AGX_FRAME_RESULT_CRC,
    AGX_FRAME_RESULT_PAYLOAD,
    AGX_FRAME_RESULT_NO_SPACE
} agx_frame_result_t;

const char *agx_frame_result_str(agx_frame_result_t result);
bool agx_frame_msg_type_known(uint8_t msg_type);

typedef struct {
    uint8_t version;
    uint8_t msg_type;
    uint16_t flags;
    uint32_t sequence;
    uint32_t payload_len;
    const uint8_t *payload; /* borrowed from the input buffer */
} agx_frame_view_t;

/*
 * Decode exactly one complete frame. The input length must match the frame
 * length (header + payload + CRC), as in protocol/frames.py.
 */
agx_frame_result_t agx_frame_decode(const uint8_t *data, size_t len,
                                    agx_frame_view_t *out);

/* Returns 0 on failure and sets *result. flags bit 0 (CBOR) is rejected. */
size_t agx_frame_encode(uint8_t msg_type, uint32_t sequence, uint16_t flags,
                        const void *payload, size_t payload_len, uint8_t *out,
                        size_t cap, agx_frame_result_t *result);

size_t agx_frame_encoded_size(size_t payload_len);

/*
 * Resynchronising stream decoder. The caller owns the buffer. Feed arbitrary
 * bytes; next() extracts one frame at a time and copies its payload to the
 * caller buffer. Garbage is skipped until the AGX1 magic is found; frames with
 * bad CRC/version/flags are dropped one byte at a time so a following valid
 * frame is still recovered. Counters are exposed for diagnostics.
 */
typedef struct {
    uint8_t *buf;
    size_t cap;
    size_t len;
    uint32_t frames_decoded;
    uint32_t crc_errors;
    uint32_t resync_bytes;
    uint32_t dropped_frames;
    uint32_t oversized_frames;
} agx_frame_stream_t;

typedef enum {
    AGX_STREAM_RESULT_FRAME = 0,
    AGX_STREAM_RESULT_NEED_MORE,
    AGX_STREAM_RESULT_PAYLOAD_TOO_SMALL,
    AGX_STREAM_RESULT_BUFFER_TOO_SMALL
} agx_stream_result_t;

void agx_frame_stream_init(agx_frame_stream_t *stream, uint8_t *buf, size_t cap);
/* Returns false if the bytes do not fit; the stream is left unchanged. */
bool agx_frame_stream_feed(agx_frame_stream_t *stream, const void *data, size_t len);
agx_stream_result_t agx_frame_stream_next(agx_frame_stream_t *stream,
                                          agx_frame_view_t *frame,
                                          uint8_t *payload_out,
                                          size_t payload_cap);

#ifdef __cplusplus
}
#endif

#endif /* AGX_FRAME_H */
