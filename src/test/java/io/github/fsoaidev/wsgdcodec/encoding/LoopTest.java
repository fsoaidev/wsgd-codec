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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.fsoaidev.wsgdcodec.api.DecodeException;
import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.WsgdException;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Loops, in both directions (FR-DEC-014, FR-ENC-023, FR-MAP-003, AMB-50, AMB-53, ADR 0015, ADR 0030).
 */
class LoopTest {

    /** Definitions that the contents can use. */
    private static final String TYPES = """
            byte_order big_endian;
            struct Point { uint8 x; uint8 y; }
            struct Block { uint8 n; loop_size_bytes n { uint8 s; } }
            """;

    /** Loop on a number of values that a field gives. */
    private static final String COUNTED =
            "uint8 n; var uint8 i = 0; while (i < n) { uint8{ns=255} s; set i = i + 1; }";

    /**
     * Each loop has the right number of iterations when decoding, and gives the same bytes back.
     *
     * @param content content of the main type
     * @param message its bytes
     * @param expected its values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 n; var uint8 i = 0; while (i < n) { uint8 s; set i = i + 1; } | 00 | n=0, i=0
            uint8 n; var uint8 i = 0; while (i < n) { uint8 s; set i = i + 1; } | 01 05 | n=1, i=0, s[0]=5
            uint8 n; var uint8 i = 0; while (i < n) { uint8 s; set i = i + 1; } | 02 05 06 | n=2, i=0, s[0]=5, s[1]=6
            uint8 t; while (t != 0) { uint8 t; } uint8 z; | 02 01 00 09 | t=2, t[0]=1, t[1]=0, z=9
            do { uint8 x; } while (x != 0); | 00 | x[0]=0
            do { uint8 x; } while (x != 0); uint8 z; | 05 06 00 09 | x[0]=5, x[1]=6, x[2]=0, z=9
            uint8 n; loop_size_bytes n { uint16 v; } uint8 z; | 00 09 | n=0, z=9
            uint8 n; loop_size_bytes n { uint16 v; } uint8 z; | 02 00 01 09 | n=2, v[0]=1, z=9
            uint8 n; loop_size_bytes n { uint16 v; } uint8 z; | 04 00 01 00 02 09 | n=4, v[0]=1, v[1]=2, z=9
            uint8 n; loop_size_bytes n - 2 { uint8 v; } | 04 07 08 | n=4, v[0]=7, v[1]=8
            loop_size_bits 12 { uint4 v; } uint4 w; | 12 34 | v[0]=1, v[1]=2, v[2]=3, w=4
            uint8 n; loop_size_bytes n { set n = 9; uint8 v; } uint8 z; | 01 02 03 | n=1, v[0]=2, z=3
            var uint8 i = 0; while (i < 3) { set i = i + 1; } uint8 z; | 05 | i=0, z=5
            loop_size_bytes 2 { uint8 k; var uint8 d = k * 2; } | 01 02 | k[0]=1, d[0]=2, k[1]=2, d[1]=4
            loop_size_bytes 4 { string s; } | 41 00 42 00 | s[0]='A', s[1]='B'
            uint8 k; while (k) { byte_order little_endian; uint8 k; } uint16 v; | 01 00 01 00 | k=1, k[0]=0, v=1
            """)
    void repeatsTheContent(String content, String message, String expected) {
        assertRoundTrip(content, message, expected);
    }

    /**
     * {@code continue} goes to the next check of the loop, and {@code break} leaves the innermost loop.
     *
     * @param content content of the main type
     * @param message its bytes
     * @param expected its values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 k; while (k) { uint8 k; if (k == 1) { continue; } uint8 e; } \
            | 02 01 00 08 | k=2, k[0]=1, k[1]=0, e[1]=8
            do { uint8 k; if (k > 5) { continue; } uint8 e; } while (k); \
            | 09 01 07 00 08 | k[0]=9, k[1]=1, e[1]=7, k[2]=0, e[2]=8
            loop_size_bytes 3 { uint8 k; if (k) { continue; } uint8 e; } | 01 00 05 | k[0]=1, k[1]=0, e[1]=5
            while (1) { uint8 k; if (k == 0) { break; } uint8 v; } uint8 z; | 01 05 00 09 | k[0]=1, v[0]=5, k[1]=0, z=9
            while (1) { uint8 k; switch (k) { case 0 : break; default : uint8 v; } } | 02 07 00 | k[0]=2, v[0]=7, k[1]=0
            while (1) { uint8 k; switch_expr { case (k == 0) : break; default : } } | 02 00 | k[0]=2, k[1]=0
            do { uint8 k; break; } while (1); uint8 z; | 01 02 | k[0]=1, z=2
            loop_size_bytes 9 { uint8 k; if (k == 0) { break; } } uint8 z; | 01 00 05 | k[0]=1, k[1]=0, z=5
            loop_size_bytes 1 { uint16 v; break; } | 00 05 | v[0]=5
            loop_size_bytes 1 { uint8 v; break; uint8 w; } | 05 | v[0]=5
            loop_size_bytes 4 { while (1) { uint8 k; if (k == 0) { break; } } } \
            | 05 00 06 00 | k[0][0]=5, k[0][1]=0, k[1][0]=6, k[1][1]=0
            """)
    void followsTheJumps(String content, String message, String expected) {
        assertRoundTrip(content, message, expected);
    }

    /**
     * The names of a loop take the number of the iteration (FR-MAP-003). The expressions see the last value read.
     *
     * @param content content of the main type
     * @param message its bytes
     * @param expected its values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            loop_size_bytes 4 { Point p; } | 01 02 03 04 | p[0].x=1, p[0].y=2, p[1].x=3, p[1].y=4
            loop_size_bytes 4 { Point ""; } | 01 02 03 04 | x[0]=1, y[0]=2, x[1]=3, y[1]=4
            loop_size_bytes 4 { Point[2] p; } | 01 02 03 04 | p[0][0].x=1, p[0][0].y=2, p[0][1].x=3, p[0][1].y=4
            loop_size_bytes 4 { Block b; } | 01 05 01 06 | b[0].n=1, b[0].s[0]=5, b[1].n=1, b[1].s[0]=6
            Block[2] b; | 01 05 01 06 | b[0].n=1, b[0].s[0]=5, b[1].n=1, b[1].s[0]=6
            loop_size_bytes 2 { bitfield8 { uint4 lo; uint4 hi; } b; } \
            | 21 43 | b[0].lo=1, b[0].hi=2, b[1].lo=3, b[1].hi=4
            loop_size_bytes 4 { uint8 a; uint8 a; } | 01 02 03 04 | a[0]=1, a#2[0]=2, a[1]=3, a#2[1]=4
            loop_size_bytes 1 { uint8 a; } loop_size_bytes 2 { uint8 a; } | 01 02 03 | a[0]=1, a#2[0]=2, a#2[1]=3
            uint8 t; while (t) { uint8 t; } uint8 t; | 02 01 00 09 | t=2, t[0]=1, t[1]=0, t#2=9
            uint8[2] a; loop_size_bytes 1 { uint8 a; } | 01 02 03 | a[0]=1, a[1]=2, a[0]#2=3
            loop_size_bytes 4 { Point p; if (p.x == 3) { break; } } if (p.y == 4) { uint8 z; } \
            | 01 02 03 04 05 | p[0].x=1, p[0].y=2, p[1].x=3, p[1].y=4, z=5
            loop_size_bytes 4 { uint8[2] a; } if (a[1] == 4) { uint8 z; } \
            | 01 02 03 04 05 | a[0][0]=1, a[0][1]=2, a[1][0]=3, a[1][1]=4, z=5
            """)
    void givesOneKeyToEachValue(String content, String message, String expected) {
        assertRoundTrip(content, message, expected);
    }

    /** Loops inside loops have one index each, and two loops never share a key. */
    @Test
    void numbersNestedLoops() {
        String inner = "loop_size_bytes 1 { uint8 a; } ";
        assertRoundTrip("loop_size_bytes 4 { " + inner + inner + "} loop_size_bytes 1 { " + inner + "}",
                "01 02 03 04 05", "a[0][0]=1, a#2[0][0]=2, a[1][0]=3, a#2[1][0]=4, a#3[0][0]=5");
        assertRoundTrip("loop_size_bytes 4 { uint8 a; " + inner + "}",
                "01 02 03 04", "a[0]=1, a[0][0]=2, a[1]=3, a[1][0]=4");
    }

