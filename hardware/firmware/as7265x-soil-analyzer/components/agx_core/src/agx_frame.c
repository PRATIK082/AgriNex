/* SPDX-License-Identifier: Apache-2.0 */
#include "agx_core/agx_frame.h"

#include "agx_core/agx_crc32.h"

#include <string.h>

static const uint8_t agx_magic[4] = {'A', 'G', 'X', '1'};

static uint16_t read_be16(const uint8_t *p)
{
    return (uint16_t)(((uint16_t)p[0] << 8) | (uint16_t)p[1]);
}

static uint32_t read_be32(const uint8_t *p)
{
    return ((uint32_t)p[0] << 24) | ((uint32_t)p[1] << 16) |
           ((uint32_t)p[2] << 8) | (uint32_t)p[3];
}

static void write_be32(uint8_t *p, uint32_t value)
{
    p[0] = (uint8_t)(value >> 24);
    p[1] = (uint8_t)(value >> 16);
    p[2] = (uint8_t)(value >> 8);
    p[3] = (uint8_t)value;
}

const char *agx_frame_result_str(agx_frame_result_t result)
{
    switch (result) {
    case AGX_FRAME_RESULT_OK: return "OK";
    case AGX_FRAME_RESULT_SHORT: return "SHORT";
    case AGX_FRAME_RESULT_MAGIC: return "MAGIC";
    case AGX_FRAME_RESULT_VERSION: return "VERSION";
    case AGX_FRAME_RESULT_FLAGS: return "FLAGS";
    case AGX_FRAME_RESULT_LENGTH: return "LENGTH";
    case AGX_FRAME_RESULT_CRC: return "CRC";
    case AGX_FRAME_RESULT_PAYLOAD: return "PAYLOAD";
    case AGX_FRAME_RESULT_NO_SPACE: return "NO_SPACE";
    default: return "UNKNOWN";
    }
}

bool agx_frame_msg_type_known(uint8_t msg_type)
{
    switch (msg_type) {
    case AGX_MSG_HELLO:
    case AGX_MSG_DEVICE_INFO:
    case AGX_MSG_STATUS:
    case AGX_MSG_SCAN_START:
    case AGX_MSG_SCAN_PROGRESS:
    case AGX_MSG_SCAN_COMPLETE:
    case AGX_MSG_SCAN_ABORT:
    case AGX_MSG_REFERENCE_CAPTURE:
    case AGX_MSG_HEARTBEAT:
    case AGX_MSG_ERROR:
        return true;
    default:
        return false;
    }
}

size_t agx_frame_encoded_size(size_t payload_len)
{
    if (payload_len > AGX_FRAME_MAX_PAYLOAD) {
        return 0;
    }
    return AGX_FRAME_OVERHEAD + payload_len;
}

agx_frame_result_t agx_frame_decode(const uint8_t *data, size_t len,
                                    agx_frame_view_t *out)
{
    uint8_t version;
    uint8_t msg_type;
    uint16_t flags;
    uint32_t sequence;
    uint32_t payload_len;
    uint32_t expected_crc, actual_crc;
    size_t total;

    if (data == NULL || out == NULL) {
        return AGX_FRAME_RESULT_SHORT;
    }
    if (len < AGX_FRAME_OVERHEAD) {
        return AGX_FRAME_RESULT_SHORT;
    }
    if (memcmp(data, agx_magic, sizeof(agx_magic)) != 0) {
        return AGX_FRAME_RESULT_MAGIC;
    }
    version = data[4];
    msg_type = data[5];
    flags = read_be16(data + 6);
    sequence = read_be32(data + 8);
    payload_len = read_be32(data + 12);

    if (version != AGX_FRAME_VERSION) {
        return AGX_FRAME_RESULT_VERSION;
    }
    if ((flags & 0x0001u) != 0u) {
        return AGX_FRAME_RESULT_FLAGS;
    }
    if (payload_len > AGX_FRAME_MAX_PAYLOAD) {
        return AGX_FRAME_RESULT_LENGTH;
    }
    total = AGX_FRAME_OVERHEAD + payload_len;
    if (len != total) {
        return AGX_FRAME_RESULT_LENGTH;
    }
    expected_crc = read_be32(data + AGX_FRAME_HEADER_SIZE + payload_len);
    actual_crc = agx_crc32(data, AGX_FRAME_HEADER_SIZE + payload_len);
    if (expected_crc != actual_crc) {
        return AGX_FRAME_RESULT_CRC;
    }
    if (payload_len < 2u || data[AGX_FRAME_HEADER_SIZE] != '{') {
        return AGX_FRAME_RESULT_PAYLOAD;
    }

    out->version = version;
    out->msg_type = msg_type;
    out->flags = flags;
    out->sequence = sequence;
    out->payload_len = payload_len;
    out->payload = data + AGX_FRAME_HEADER_SIZE;
    return AGX_FRAME_RESULT_OK;
}

