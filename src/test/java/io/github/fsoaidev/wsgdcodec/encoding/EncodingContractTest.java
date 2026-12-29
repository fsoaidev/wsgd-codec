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
package io.github.fsoaidev.wsgdcodec.encoding;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.EncodeResult;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.MessageDirection;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ReadOnlyBufferException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Checks what {@code encode} promises to its caller (FR-ENC-001, FR-ENC-011, FR-ENC-012, FR-ENC-018, FR-ENC-019,
 * FR-DIA-002, FR-DIA-003, FR-DIA-004, FR-DSC-006, QR-REL-001, QR-REL-002, QR-REL-003, QR-SEC-001, QR-SEC-002,
 * QR-SEC-008).
 */
class EncodingContractTest {

    /** Content that ends in the middle of a byte, and holds every way of writing. */
    private static final String CONTENT = "uint8 kind; string word; raw(2) data; spare gap;"
            + " bitfield16 { uint4 low; } unit; uint16[2] row; uint4 half; uint12 last; uint1 end;";

    /** Values of this content. */
    private static final String VALUES = "kind=1, word='ab', data=<0102>, unit.low=5, row[0]=258, row[1]=772,"
            + " half=15, last=2748, end=1";

    /** The message. */
    private static final String MESSAGE = "01616200010200000501020304fabc80";

    /** A message follows the previous one, whatever the kind and the order of the buffer. */
    @Test
    void movesThePosition() {
        WsgdCodec codec = Message.body("big", "uint16 a;");
        for (ByteOrder order : List.of(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN)) {
            ByteBuffer buffer = ByteBuffer.allocateDirect(6).order(order).position(1).limit(5);
            EncodeResult result = codec.encode(Map.of("a", 1), buffer);
            assertEquals(2, result.writtenBytes());
            assertEquals(0, result.diagnostics().kept().size());
            assertEquals(3, buffer.position());
            codec.encode(Map.of("a", 2), buffer, MessageDirection.TO);
            assertEquals(5, buffer.position());
            assertEquals(order, buffer.order());
            assertEquals(Message.bytes("00 00 01 00 02 00"), buffer.clear());
        }
    }

    /** With any size below the need, the failure tells it, and the position does not move. */
    @Test
    void refusesEverySmallerBuffer() {
        WsgdCodec codec = Message.body("big", CONTENT);
        assertEquals(MESSAGE + " | ", Message.encode(codec, VALUES));
        Map<String, Object> values = Message.values(VALUES);
        for (int size = 0; size < MESSAGE.length() / 2; size++) {
            byte[] content = new byte[size + 3];
            Arrays.fill(content, (byte) -1);
            ByteBuffer buffer = ByteBuffer.wrap(content).position(1).limit(1 + size);
            EncodeException error = assertThrows(EncodeException.class, () -> codec.encode(values, buffer));
            assertEquals(ErrorCode.BUFFER_TOO_SMALL, error.code());
            assertTrue(error.key().isPresent());
            assertTrue(error.location().isPresent());
            assertTrue(error.bitOffset().orElseThrow() <= size * 8L);
            assertEquals(1, buffer.position());
            assertEquals(1 + size, buffer.limit());
            assertEquals(-1, content[0]);
            assertEquals(-1, content[size + 1]);
            assertEquals(-1, content[size + 2]);
        }
    }

    /** A field of fixed size that does not fit is not written at all. */
    @Test
    void writesNoPartOfAField() {
        byte[] content = {-1, -1, -1};
        assertThrows(EncodeException.class,
                () -> Message.body("big", "string(4) a;").encode(Map.of("a", "ab"), ByteBuffer.wrap(content)));
        assertArrayEquals(new byte[] {-1, -1, -1}, content);
    }

    /** The application can use a larger buffer after a failure. */
    @Test
    void canTryAgain() {
        WsgdCodec codec = Message.body("big", "uint16 a;");
        ByteBuffer buffer = ByteBuffer.allocate(3).limit(1);
        assertThrows(EncodeException.class, () -> codec.encode(Map.of("a", 258), buffer));
        codec.encode(Map.of("a", 258), buffer.limit(3));
        assertEquals(Message.bytes("01 02"), buffer.flip());
    }