    /** A value that the map does not give takes its default. One that is not needed is not written, and is reported. */
    @Test
    void followsTheConditionRatherThanTheMap() {
        WsgdCodec counted = codec(COUNTED);
        assertEquals("0305ff07 | ", Message.encode(counted, "n=3, s[0]=5, s[2]=7"));
        assertEquals("0105 | UNUSED_KEY s[1]@-", Message.encode(counted, "n=1, s[0]=5, s[1]=6"));
        assertEquals("00 | UNUSED_KEY s[0]@-", Message.encode(counted, "s[0]=5"));
        assertEquals("0500 | ", Message.encode(codec("do { uint8 x; } while (x != 0);"), "x[0]=5"));
        assertEquals("00 | UNUSED_KEY x[1]@-", Message.encode(codec("do { uint8 x; } while (x != 0);"), "x[1]=5"));
        WsgdCodec sized = codec("uint8 n; loop_size_bytes n { uint8 s; }");
        // The iterations of the map decide of a size (FR-ENC-024).
        assertEquals("0105 | LENGTH_REPLACED n@0", Message.encode(sized, "n=2, s[0]=5"));
        assertEquals("020506 | LENGTH_REPLACED n@0", Message.encode(sized, "n=1, s[0]=5, s[1]=6"));
        assertEquals("00 | ", Message.encode(sized, "n=0"));
    }