size_t agx_frame_encode(uint8_t msg_type, uint32_t sequence, uint16_t flags,
                        const void *payload, size_t payload_len, uint8_t *out,
                        size_t cap, agx_frame_result_t *result)
{
    const uint8_t *body = (const uint8_t *)payload;
    size_t total;
    uint32_t crc;

    if (result != NULL) {
        *result = AGX_FRAME_RESULT_OK;
    }
    if (flags & 0x0001u) {
        if (result != NULL) {
            *result = AGX_FRAME_RESULT_FLAGS;
        }
        return 0;
    }
    if (payload_len > AGX_FRAME_MAX_PAYLOAD) {
        if (result != NULL) {
            *result = AGX_FRAME_RESULT_LENGTH;
        }
        return 0;
    }
    if (body == NULL || payload_len < 2u || body[0] != '{') {
        if (result != NULL) {
            *result = AGX_FRAME_RESULT_PAYLOAD;
        }
        return 0;
    }
    total = AGX_FRAME_OVERHEAD + payload_len;
    if (out == NULL || cap < total) {
        if (result != NULL) {
            *result = AGX_FRAME_RESULT_NO_SPACE;
        }
        return 0;
    }

    memcpy(out, agx_magic, sizeof(agx_magic));
    out[4] = AGX_FRAME_VERSION;
    out[5] = msg_type;
    out[6] = (uint8_t)(flags >> 8);
    out[7] = (uint8_t)flags;
    write_be32(out + 8, sequence);
    write_be32(out + 12, (uint32_t)payload_len);
    memcpy(out + AGX_FRAME_HEADER_SIZE, body, payload_len);
    crc = agx_crc32(out, AGX_FRAME_HEADER_SIZE + payload_len);
    write_be32(out + AGX_FRAME_HEADER_SIZE + payload_len, crc);
    return total;
}

void agx_frame_stream_init(agx_frame_stream_t *stream, uint8_t *buf, size_t cap)
{
    if (stream == NULL) {
        return;
    }
    stream->buf = buf;
    stream->cap = cap;
    stream->len = 0;
    stream->frames_decoded = 0;
    stream->crc_errors = 0;
    stream->resync_bytes = 0;
    stream->dropped_frames = 0;
    stream->oversized_frames = 0;
}

bool agx_frame_stream_feed(agx_frame_stream_t *stream, const void *data, size_t len)
{
    if (stream == NULL || (data == NULL && len != 0u)) {
        return false;
    }
    if (len > stream->cap - stream->len) {
        return false;
    }
    if (len != 0u) {
        memcpy(stream->buf + stream->len, data, len);
        stream->len += len;
    }
    return true;
}

static void stream_drop(agx_frame_stream_t *stream, size_t count)
{
    if (count > stream->len) {
        count = stream->len;
    }
    if (count < stream->len) {
        memmove(stream->buf, stream->buf + count, stream->len - count);
    }
    stream->len -= count;
}

static size_t stream_find_magic(const agx_frame_stream_t *stream)
{
    if (stream->len < 4u) {
        return (size_t)-1;
    }
    for (size_t i = 0; i + 4u <= stream->len; ++i) {
        if (memcmp(stream->buf + i, agx_magic, 4u) == 0) {
            return i;
        }
    }
    return (size_t)-1;
}

agx_stream_result_t agx_frame_stream_next(agx_frame_stream_t *stream,
                                          agx_frame_view_t *frame,
                                          uint8_t *payload_out,
                                          size_t payload_cap)
{
    if (stream == NULL || frame == NULL) {
        return AGX_STREAM_RESULT_BUFFER_TOO_SMALL;
    }
    if (stream->cap < AGX_FRAME_OVERHEAD || stream->buf == NULL) {
        return AGX_STREAM_RESULT_BUFFER_TOO_SMALL;
    }

    for (;;) {
        size_t magic_at;
        uint32_t payload_len;
        size_t total;

        magic_at = stream_find_magic(stream);
        if (magic_at == (size_t)-1) {
            if (stream->len > 3u) {
                size_t drop = stream->len - 3u;
                stream->resync_bytes += (uint32_t)drop;
                stream_drop(stream, drop);
            }
            return AGX_STREAM_RESULT_NEED_MORE;
        }
        if (magic_at > 0u) {
            stream->resync_bytes += (uint32_t)magic_at;
            stream_drop(stream, magic_at);
        }
        if (stream->len < AGX_FRAME_OVERHEAD) {
            return AGX_STREAM_RESULT_NEED_MORE;
        }

        if (stream->buf[4] != AGX_FRAME_VERSION || (read_be16(stream->buf + 6) & 0x0001u) != 0u) {
            stream->resync_bytes++;
            stream_drop(stream, 1);
            continue;
        }
        payload_len = read_be32(stream->buf + 12);
        total = AGX_FRAME_OVERHEAD + payload_len;
        if (payload_len > AGX_FRAME_MAX_PAYLOAD || total > stream->cap) {
            stream->resync_bytes++;
            stream->oversized_frames++;
            stream_drop(stream, 1);
            continue;
        }
        if (stream->len < total) {
            return AGX_STREAM_RESULT_NEED_MORE;
        }
        if (read_be32(stream->buf + AGX_FRAME_HEADER_SIZE + payload_len) !=
            agx_crc32(stream->buf, AGX_FRAME_HEADER_SIZE + payload_len)) {
            stream->crc_errors++;
            stream_drop(stream, 1);
            continue;
        }
        if (payload_len < 2u || stream->buf[AGX_FRAME_HEADER_SIZE] != '{' ||
            payload_out == NULL || payload_cap < payload_len) {
            stream->dropped_frames++;
            stream_drop(stream, total);
            return AGX_STREAM_RESULT_PAYLOAD_TOO_SMALL;
        }

        frame->version = stream->buf[4];
        frame->msg_type = stream->buf[5];
        frame->flags = read_be16(stream->buf + 6);
        frame->sequence = read_be32(stream->buf + 8);
        frame->payload_len = payload_len;
        memcpy(payload_out, stream->buf + AGX_FRAME_HEADER_SIZE, payload_len);
        frame->payload = payload_out;
        stream->frames_decoded++;
        stream_drop(stream, total);
        return AGX_STREAM_RESULT_FRAME;
    }
}