    /** Wrong arguments are refused before anything else. */
    @Test
    void refusesWrongArguments() {
        WsgdCodec codec = Message.body("big", "uint8 a;");
        ByteBuffer buffer = ByteBuffer.allocate(1);
        assertThrows(NullPointerException.class, () -> codec.encode(null, buffer));
        assertThrows(NullPointerException.class, () -> codec.encode(Map.of(), null));
        assertThrows(NullPointerException.class, () -> codec.encode(Map.of(), buffer, null));
        assertThrows(ReadOnlyBufferException.class, () -> codec.encode(Map.of(), buffer.asReadOnlyBuffer()));
        Map<String, Object> values = new HashMap<>();
        values.put(null, 1);
        assertEquals(ErrorCode.INVALID_KEY,
                assertThrows(EncodeException.class, () -> codec.encode(values, buffer)).code());
        // Without generics, a map can hold anything.
        @SuppressWarnings("unchecked")
        Map<String, Object> numbers = (Map<String, Object>) (Map<?, ?>) Map.of(1, 2);
        EncodeException error = assertThrows(EncodeException.class, () -> codec.encode(numbers, buffer));
        assertEquals(ErrorCode.INVALID_KEY, error.code());
        assertEquals("a key of the map is not a String", error.getMessage());
        assertEquals(0, buffer.position());
    }

    /** The map is only read. A map that takes two different keys for equal does not hide a mistake. */
    @Test
    void comparesTheKeysExactly() {
        WsgdCodec codec = Message.body("big", "uint8 a; uint8 b;");
        Map<String, Object> values = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        values.put("A", 1);
        values.put("b", null);
        assertEquals("0000 | UNUSED_KEY A@-", Message.encode(codec, Collections.unmodifiableMap(values)));
    }

    /** Each key that matches no field is reported once, in the order of the map, and its name cannot forge a line. */
    @Test
    void reportsUnusedKeys() {
        String forged = "b\nERROR " + "x".repeat(300);
        Map<String, Object> values = Message.values("hed=1, a=2");
        values.put(forged, null);
        List<Diagnostic> found = Message.body("big", "uint8 a;").encode(values, ByteBuffer.allocate(1))
                .diagnostics().kept();
        assertEquals(List.of(DiagnosticCode.UNUSED_KEY, DiagnosticCode.UNUSED_KEY),
                found.stream().map(Diagnostic::code).toList());
        assertEquals("the key 'hed' matches no field of the message", found.getFirst().text());
        assertEquals(Optional.of("hed"), found.getFirst().key());
        String text = found.getLast().text();
        assertTrue(text.startsWith("the key 'b\\u{A}ERROR xx"), text);
        assertEquals(1, text.lines().count());
        assertTrue(text.length() < 250);
        assertEquals(Optional.of(forged), found.getLast().key());
    }

    /** The text of an exception, which stack traces show, tells the field and its place on one line. */
    @Test
    void explainsAFailureInOneLine() {
        WsgdCodec codec = Message.body("big", "uint8 a; uint8 size;");
        EncodeException error = assertThrows(EncodeException.class,
                () -> codec.encode(Map.of("size", 300), ByteBuffer.allocate(9)));
        assertEquals("io.github.fsoaidev.wsgdcodec.api.EncodeException: the value is outside the bounds of the field"
                + " (VALUE_DOES_NOT_FIT, key 'size', bit 8, sample.wsgd:7:24)", error.toString());
        Map<String, Object> noKey = new HashMap<>();
        noKey.put(null, 1);
        assertEquals("io.github.fsoaidev.wsgdcodec.api.EncodeException: a key of the map is null (INVALID_KEY)",
                assertThrows(EncodeException.class, () -> codec.encode(noKey, ByteBuffer.allocate(9))).toString());
    }

    /** What was said before a failure remains available, in order. */
    @Test
    void keepsDiagnosticsOnFailure() {
        WsgdCodec codec = Message.body("big", "uint8{min=1} a; error \"x\"; uint8{min=2} b; uint8 c;");
        EncodeException error = assertThrows(EncodeException.class,
                () -> codec.encode(Message.values("c='x'"), ByteBuffer.allocate(9)));
        assertEquals("INVALID_DEFAULT a@0, REPORTED_BY_DESCRIPTION@8, INVALID_DEFAULT b@8",
                Message.show(error.diagnostics()));
        assertEquals(ErrorCode.WRONG_VALUE_TYPE, error.code());
        assertEquals("the field needs an integer, not a java.lang.String", error.getMessage());
        assertEquals("c", error.key().orElseThrow());
        assertEquals(16, error.bitOffset().orElseThrow());
        assertTrue(error.getStackTrace().length > 0);
    }

    /** The bits that nothing sets do not let the previous content of the buffer go out (CWE-226). */
    @Test
    void hidesThePreviousContent() {
        assertEquals("000000 | ", Message.encode(
                Message.body("big", "uint1 a; padding_bits p; spare s; bitfield8 { uint1 b; } c;"), ""));
    }