    /**
     * The size of a loop gives its length, through variables and {@code set} (FR-ENC-005, FR-ENC-024).
     *
     * @param content content of the main type
     * @param expected the bytes, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8 n; loop_size_bytes n { uint8 s; }                             | 0105
            uint8 n; loop_size_bits n * 8 { uint8 s; }                          | 0105
            uint8 n; var uint8 v = n + 1; loop_size_bytes v { uint8 s; }        | 0005
            uint8 n; var uint8 v = 0; set v = n + n; var uint8 w = v; loop_size_bytes w { uint8 s; } \
            | LENGTH_INCONSISTENT n
            uint8 n; var uint8 v = 0; set v = n * 1; var uint8 w = v; loop_size_bytes w { uint8 s; } | 0105
            """)
    void findsTheSize(String content, String expected) {
        assertEquals(expected, encodeOrFail(codec(content), "s[0]=5"));
        assertEquals(expected, encodeOrFail(codec(content), "n=null, s[0]=5"));
    }

    /** The size can come from the total length, which both the loop and the message decide (ADR 0033). */
    @Test
    void usesTheTotalLength() {
        WsgdCodec codec = sized("Header h; loop_size_bytes h.size - 2 { uint8 v; }");
        assertEquals("h.kind=1, h.size=4, v[0]=5, v[1]=6", Message.decode(codec, "01 04 05 06"));
        assertEquals("01040506", encodeOrFail(codec, "h.kind=1, h.size=4, v[0]=5, v[1]=6"));
        assertEquals("01040506", encodeOrFail(codec, "h.kind=1, v[0]=5, v[1]=6"));
        assertEquals("LENGTH_INCONSISTENT h.size", encodeOrFail(
                sized("Header h; loop_size_bytes h.size - 2 { uint8 v; } uint8 z;"), "h.kind=1, h.size=4, v[0]=5"));
        // The loop only uses the map: the length is still calculated.
        assertEquals("01040506", encodeOrFail(
                sized("Header h; do { uint8 v; } while (v == 5);"), "h.kind=1, v[0]=5, v[1]=6"));
    }

    /** An iteration that goes past the size ends normally when decoding, and is refused when encoding (AMB-50). */
    @Test
    void reportsALoopThatExceedsItsSize() {
        WsgdCodec codec = codec("uint8 a; loop_size_bytes 3 { uint16 v; } uint8 z;");
        assertEquals("a=7, v[0]=1, v[1]=2, z=9 | LOOP_SIZE_EXCEEDED@40",
                Message.show(codec.decode(Message.bytes("07 00 01 00 02 09"))));
        EncodeException error =
                assertThrows(EncodeException.class, () -> Message.encode(codec, "a=7, v[0]=1, v[1]=2, z=9"));
        assertEquals(ErrorCode.LENGTH_INCONSISTENT, error.code());
        assertEquals("struct Body { uint8 a; ".length() + 1, error.location().orElseThrow().column());
        assertEquals("v[0]=1 | LOOP_SIZE_EXCEEDED@16", Message.show(
                codec("loop_size_bits 15 { uint16 v; }").decode(Message.bytes("00 01"))));
    }

