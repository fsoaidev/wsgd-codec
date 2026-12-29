/*
 * Copyright 2026 fsoaidev
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.fsoaidev.wsgdcodec.decoding;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.DecodeException;
import io.github.fsoaidev.wsgdcodec.api.DecodeResult;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.MessageDirection;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostics;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/**
 * Checks the contract of the operation {@code decode} (FR-DEC-001, FR-DEC-005, FR-DEC-006, FR-DEC-020, FR-DEC-021,
 * FR-DEC-022, FR-DIA-002, FR-DIA-003, FR-DIA-004, QR-REL-002, QR-REL-003, QR-SEC-001, QR-SEC-010).
 */
class DecodingContractTest {

    /** Description of a small message. */
    private static final String CONTENT = """
            byte_order big_endian;
            struct Point { int8 x; int8 y; }
            struct Body { Header header; uint16 a; string b; Point[2] p; }
            """;

    /** A message of ten bytes that suits it. */
    private static final String MESSAGE = "01  00 02  41 42 00  01 02 03 04";

    /** Its values. */
    private static final String VALUES =
            "header.kind=1, a=2, b='AB', p[0].x=1, p[0].y=2, p[1].x=3, p[1].y=4";

    /** Settings of a description that has one main type for each direction. */
    private static final String TWO_TYPES = """
            MSG_HEADER_TYPE Request
            MSG_ID_FIELD_NAME kind
            MSG_FROM_MAIN_TYPE Answer
            MSG_TO_MAIN_TYPE Request
            PROTO_TYPE_DEFINITIONS
            byte_order big_endian;
            struct Request { uint8 kind; uint8 wanted; }
            struct Answer { uint8 kind; int8 warmth; }
            """;

    /** Only the position of the buffer moves, to the end of the message. */
    @Test
    void movesOnlyThePosition() {
        WsgdCodec codec = Message.codec(CONTENT);
        byte[] content = Message.bytes("aa bb" + MESSAGE + "cc").array();
        ByteBuffer direct = ByteBuffer.allocateDirect(content.length).put(content);
        ByteBuffer part = ByteBuffer.wrap(content, 1, 12).slice();
        part.position(1);
        for (ByteBuffer buffer : List.of(ByteBuffer.wrap(content.clone()).position(2),
                direct.position(2), ByteBuffer.wrap(content.clone()).asReadOnlyBuffer().position(2), part)) {
            int start = buffer.position();
            buffer.limit(start + 10).position(start - 1).mark().position(start);
            for (ByteOrder order : List.of(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)) {
                buffer.order(order).position(start);
                assertEquals(VALUES, Message.show(codec.decode(buffer).values()));
                assertEquals(start + 10, buffer.position());
                assertEquals(start + 10, buffer.limit());
                assertEquals(order, buffer.order());
            }
            assertEquals(start - 1, buffer.reset().position());
            byte[] after = new byte[10];
            buffer.get(start, after);
            assertArrayEquals(Message.bytes(MESSAGE).array(), after);
        }
        assertArrayEquals(Message.bytes("aa bb" + MESSAGE + "cc").array(), content);
    }

    /** The limit gives the end of a message whose length is not stated. Two messages need two limits. */
    @Test
    void readsOneMessageAfterAnother() {
        WsgdCodec codec = Message.body("big", "uint16 a;");
        ByteBuffer buffer = Message.bytes("00 01 00 02").limit(2);
        assertEquals("a=1", Message.show(codec.decode(buffer).values()));
        assertEquals("a=2", Message.show(codec.decode(buffer.limit(4)).values()));
        assertEquals(4, buffer.position());
    }

    /** Bytes that remain are counted, and the position goes after them (AMB-14). */
    @Test
    void reportsRemainingBytes() {
        WsgdCodec codec = Message.body("big", "uint8 a; uint4 b;");
        ByteBuffer buffer = Message.bytes("01 23 ff ff");
        DecodeResult result = codec.decode(buffer);
        assertEquals("a=1, b=2 | DISCARDED_BITS@12, REMAINING_BYTES@16", Message.show(result));
        assertEquals("bytes remain after the content of the message: 2",
                result.diagnostics().kept().getLast().text());
        assertEquals(Optional.empty(), result.diagnostics().kept().getLast().location());
        assertEquals(4, buffer.position());
        assertEquals("a=1, b=2 | ", Message.show(codec.decode(Message.bytes("01 20"))));
        assertEquals("a=1, b=2 | REMAINING_BYTES@16", Message.show(codec.decode(Message.bytes("01 20 00"))));
    }

    /**
     * A message cut at any byte gives the key and the offset of the first field that is not complete.
     * A text ends there.
     */
    @Test
    void reportsWhereAMessageIsCut() {
        WsgdCodec codec = Message.codec(CONTENT);
        List<String> places = List.of("kind@0", "a@8", "a@8", "p[0].x@24", "p[0].x@32", "p[0].x@40",
                "p[0].x@48", "p[0].y@56", "p[1].x@64", "p[1].y@72");
        List<String> found = new ArrayList<>();
        for (int size = 0; size < places.size(); size++) {
            ByteBuffer buffer = Message.bytes("ff" + MESSAGE).position(1).limit(1 + size);
            DecodeException error = assertThrows(DecodeException.class, () -> codec.decode(buffer));
            assertEquals(ErrorCode.TRUNCATED_MESSAGE, error.code());
            assertEquals(1, buffer.position());
            assertEquals(1 + size, buffer.limit());
            found.add(error.key().orElseThrow() + "@" + error.bitOffset().orElseThrow());
        }
        assertEquals(places, found);
        assertEquals(VALUES, Message.decode(codec, MESSAGE));
    }