    /** Eight threads share a codec, first message included. */
    @Test
    void canBeShared() throws Exception {
        WsgdCodec codec = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Any(kind)\n"
                + "PROTO_TYPE_DEFINITIONS byte_order big_endian; struct Header { uint8 kind; }"
                + " switch Any { case 1 : Header a; uint16 x; default : Header b; uint8 y; }",
                CodecOptions.defaults());
        try (ExecutorService threads = Executors.newFixedThreadPool(8)) {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int thread = 0; thread < 8; thread++) {
                int number = thread + 1;
                results.add(threads.submit(() -> {
                    boolean isRight = true;
                    for (int round = 0; round < 500; round++) {
                        String expected = number == 1 ? "010001 | " : "0" + number + "05 | ";
                        isRight &= expected.equals(Message.encode(codec,
                                number == 1 ? "a.kind=1, x=1" : "b.kind=" + number + ", y=5"));
                    }
                    return isRight;
                }));
            }
            for (Future<Boolean> result : results) {
                assertTrue(result.get());
            }
        }
    }

    /** A huge size is compared with the buffer before anything is allocated or written. */
    @Test
    void refusesHugeSizesAtOnce() {
        for (String type : List.of("raw", "string", "string_nl")) {
            WsgdCodec codec = Message.body("big", type + "(9000000000000000000) a;");
            EncodeException error = assertThrows(EncodeException.class, () -> Message.encode(codec, "a=null"));
            assertEquals(ErrorCode.BUFFER_TOO_SMALL, error.code());
        }
    }

    /**
     * Each limit stops a description that would do too much work.
     *
     * @param limit the limit
     * @param definitions definitions with the main type
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            MESSAGE_NESTING | struct Body { Body again; }
            LOOP_ITERATIONS | struct Body { Empty[1000001] a; }
            MAP_ENTRIES | struct Row { raw(0) a; raw(0) b; raw(0) c; } struct Body { Row[400000] a; }
            """)
    void appliesTheLimits(Limit limit, String definitions) {
        EncodeException error = assertThrows(EncodeException.class,
                () -> Message.encode(Message.codec("struct Empty { } " + definitions), ""));
        assertEquals(ErrorCode.LIMIT_EXCEEDED, error.code());
        assertEquals(Optional.of(limit), error.limit());
    }

    /** The search of the identifier is limited over all the cases, not only in each one. */
    @Test
    void limitsTheSearchOfTheIdentifier() {
        StringBuilder cases = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            cases.append("case ").append(i).append(" : Header h;");
        }
        String text = "MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Any(kind)\n"
                + "PROTO_TYPE_DEFINITIONS struct Header { uint8[10] row; uint8 kind; } switch Any { " + cases + " }";
        CodecOptions options = CodecOptions.defaults();
        assertEquals("0000000000000000000005 | ",
                Message.encode(Message.load(text, options), "h.kind=5"));
        WsgdCodec codec = Message.load(text, options.withLimit(Limit.EVALUATION_STEPS, 1000));
        assertEquals(Optional.of(Limit.EVALUATION_STEPS),
                assertThrows(EncodeException.class, () -> Message.encode(codec, "h.kind=5")).limit());
        assertEquals("h.row[0]=0", Message.decode(codec, "00".repeat(11)).split(",")[0]);
    }

    /**
     * A construct of a later version stops the messages that reach it, and only them.
     *
     * @param construct the construct
     * @param name start of the error
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            if (a == 1) { uint8 b; } | 'if'
            while (a) { uint8 b; } | a loop
            var uint8 v = 1; | 'var'
            uint8[a] b; | a size
            uint8[*] b; | a size
            raw(*) b; | a size
            uint8{tei=this} b; | a transformation
            string{decoder=decoder_utf8}(2) b; | a decoder
            decoder decoder_utf8; | 'decoder'
            move_position_bytes 1; | a position
            """)
    void refusesConstructsOfLaterVersions(String construct, String name) {
        EncodeException error = assertThrows(EncodeException.class,
                () -> Message.encode(Message.body("big", "uint8 a; " + construct), "a=1"));
        assertEquals(ErrorCode.UNSUPPORTED_CONSTRUCT, error.code());
        assertTrue(error.getMessage().startsWith(name) && error.getMessage().endsWith(" is not supported yet"),
                error.getMessage());
        assertEquals("01 | ", Message.encode(Message.codec("struct Unused { uint8 a; " + construct
                + " } struct Body { uint8 a; }"), "a=1"));
    }

    /**
     * What does not start at the right bit is refused, as when decoding (AMB-04).
     *
     * @param content content of the message
     * @param code the code
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            byte_order little_endian; uint12 b; | UNSUPPORTED_BYTE_ORDER
            uint4 a; byte_order little_endian; uint16 b; | UNSUPPORTED_BYTE_ORDER
            uint4 a; raw(1) b; | UNSUPPORTED_CONSTRUCT
            uint4 a; string b; | UNSUPPORTED_CONSTRUCT
            """)
    void refusesWrongPositions(String content, ErrorCode code) {
        EncodeException error = assertThrows(EncodeException.class,
                () -> Message.encode(Message.body("big", content), ""));
        assertEquals(code, error.code());
        assertEquals("b", error.key().orElseThrow());
    }
}