    /**
     * A size without meaning, or a condition without value, stops both directions.
     *
     * @param content content of the main type
     * @param column column of the failure, from the start of the content
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8 n; loop_size_bits n + 0.5 { uint8 v; }  | 25
            uint8 n; loop_size_bytes "a" { uint8 v; }     | 26
            uint8 n; while (1 / n) { uint8 v; }           | 21
            uint8 n; do { } while ("a" + "b");            | 24
            """)
    void refusesASizeWithoutMeaning(String content, int column) {
        assertFails(codec(content), ErrorCode.EVALUATION_FAILED, column);
    }

    /** The largest size does not overflow: the message is too short for it. */
    @Test
    void acceptsAHugeSize() {
        WsgdCodec codec = codec("loop_size_bytes 0x7fffffffffffffff { uint8 v; }");
        DecodeException error = assertThrows(DecodeException.class, () -> Message.decode(codec, "01 02"));
        assertEquals(ErrorCode.TRUNCATED_MESSAGE, error.code());
        assertEquals(Optional.of("v[2]"), error.key());
    }

    /**
     * The number of iterations is limited: the exact number passes, and one more fails, even if the loop reads
     * nothing (QR-SEC-002).
     *
     * @param content content that has four iterations, elements of arrays included
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "var uint8 i = 0; while (i < 4) { set i = i + 1; }",
        "var uint8 i = 0; do { set i = i + 1; } while (i < 4);",
        "loop_size_bytes 4 { spare v; }", "loop_size_bits 4 { bool1 v; }",
        "loop_size_bytes 2 { spare v; } loop_size_bytes 2 { spare v; }",
        "loop_size_bytes 2 { loop_size_bytes 1 { spare v; } }", "loop_size_bytes 2 { spare[1] v; }",
        "while (1) { spare v; while (1) { break; } while (1) { break; } while (1) { break; } break; }"
    })
    void limitsTheIterations(String content) {
        String definitions = TYPES + "struct Body { uint8 first; " + content + " }";
        CodecOptions options = CodecOptions.defaults();
        WsgdCodec exact = Message.codec(definitions, options.withLimit(Limit.LOOP_ITERATIONS, 4));
        exact.decode(Message.bytes("00 00 00 00 00"));
        Message.encode(exact, "");
        assertLimited(Message.codec(definitions, options.withLimit(Limit.LOOP_ITERATIONS, 3)));
    }

    /**
     * A loop that never ends is stopped by the default limits.
     *
     * @param content the loop, which reads nothing
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "while (1) { }", "do { } while (1);", "loop_size_bytes 1 { }", "loop_size_bits 1 { continue; }",
        "while (1) { struct { } a; }", "while (1) { uint8[0] a; }"
    })
    void stopsALoopThatReadsNothing(String content) {
        assertLimited(codec(content));
    }

    /** A jump at the start of a message leaves no loop (AMB-53). */
    @Test
    void refusesAJumpWithoutLoop() {
        WsgdCodec codec = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Any(kind)\n"
                + "PROTO_TYPE_DEFINITIONS byte_order big_endian; struct Header { uint8 kind; }"
                + " switch Any { case 1 : Header h; break; }", CodecOptions.defaults());
        assertEquals("UNSUPPORTED_CONSTRUCT -", encodeOrFail(codec, "@id=1"));
        assertEquals(ErrorCode.UNSUPPORTED_CONSTRUCT,
                assertThrows(DecodeException.class, () -> Message.decode(codec, "01")).code());
    }

    /** A variable changed in each iteration does not keep the history of its values. */
    @Test
    void keepsNoHistory() {
        String loop = "var uint32 i = 0; while (i < 50000) { set v = v + 0; set i = i + 1; } if (v) { uint8 a; }";
        assertEquals("010305", encodeOrFail(sized("Header h; var uint32 v = h.size; " + loop),
                "h.kind=1, h.size=3, a=5"));
        assertEquals("LENGTH_REQUIRED h.size", encodeOrFail(sized("Header h; var uint32 v = h.size; " + loop),
                "h.kind=1, a=5"));
        assertEquals("00", encodeOrFail(codec("uint8 n; var uint32 v = n; " + loop), ""));
    }

    /**
     * The identifier is found after a loop, but not in it: its key depends on the message (ADR 0030).
     */
    @Test
    void findsTheIdentifierAfterALoop() {
        WsgdCodec after = header("uint8 n; loop_size_bytes n { uint8 o; } uint8 kind;");
        assertEquals("0201020103", encodeOrFail(after, "@id=1, h.n=2, h.o[0]=1, h.o[1]=2, one=3"));
        assertEquals("@id=1, h.n=2, h.o[0]=1, h.o[1]=2, h.kind=1, one=3", Message.decode(after, "02 01 02 01 03"));
        WsgdCodec inside = header("loop_size_bytes 2 { uint8 kind; }");
        assertEquals("@id=1, h.kind[0]=2, h.kind[1]=1, one=3", Message.decode(inside, "02 01 03"));
        assertEquals("UNSUPPORTED_CONSTRUCT -", encodeOrFail(inside, "@id=1, h.kind[0]=2, one=3"));
        assertEquals("UNSUPPORTED_CONSTRUCT -",
                encodeOrFail(header("uint8 kind; loop_size_bytes 1 { uint8 kind; }"), "@id=1, h.kind=1"));
    }

    /**
     * Loads a description whose content depends on an identifier.
     *
     * @param fields content of the header
     * @return the codec
     */
    private static WsgdCodec header(String fields) {
        return Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Any(kind)\n"
                + "PROTO_TYPE_DEFINITIONS byte_order big_endian; struct Header { " + fields
                + " } switch Any { case 1 : Header h; uint8 one; }", CodecOptions.defaults());
    }

    /**
     * Checks a failure in both directions, for a message made of 0.
     *
     * @param codec the codec
     * @param code the code
     * @param column its column, from the start of the content
     */
    private static void assertFails(WsgdCodec codec, ErrorCode code, int column) {
        for (WsgdException error : List.of(
                assertThrows(DecodeException.class, () -> codec.decode(Message.bytes("00 00"))),
                assertThrows(EncodeException.class, () -> Message.encode(codec, "n=0")))) {
            assertEquals(code, error.code(), error.getMessage());
            assertEquals(column + "struct Body { ".length(), error.location().orElseThrow().column());
        }
    }

    /**
     * Checks that the limit of the iterations stops both directions.
     *
     * @param codec the codec
     */
    private static void assertLimited(WsgdCodec codec) {
        for (WsgdException error : List.of(
                assertThrows(DecodeException.class, () -> codec.decode(Message.bytes("00 00 00 00 00"))),
                assertThrows(EncodeException.class, () -> Message.encode(codec, "")))) {
            assertEquals(Optional.of(Limit.LOOP_ITERATIONS), error.limit());
        }
    }

    /**
     * Decodes a message, checks its values without any diagnostic, then encodes them.
     *
     * @param content content of the main type
     * @param message the bytes
     * @param expected the values
     */
    private static void assertRoundTrip(String content, String message, String expected) {
        WsgdCodec codec = codec(content);
        assertEquals(0, codec.loadDiagnostics().warningCount());
        var result = codec.decode(Message.bytes(message));
        assertEquals(expected + " | ", Message.show(result));
        assertEquals(message.replace(" ", "") + " | ", Message.encode(codec, result.values()));
    }

    /**
     * Loads a description.
     *
     * @param content content of the main type
     * @return the codec
     */
    private static WsgdCodec codec(String content) {
        return Message.codec(TYPES + "struct Body { " + content + " }");
    }

    /**
     * Loads a description that states a total length.
     *
     * @param content content of the main type
     * @return the codec
     */
    private static WsgdCodec sized(String content) {
        return Message.load("""
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_MAIN_TYPE Body
                MSG_TOTAL_LENGTH size
                PROTO_TYPE_DEFINITIONS byte_order big_endian;
                struct Header { uint8 kind; uint8 size; }
                """ + "struct Body { " + content + " }", CodecOptions.defaults());
    }

    /**
     * Encodes a message.
     *
     * @param codec the codec
     * @param values the map
     * @return the bytes, or the code and the key of the failure
     */
    private static String encodeOrFail(WsgdCodec codec, String values) {
        try {
            return Message.encode(codec, values).split(" ")[0];
        } catch (EncodeException e) {
            return e.code() + " " + e.key().orElse("-");
        }
    }
}
