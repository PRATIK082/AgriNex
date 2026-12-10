/* SPDX-License-Identifier: Apache-2.0 */
#include "test_util.h"

#include "agx_core/agx_crc32.h"
#include "agx_core/agx_frame.h"
#include "agx_core/agx_json.h"

#include <stdio.h>
#include <string.h>

#ifndef AGX_FRAME_VECTOR_FILE
#error "AGX_FRAME_VECTOR_FILE must point at protocol/vectors/frame-hex.txt"
#endif

static void test_crc32(void)
{
    CHECK_EQ_INT(agx_crc32("123456789", 9), 0xCBF43926u);
    CHECK_EQ_INT(agx_crc32("", 0), 0u);
    CHECK_EQ_INT(agx_crc32("The quick brown fox jumps over the lazy dog", 43),
                 0x414FA339u);
}

static void test_published_vector(void)
{
    char hex[512];
    uint8_t packet[512];
    uint8_t reencoded[512];
    uint8_t copy[512];
    size_t packet_len;
    agx_frame_view_t frame;
    agx_frame_result_t result = AGX_FRAME_RESULT_OK;
    size_t encoded;
    char arena[256];
    char payload[256];
    agx_json_doc_t doc;

    CHECK(test_read_file(AGX_FRAME_VECTOR_FILE, hex, sizeof(hex)) > 0);
    packet_len = test_hex_decode(hex, packet, sizeof(packet));
    CHECK_EQ_INT(packet_len, 88);
    CHECK_EQ_INT(agx_frame_encoded_size(68), 88);

    CHECK_EQ_INT(agx_frame_decode(packet, packet_len, &frame), AGX_FRAME_RESULT_OK);
    CHECK_EQ_INT(frame.version, 1);
    CHECK_EQ_INT(frame.msg_type, AGX_MSG_SCAN_PROGRESS);
    CHECK_EQ_INT(frame.flags, 0);
    CHECK_EQ_INT(frame.sequence, 7);
    CHECK_EQ_INT(frame.payload_len, 68);
    memcpy(payload, frame.payload, frame.payload_len);
    payload[frame.payload_len] = '\0';
    CHECK_STR_EQ(payload,
                 "{\"progress\":50,\"scan_id\":\"scan-0001-996ad8602a\",\"state\":\"capturing\"}");

    encoded = agx_frame_encode(AGX_MSG_SCAN_PROGRESS, 7, 0, frame.payload,
                               frame.payload_len, reencoded, sizeof(reencoded), &result);
    CHECK_EQ_INT(result, AGX_FRAME_RESULT_OK);
    CHECK_EQ_INT(encoded, packet_len);
    CHECK(memcmp(reencoded, packet, packet_len) == 0);

    agx_json_doc_init(&doc, arena, sizeof(arena));
    CHECK(agx_json_doc_add_int(&doc, "progress", 50));
    CHECK(agx_json_doc_add_string(&doc, "scan_id", "scan-0001-996ad8602a"));
    CHECK(agx_json_doc_add_string(&doc, "state", "capturing"));
    CHECK_EQ_INT(agx_json_doc_emit(&doc, payload, sizeof(payload)), 68);
    CHECK_STR_EQ(payload,
                 "{\"progress\":50,\"scan_id\":\"scan-0001-996ad8602a\",\"state\":\"capturing\"}");

    memcpy(copy, packet, packet_len);
    copy[packet_len - 1u] ^= 0xFFu;
    CHECK_EQ_INT(agx_frame_decode(copy, packet_len, &frame), AGX_FRAME_RESULT_CRC);

    memcpy(copy, packet, packet_len);
    copy[5] = 0x7E;
    CHECK_EQ_INT(agx_frame_decode(copy, packet_len, &frame), AGX_FRAME_RESULT_CRC);

    memcpy(copy, packet, packet_len);
    copy[4] = 2;
    CHECK_EQ_INT(agx_frame_decode(copy, packet_len, &frame), AGX_FRAME_RESULT_VERSION);

    memcpy(copy, packet, packet_len);
    copy[7] = 1;
    copy[6] = 0;
    CHECK_EQ_INT(agx_frame_decode(copy, packet_len, &frame), AGX_FRAME_RESULT_FLAGS);

    memcpy(copy, packet, packet_len);
    copy[0] = 'X';
    CHECK_EQ_INT(agx_frame_decode(copy, packet_len, &frame), AGX_FRAME_RESULT_MAGIC);

    CHECK_EQ_INT(agx_frame_decode(packet, packet_len - 1u, &frame), AGX_FRAME_RESULT_LENGTH);
    CHECK_EQ_INT(agx_frame_decode(packet, 10, &frame), AGX_FRAME_RESULT_SHORT);
}

static void test_json_document(void)
{
    char arena[256];
    char out[256];
    agx_json_doc_t doc;

    agx_json_doc_init(&doc, arena, sizeof(arena));
    CHECK(agx_json_doc_add_raw(&doc, "b", "2"));
    CHECK(agx_json_doc_add_raw(&doc, "a", "1"));
    CHECK_EQ_INT(agx_json_doc_emit(&doc, out, sizeof(out)), 13);
    CHECK_STR_EQ(out, "{\"a\":1,\"b\":2}");
    CHECK(!agx_json_doc_add_raw(&doc, "a", "3")); /* duplicate key rejected */
    CHECK(!agx_json_doc_add_raw(&doc, "c", ""));

    agx_json_doc_init(&doc, arena, sizeof(arena));
    CHECK(agx_json_doc_add_string(&doc, "s", "a\"b\\c\n"));
    CHECK_EQ_INT(agx_json_doc_emit(&doc, out, sizeof(out)), 17);
    CHECK_STR_EQ(out, "{\"s\":\"a\\\"b\\\\c\\n\"}");

    agx_json_doc_init(&doc, arena, 4);
    CHECK(!agx_json_doc_add_string(&doc, "long", "value"));
    CHECK_EQ_INT(agx_json_doc_emit(&doc, out, sizeof(out)), 0);
}