    /** A failure gives its place, what precedes it, and where it arose. */
    @Test
    void reportsFailure() {
        WsgdCodec codec = Message.codec("struct Body {\n  bool8 a;\n  raw(9) b;\n}");
        DecodeException error = assertThrows(DecodeException.class, () -> codec.decode(Message.bytes("05 01")));
        assertEquals(ErrorCode.TRUNCATED_MESSAGE, error.code());
        assertEquals("the message ends too early: 9 bytes needed, 8 bits left", error.getMessage());
        assertEquals(Optional.of(new SourceLocation(Message.FILE, Message.FIRST_LINES + 3, 3)), error.location());
        assertEquals(Optional.of("b"), error.key());
        assertEquals(OptionalLong.of(8), error.bitOffset());
        assertEquals(Optional.empty(), error.limit());
        assertEquals("UNUSUAL_BOOLEAN a@0", Message.show(error.diagnostics()));
        assertNull(error.getCause());
        assertTrue(Arrays.stream(error.getStackTrace()).anyMatch(one -> one.getClassName().endsWith(".BitReader")));
    }

    /** The direction chooses the main type, and must be given when there are two. */
    @Test
    void choosesTheMainTypeOfTheDirection() {
        WsgdCodec codec = Message.load(TWO_TYPES, CodecOptions.defaults());
        assertEquals("kind=1, warmth=-1",
                Message.show(codec.decode(Message.bytes("01 ff"), MessageDirection.FROM).values()));
        assertEquals("kind=1, wanted=255",
                Message.show(codec.decode(Message.bytes("01 ff"), MessageDirection.TO).values()));
        ByteBuffer buffer = Message.bytes("01 ff");
        assertEquals(ErrorCode.DIRECTION_REQUIRED,
                assertThrows(DecodeException.class, () -> codec.decode(buffer)).code());
        assertEquals(0, buffer.position());
        WsgdCodec single = Message.body("big", "uint8 a;");
        for (MessageDirection direction : MessageDirection.values()) {
            assertEquals("a=1", Message.show(single.decode(Message.bytes("01"), direction).values()));
        }
    }

    /** Missing arguments are refused. */
    @Test
    void refusesNull() {
        WsgdCodec codec = Message.body("big", "uint8 a;");
        assertThrows(NullPointerException.class, () -> codec.decode(null));
        assertThrows(NullPointerException.class, () -> codec.decode(null, MessageDirection.TO));
        assertThrows(NullPointerException.class, () -> codec.decode(Message.bytes("01"), null));
        assertThrows(NullPointerException.class, () -> new DecodeResult(new LinkedHashMap<>(), null));
    }

    /** A result does not change, and shares nothing with the buffer. */
    @Test
    void givesAnIndependentResult() {
        ByteBuffer buffer = Message.bytes("01 02");
        DecodeResult result = Message.body("big", "raw(2) a;").decode(buffer);
        buffer.put(0, (byte) 9);
        assertEquals("a=<0102>", Message.show(result.values()));
        assertThrows(UnsupportedOperationException.class, () -> result.values().put("b", 1L));
        LinkedHashMap<String, Object> source = new LinkedHashMap<>();
        DecodeResult copy = new DecodeResult(source, new Diagnostics(List.of(), 0, 0));
        source.put("late", 1L);
        assertTrue(copy.values().isEmpty());
    }

    /** Beyond the limit, the diagnostics are only counted, and decoding goes on. */
    @Test
    void countsDiagnostics() {
        WsgdCodec codec = Message.codec("byte_order big_endian; struct Body { bool8[5000] a; }");
        byte[] message = new byte[5000];
        Arrays.fill(message, (byte) 2);
        DecodeResult result = codec.decode(ByteBuffer.wrap(message));
        assertEquals(5000, result.values().size());
        assertEquals(CodecOptions.defaults().limit(Limit.KEPT_DIAGNOSTICS), result.diagnostics().kept().size());
        assertEquals(5000, result.diagnostics().warningCount());
    }

    /**
     * Threads that share a codec get the results that one thread gets.
     *
     * @throws Exception if a thread fails
     */
    @Test
    void decodesInSeveralThreads() throws Exception {
        WsgdCodec codec = Message.codec("""
                byte_order little_endian;
                enum8 Sky { clear 0 rain 1 }
                struct Start { uint16 a; byte_order big_endian; }
                struct Body { Start start; uint16{ns=1} b; Sky[3] sky; string text; }
                """);
        List<Callable<String>> tasks = new ArrayList<>();
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            String message = "%02x 00  00 %02x  00 01 02  41 00".formatted(i % 8, i % 2);
            tasks.add(() -> {
                String shown = "";
                for (int again = 0; again < 50; again++) {
                    shown = Message.show(codec.decode(Message.bytes(message)));
                }
                return shown;
            });
            expected.add("start.a=" + i % 8 + ", b=" + (i % 2 == 1 ? "null" : "0")
                    + ", sky[0]='clear', sky[1]='rain', sky[2]=2, text='A' | UNKNOWN_ENUM_VALUE sky[2]@48");
        }
        List<String> found = new ArrayList<>();
        try (ExecutorService threads = Executors.newFixedThreadPool(8)) {
            for (Future<String> result : threads.invokeAll(tasks)) {
                found.add(result.get());
            }
        }
        assertEquals(expected, found);
    }

    /** The text of a result does not give the content of the message, which could be secret (QR-SEC-006). */
    @Test
    void hidesTheValuesInTheText() {
        DecodeResult result = Message.body("big", "uint8 kind; string(6) secret;")
                .decode(Message.bytes("01 68 69 64 64 65 6e"));
        assertEquals("DecodeResult[values=2, diagnostics=Diagnostics[kept=[], infoCount=0, warningCount=0]]",
                result.toString());
        assertEquals("hidden", result.values().get("secret"));
    }
}