static void test_stream(void)
{
    uint8_t buffer[512];
    uint8_t payload1[256];
    uint8_t payload2[256];
    uint8_t frame1[256];
    uint8_t frame2[256];
    uint8_t corrupt[256];
    uint8_t combined[1024];
    size_t f1, f2;
    agx_frame_result_t result = AGX_FRAME_RESULT_OK;
    agx_frame_stream_t stream;
    agx_frame_view_t view;
    agx_stream_result_t sr;
    const char *p1 = "{\"a\":1}";
    const char *p2 = "{\"b\":2}";

    f1 = agx_frame_encode(AGX_MSG_DEVICE_INFO, 1, 0, p1, strlen(p1), frame1,
                          sizeof(frame1), &result);
    f2 = agx_frame_encode(AGX_MSG_STATUS, 2, 0, p2, strlen(p2), frame2,
                          sizeof(frame2), &result);
    CHECK(f1 > 0 && f2 > 0);

    agx_frame_stream_init(&stream, buffer, sizeof(buffer));
    CHECK(agx_frame_stream_feed(&stream, "noise", 5));
    CHECK(agx_frame_stream_feed(&stream, frame1, f1));
    CHECK(agx_frame_stream_feed(&stream, frame2, f2));
    sr = agx_frame_stream_next(&stream, &view, payload1, sizeof(payload1));
    CHECK_EQ_INT(sr, AGX_STREAM_RESULT_FRAME);
    CHECK_EQ_INT(view.sequence, 1);
    CHECK_EQ_INT(view.msg_type, AGX_MSG_DEVICE_INFO);
    CHECK_EQ_INT(stream.resync_bytes, 5);
    sr = agx_frame_stream_next(&stream, &view, payload2, sizeof(payload2));
    CHECK_EQ_INT(sr, AGX_STREAM_RESULT_FRAME);
    CHECK_EQ_INT(view.sequence, 2);
    CHECK_EQ_INT(stream.frames_decoded, 2);
    CHECK_EQ_INT(stream.len, 0);

    /* Partial frame across two feeds. */
    agx_frame_stream_init(&stream, buffer, sizeof(buffer));
    CHECK(agx_frame_stream_feed(&stream, frame1, 10));
    sr = agx_frame_stream_next(&stream, &view, payload1, sizeof(payload1));
    CHECK_EQ_INT(sr, AGX_STREAM_RESULT_NEED_MORE);
    CHECK(agx_frame_stream_feed(&stream, frame1 + 10, f1 - 10u));
    sr = agx_frame_stream_next(&stream, &view, payload1, sizeof(payload1));
    CHECK_EQ_INT(sr, AGX_STREAM_RESULT_FRAME);
    CHECK_EQ_INT(view.sequence, 1);
    CHECK(agx_frame_stream_feed(&stream, frame1, f1));
    CHECK(!agx_frame_stream_feed(&stream, frame1, sizeof(buffer)));

    /* Corrupt frame is dropped and the following valid frame recovered. */
    memcpy(corrupt, frame1, f1);
    corrupt[f1 - 6u] ^= 0x55u;
    memcpy(combined, corrupt, f1);
    memcpy(combined + f1, frame2, f2);
    agx_frame_stream_init(&stream, buffer, sizeof(buffer));
    CHECK(agx_frame_stream_feed(&stream, combined, f1 + f2));
    sr = agx_frame_stream_next(&stream, &view, payload1, sizeof(payload1));
    CHECK_EQ_INT(sr, AGX_STREAM_RESULT_FRAME);
    CHECK_EQ_INT(view.sequence, 2);
    CHECK_EQ_INT(stream.crc_errors, 1);
    CHECK(stream.resync_bytes > 0);

    /* Payload copy buffer too small: frame is consumed, not retried forever. */
    agx_frame_stream_init(&stream, buffer, sizeof(buffer));
    CHECK(agx_frame_stream_feed(&stream, frame1, f1));
    sr = agx_frame_stream_next(&stream, &view, payload1, 4);
    CHECK_EQ_INT(sr, AGX_STREAM_RESULT_PAYLOAD_TOO_SMALL);
    CHECK_EQ_INT(stream.dropped_frames, 1);
    sr = agx_frame_stream_next(&stream, &view, payload1, sizeof(payload1));
    CHECK_EQ_INT(sr, AGX_STREAM_RESULT_NEED_MORE);

    /* A header claiming more than the stream buffer can hold is skipped. */
    agx_frame_stream_init(&stream, buffer, 64);
    memset(combined, 0, 20);
    memcpy(combined, "AGX1", 4);
    combined[4] = 1;
    combined[5] = AGX_MSG_STATUS;
    combined[12] = 0x00;
    combined[13] = 0x01;
    combined[14] = 0x00;
    combined[15] = 0x00;
    CHECK(agx_frame_stream_feed(&stream, combined, 20));
    sr = agx_frame_stream_next(&stream, &view, payload1, sizeof(payload1));
    CHECK_EQ_INT(sr, AGX_STREAM_RESULT_NEED_MORE);
    CHECK_EQ_INT(stream.oversized_frames, 1);
}

void test_frames(void)
{
    test_crc32();
    test_published_vector();
    test_json_document();
    test_stream();
}
