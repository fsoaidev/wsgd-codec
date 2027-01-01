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

import io.github.fsoaidev.wsgdcodec.api.DecodeException;
import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.MessageDirection;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Computes the total length of the messages (FR-ENC-004, FR-ENC-005, FR-ENC-006, FR-ENC-007, FR-ENC-019,
 * FR-DIA-001). The expected bytes are worked out by hand.
 */
class TotalLengthEncodingTest {

    /** Definitions whose content has 3 bytes, and a text. */
    private static final String PLAIN = "struct Header { uint8 kind; uint8 size; uint8 other; }"
            + " struct Body { Header h; string s; }";

    /**
     * Loads a description.
     *
     * @param main value of the setting of the main type
     * @param length value of the setting of the total length
     * @param definitions the definitions, with the type {@code Header}
     * @return the codec
     */
    private static WsgdCodec codec(String main, String length, String definitions) {
        return Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_TOTAL_LENGTH " + length
                + "\nMSG_MAIN_TYPE " + main + "\nPROTO_TYPE_DEFINITIONS byte_order big_endian; " + definitions,
                CodecOptions.defaults());
    }

    /**
     * Encodes a message, then checks that a reader finds its end.
     *
     * @param codec the codec
     * @param values the map
     * @return the bytes, then the diagnostics
     */
    private static String encode(WsgdCodec codec, String values) {
        String result = Message.encode(codec, values);
        String bytes = result.substring(0, result.indexOf(' '));
        ByteBuffer buffer = Message.bytes(bytes + "ffff");
        codec.decode(buffer);
        assertEquals(bytes.length() / 2, buffer.position());
        return result;
    }

    /**
     * Checks that a message is refused.
     *
     * @param codec the codec
     * @param values the map
     * @return the code, the key or a hyphen, then the offset
     */
    private static String failure(WsgdCodec codec, String values) {
        EncodeException error = assertThrows(EncodeException.class, () -> Message.encode(codec, values));
        assertTrue(error.location().isPresent());
        return error.code() + " " + error.key().orElse("-") + "@" + error.bitOffset().orElseThrow();
    }

    /**
     * One field gives the length. Absent, {@code null} or right, it gives the same bytes. Wrong, it is replaced.
     *
     * @param length the total length
     * @param expected the size written, in hexadecimal; the message has 3 + 3 bytes
     * @param right the same, in the map
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            size                | 06 | 6
            h.size - 0          | 06 | 6
            size + 2            | 04 | 4
            2 + size            | 04 | 4
            size - 1            | 07 | 7
            9 - size            | 03 | 3
            size + size         | 03 | 3
            size + size - size  | 06 | 6
            size - 3 + size + 1 | 04 | 4
            """)
    void computesTheOnlyField(String length, String expected, String right) {
        WsgdCodec codec = codec("Body", length.replace("h.", ""), PLAIN);
        String bytes = "01" + expected + "07616200 | ";
        assertEquals(bytes, encode(codec, "h.kind=1, h.other=7, s='ab'"));
        assertEquals(bytes, encode(codec, "h.kind=1, h.size=null, h.other=7, s='ab'"));
        assertEquals(bytes, encode(codec, "h.kind=1, h.size=" + right + ", h.other=7, s='ab'"));
        for (String wrong : new String[] {"0", "9", "-1", "300"}) {
            assertEquals(bytes + "LENGTH_REPLACED h.size@8",
                    encode(codec, "h.kind=1, h.size=" + wrong + ", h.other=7, s='ab'"));
        }
        assertEquals("WRONG_VALUE_TYPE h.size@8", failure(codec, "h.kind=1, h.size='6'"));
    }

    /**
     * The field can have any type and any place. What counts is what a reader of the header gets.
     *
     * @param header content of the header
     * @param length the total length
     * @param content content of the message
     * @param values the map
     * @param expected the bytes, then the diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 kind; uint16{byte_order=little_endian} size; | size | Header h; | ``            | `000300 | `
            uint8 kind; uint32 size; | size | Header h; | ``                           | `0000000005 | `
            uint8 kind; uint8{q=2:o=1} size; | size | Header h; uint8 a; | ``           | `000100 | `
            uint8 kind; int8{q=-1} size; | size | Header h; | ``                       | `00fe | `
            uint8 kind; Size size; | size | Header h; | h.size='two'                   | `0002 | `
            uint8 kind; Size size; | size | Header h; uint8 a; | `` | `000300 | UNKNOWN_ENUM_VALUE h.size@8`
            uint8 kind; bool8 more; | more + 1 | Header h; | ``                        | `0001 | `
            uint8 kind; uint8{ns=2} size; | size | Header h; | ``                      | `0002 | `
            uint8 kind; uint8{ns=2:q=3} size; | size | Header h; | h.size=null         | `0002 | `
            uint8 kind; uint8 size; | size | uint8 a; uint8{q=0.1} b; | a=1            | `0102 | `
            uint8 kind; uint8 size; | size | uint8 a; uint8{q=0.1} b; | a=1, b=0.2d    | `0102 | `
            uint8 kind; uint8 size; | size | uint8 a; uint8{ns=2} b; | b=null          | `0002 | `
            uint8 kind; uint16 size; | size | uint8 a; byte_order little_endian; uint16 b; | b=768 | `000003 | `
            uint4 kind; uint4 size; | size | Header h; uint16 a; | h.kind=1, a=5       | `130005 | `
            uint4 kind; uint12 size; | size | Header h; uint16 a; | h.kind=15          | `f0040000 | `
            uint4 kind; uint12 size; uint4 a; uint4 b; | size | Header h; | h.kind=15, h.a=10, h.b=11 | `f003ab | `
            uint8 kind; uint7 size; uint1 a; | size | Header h; | h.a=1                | `0005 | `
            uint8 kind; bitfield8 { uint3 a; uint4 size; uint1 b; } f; | size | Header h; | h.f.a=7, h.f.b=1 | `0097 | `
            uint8 kind; bitfield16 { uint4 a; uint8 size; } f; | size | Header h; | h.f.a=5 | `000035 | `
            uint8 kind; string t; uint8 size; | size | Header h; | h.t='ab'            | `0061620005 | `
            uint8 size; uint8[2] row; | row[1] | Header h; | h.row[0]=9                | `000903 | `
            uint8 kind; bool8 size; uint8 a; | size | Header h; | h.a=5                | `000305 | `
            uint8 kind; uint8 size; | size | Header h; uint3 a; | a=7                  | `0003e0 | `
            """)
    void computesAnyField(String header, String length, String content, String values, String expected) {
        WsgdCodec codec = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME "
                + (header.contains("kind") ? "kind" : "size") + "\nMSG_TOTAL_LENGTH " + length
                + "\nMSG_MAIN_TYPE Body\nPROTO_TYPE_DEFINITIONS byte_order big_endian; enum8 Size { two 2 }"
                + " struct Header { " + header + " } struct Body { " + content + " }", CodecOptions.defaults());
        assertEquals(expected, encode(codec, values));
    }

    /**
     * A reader refuses a length that is a float, even if it is whole: none is written (ADR 0033).
     *
     * @param type type of the length
     */
    @ParameterizedTest
    @ValueSource(strings = {"uint8{q=0.5}", "float32", "uint8{q=1:o=0.5}"})
    void refusesAFloatAsALength(String type) {
        WsgdCodec codec = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_TOTAL_LENGTH size\n"
                + "MSG_MAIN_TYPE Header\nPROTO_TYPE_DEFINITIONS byte_order big_endian;"
                + " struct Header { uint8 kind; " + type + " size; }", CodecOptions.defaults());
        assertEquals(ErrorCode.LENGTH_INCONSISTENT,
                assertThrows(EncodeException.class, () -> Message.encode(codec, "kind=1")).code());
        assertEquals(ErrorCode.INVALID_MESSAGE_LENGTH,
                assertThrows(DecodeException.class, () -> codec.decode(Message.bytes("01 02 00 00 00"))).code());
    }

    /**
     * A length that the field cannot hold is refused, and never cut.
     *
     * @param type type of the field
     * @param length the total length
     * @param size size of the content after the header, in bytes
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8                | size                | 254
            uint8{max=9}         | size                | 8
            uint8{q=2}           | size                | 1
            uint8                | size + 9            | 1
            uint8                | size + size         | 1
            Small                | size                | 254
            uint8                | size + 9223372036854775807 + 9223372036854775807 - 9223372036854775807 | 1
            """)
    void refusesImpossibleLengths(String type, String length, int size) {
        WsgdCodec codec = codec("Body", length, "enum8 Small { one 1 } struct Header { uint8 kind; " + type
                + " size; } struct Body { Header h; raw(" + size + ") data; }");
        for (Map<String, Object> values : List.of(Map.<String, Object>of(), Map.<String, Object>of("h.size", 1))) {
            EncodeException error = assertThrows(EncodeException.class,
                    () -> codec.encode(values, ByteBuffer.allocate(300)));
            assertEquals(ErrorCode.LENGTH_INCONSISTENT, error.code());
            assertEquals("h.size@8", error.key().orElseThrow() + "@" + error.bitOffset().orElseThrow());
            assertEquals(5, error.location().orElseThrow().line());
        }
    }

    /**
     * With several fields, the map keeps its values if they are right, and at most one is calculated.
     *
     * @param values the map
     * @param expected the bytes, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            h.size=4, h.other=2                | `00040200 | `
            h.size=1, h.other=5                | `00010500 | `
            h.size=6                           | `00060000 | `
            h.other=6, h.size=null             | `00000600 | `
            h.size=7                           | LENGTH_INCONSISTENT h.other@16
            h.size=4, h.other=1                | LENGTH_INCONSISTENT h.size@8
            h.size=4, h.other=300              | VALUE_DOES_NOT_FIT h.other@16
            ``                                 | LENGTH_REQUIRED h.size@8
            h.size=null, h.other=null          | LENGTH_REQUIRED h.size@8
            """)
    void keepsSeveralFields(String values, String expected) {
        WsgdCodec codec = codec("Body", "size + other - 2", "struct Header { uint8 kind; uint8 size; uint8 other; }"
                + " struct Body { Header h; uint8 x; }");
        assertEquals("LENGTH_MAY_BE_REQUIRED",
                codec.loadDiagnostics().kept().getLast().code().name());
        assertEquals(expected, expected.contains(" | ") ? encode(codec, values) : failure(codec, values));
    }

    /** A single field, even named twice, needs no value from the map: nothing is announced at load. */
    @Test
    void announcesOnlySeveralFields() {
        for (String length : new String[] {"size", "size + 2", "size + size", "4"}) {
            assertTrue(codec("Body", length, PLAIN).loadDiagnostics().kept().stream().map(Diagnostic::code)
                    .noneMatch(DiagnosticCode.LENGTH_MAY_BE_REQUIRED::equals));
        }
        String rows = "struct Header { uint8 kind; uint8[2] row; } struct Body { Header h; }";
        assertEquals(0, codec("Body", "row[1] + row[1]", rows).loadDiagnostics().warningCount());
        assertEquals(1, codec("Body", "row[0] + row[1]", rows).loadDiagnostics().warningCount());
    }

    /**
     * A constant length is completed by zeros, and never exceeded.
     *
     * @param length the total length
     * @param expected the bytes, or the failure; the content has 5 bytes
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            5                                  | `0102034100 | `
            8 - 1                              | `01020341000000 | REMAINING_BYTES@40`
            4                                  | LENGTH_INCONSISTENT -@40
            0 - 5                              | LENGTH_INCONSISTENT -@40
            9223372036854775807                | BUFFER_TOO_SMALL -@40
            """)
    void completesAConstantLength(String length, String expected) {
        WsgdCodec codec = codec("Body", length, PLAIN);
        String values = "h.kind=1, h.size=2, h.other=3, s='A'";
        assertEquals(expected, expected.contains(" | ") ? encode(codec, values)
                : failure(codec, values));
    }

    /** Each case has its own key for the length, as for the identifier. */
    @Test
    void findsTheLengthOfEachCase() {
        WsgdCodec codec = codec("Any(kind)", "size", "struct Header { uint8 kind; uint8 size; }"
                + " switch Any { case 1 : Header a; case 2 : struct { Header h; } b; uint8 x;"
                + " case 3 : uint8 c; uint8 d; uint16 e; case 4 : uint8 f; uint16 g; }");
        assertEquals("0102 | ", encode(codec, "@id=1"));
        assertEquals("020305 | ", encode(codec, "@id=2, x=5"));
        assertEquals("03040005 | ", encode(codec, "@id=3, e=5"));
        assertEquals("0102 | ", encode(codec, "@id=1"));
        EncodeException error = assertThrows(EncodeException.class, () -> Message.encode(codec, "@id=4, g=5"));
        assertEquals("a message whose content does not hold the total length as the header does is not supported yet",
                error.getMessage());
    }

    /** The identifier can be a length too. It is never calculated: another value could give another message. */
    @Test
    void neverChangesTheIdentifier() {
        WsgdCodec codec = codec("Any(kind)", "kind", "struct Header { uint8 kind; }"
                + " switch Any { case 2 : Header h; uint8 x; default : Header h; string s; }");
        assertEquals("0205 | ", encode(codec, "@id=2, x=5"));
        assertEquals("04414200 | ", encode(codec, "@id=4, h.kind=4, s='AB'"));
        assertEquals("LENGTH_INCONSISTENT @id@0", failure(codec, "@id=5, s='AB'"));
        // The content depends on it: nothing is supposed, since it is known.
        WsgdCodec used = codec("Any(kind)", "kind", "struct Header { bitfield8 { uint4 kind; uint4 more; } b; }"
                + " switch Any { default : Header h; if (h.b.kind > 1) { uint8 x; } }");
        assertEquals("3205 | ", encode(used, "@id=2, h.b.more=3, x=5"));
        assertEquals("LENGTH_INCONSISTENT @id@0", failure(used, "@id=3"));
        // With another field, this one takes the difference.
        WsgdCodec both = codec("Any(kind)", "kind + size", "struct Header { uint8 kind; uint8 size; }"
                + " switch Any { default : Header h; uint8 x; }");
        assertEquals("010200 | ", encode(both, "@id=1"));
        assertEquals("010200 | LENGTH_REPLACED h.size@8", encode(both, "@id=1, h.size=9"));
    }

    /**
     * What gives no length is refused.
     *
     * @param length the total length
     * @param expected the code
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            size * 3         | LENGTH_INCONSISTENT
            size[kind]       | LENGTH_REQUIRED
            text             | UNSUPPORTED_CONSTRUCT
            half + size      | LENGTH_INCONSISTENT
            size - size + 9  | LENGTH_INCONSISTENT
            """)
    void refusesOtherLengths(String length, ErrorCode expected) {
        WsgdCodec codec = codec("Header", length,
                "struct Header { uint8 kind; uint8 size; string(1) text; uint8{q=0.5} half; }");
        assertEquals(expected,
                assertThrows(EncodeException.class, () -> Message.encode(codec, "half=0.5d")).code());
    }

    /**
     * The total length can have any form that leads back to one value, and its field can also give the size of a
     * content (FR-ENC-005, ADR 0018, ADR 0033).
     *
     * @param header content of the header after the identifier
     * @param length the total length, then the size of the trailer
     * @param content content of the message after the header
     * @param values the map
     * @param expected the bytes, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 size; | size | uint8[h.size - 2] a; | h.a=0, a[1]=1 | 01040001
            uint8 size; | size | uint8[h.size - 2] a; uint8 z; | a[1]=1, z=2 | LENGTH_INCONSISTENT h.size@8
            uint8 n; | n + 3 | uint8[h.n] a; uint8 z; | a[0]=5, z=6 | 01010506
            uint8 n; uint8 m; | n + m + 3 | uint8[h.n] a; string(h.m) t; | a[0]=5, t='AB' | 0101020541 42
            uint8 n; uint8 m; | n + m + 3 | uint8[h.n] a; raw(2) t; | a[0]=5, t=<4142> | 01010205 4142
            uint8 n; uint8 m; | n + m + 3 | raw(2) t; | t=<4142> | LENGTH_REQUIRED h.n@8
            uint8 size; | size * 2 | uint16 x; | x=7 | 01020007
            uint8 size; | size * 2 | uint8 x; | x=7 | LENGTH_INCONSISTENT h.size@8
            uint8 size; | (size & 15) * 2 | uint16 x; | x=7 | LENGTH_REQUIRED h.size@8
            uint8 size; | (size & 15) * 2 | uint16 x; | h.size=242, x=7 | 01f20007
            uint8 size; var uint16 all = size * 4; | all | uint16 x; | x=7 | 01010007
            uint8 size; var uint16 all = 1; set all = size - 1; | all | uint16 x; | x=7 | 01050007
            uint8 size; | kind > 0 ? size : 9 | uint8 x; | x=7 | 010307
            uint8 n; uint8[n] path; uint8 size; | size | uint8 x; | h.path[1]=5, x=9 | 010200050609
            uint8 n; string(n) t; uint8 size; | size | uint8 x; | h.t='AB', x=9 | 010241420609
            uint8 size; var uint8 all = size; set all = 3; | all | uint8 x; | x=7 | 010007
            uint8 size; var uint8 all = size; set all = 4; | all | uint8 x; | x=7 | LENGTH_INCONSISTENT -@24
            uint8 size; | size \\nMSG_TRAILER_LENGTH 1 | uint8[*] a; uint8 last; | a[1]=5, last=6 | 0105000506
            uint8 size; | size | uint8[*] a; uint8 last; | a[1]=5, last=6 | LENGTH_INCONSISTENT a@24
            """)
    void writesAnyForm(String header, String length, String content, String values, String expected) {
        WsgdCodec codec = codec("Body", length.replace("\\n", "\n"), "struct Header { uint8 kind; " + header
                + " } struct Body { Header h; " + (content == null ? "" : content) + " }");
        String given = "h.kind=1, " + values.replace("h.a=0, ", "");
        assertEquals(expected.replace(" ", ""), (expected.startsWith("L") ? failure(codec, given)
                : encode(codec, given)).replaceAll(" (\\| $)?", ""));
    }

    /** Raw data of the header go up to the end, which is the one of the message written. */
    @Test
    void writesAnOpenHeader() {
        WsgdCodec codec = codec("Header", "size", "struct Header { uint8 kind; uint8 size; raw(*) rest; }");
        assertEquals("010307 | ", Message.encode(codec, "kind=1, rest=<07>"));
    }

    /** A failure names a length that the map can change, and not the identifier. */
    @Test
    void blamesAnotherFieldThanTheIdentifier() {
        WsgdCodec codec = codec("Any(kind)", "kind + size + other",
                "struct Header { uint8 kind; uint8 size; uint8 other; } switch Any { default : Header h; }");
        assertEquals("010101 | ", encode(codec, "@id=1, h.size=1, h.other=1"));
        assertEquals("LENGTH_INCONSISTENT h.size@8", failure(codec, "@id=1, h.size=9, h.other=1"));
    }

    /** In one byte, the order of the bytes has no effect on the place of a length. */
    @Test
    void findsALengthInAByteOfAnotherOrder() {
        WsgdCodec codec = codec("Body", "b.size", "struct Header { uint8 kind; bitfield8 { uint4 x; uint4 size; } b; }"
                + " struct Body { uint8 kind; byte_order little_endian; bitfield8 { uint4 x; uint4 size; } b; }");
        assertEquals("0027 | ", encode(codec, "b.x=7"));
    }

    /** A length of the content can take other bits than the fields of the header: only a header that reads it fails. */
    @Test
    void sharesBitsWithTheHeader() {
        String content = "uint8 kind; uint4 x; uint4 n; uint8 size; uint8[n] a;";
        assertEquals("01010405 | ", encode(codec("Body", "size",
                "struct Header { uint8 kind; uint8 pre; uint8 size; } struct Body { " + content + " }"),
                "kind=1, a[0]=5"));
        assertEquals("UNSUPPORTED_CONSTRUCT", assertThrows(EncodeException.class, () -> Message.encode(codec("Body",
                "size", "struct Header { uint8 kind; uint8 pre; if (pre > 9) { uint8 y; } uint8 size; } struct Body { "
                + content + " }"), "kind=1, a[0]=5")).code().name());
    }

    /** With any size below the need, the failure is the same as without a total length. */
    @Test
    void refusesEverySmallerBuffer() {
        WsgdCodec codec = codec("Body", "size", PLAIN);
        for (int size = 0; size < 6; size++) {
            ByteBuffer buffer = ByteBuffer.allocate(size);
            EncodeException error = assertThrows(EncodeException.class,
                    () -> codec.encode(Map.of("s", "ab"), buffer));
            assertEquals(ErrorCode.BUFFER_TOO_SMALL, error.code());
            assertTrue(error.key().isPresent());
            assertEquals(0, buffer.position());
        }
        assertEquals(6, codec.encode(Map.of("s", "ab"), ByteBuffer.allocate(6)).writtenBytes());
    }

    /** Each side has its content, so its own key for the length. */
    @Test
    void usesTheDirection() {
        WsgdCodec codec = Message.load("""
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_TOTAL_LENGTH size
                MSG_FROM_MAIN_TYPE Answer
                MSG_TO_MAIN_TYPE Request
                PROTO_TYPE_DEFINITIONS byte_order big_endian;
                struct Header { uint8 kind; uint8 size; }
                struct Answer { Header a; uint8 x; }
                struct Request { Header r; uint16 y; }
                """, CodecOptions.defaults());
        ByteBuffer buffer = ByteBuffer.allocate(7);
        codec.encode(Map.of("a.kind", 1, "x", 9), buffer, MessageDirection.FROM);
        codec.encode(Map.of("r.kind", 2, "y", 9), buffer, MessageDirection.TO);
        assertEquals(Message.bytes("01 03 09 02 04 00 09"), buffer.flip());
    }

    /** When a construct hides the length, the failure names this construct and its place. */
    @Test
    void namesTheConstructThatHidesTheLength() {
        WsgdCodec codec = codec("Body", "size", "struct Header { uint8 kind; uint8 size; }"
                + " struct Body { uint8 a; struct { uint8{tei=this} b; } c; }");
        EncodeException error = assertThrows(EncodeException.class, () -> Message.encode(codec, "a=1"));
        assertEquals("a transformation that must be calculated is not supported yet", error.getMessage());
        assertEquals("c.b@8", error.key().orElseThrow() + "@" + error.bitOffset().orElseThrow());
        assertTrue(error.location().isPresent());
        WsgdCodec unnamed = codec("Body", "size", "struct Header { uint8 kind; uint8 size; }"
                + " struct Body { uint8 a; if (a == 1) { uint8 b; } }");
        assertTrue(assertThrows(EncodeException.class, () -> Message.encode(unnamed, "a=1")).key().isEmpty());
    }

    /** A reader adds from left to right: a sum that it cannot calculate is refused, even if its result is right. */
    @Test
    void refusesASumThatOverflowsForAReader() {
        String header = "struct Header { uint8 kind; int64 size; }";
        String largest = "9223372036854775807";
        // 9 bytes: the field holds 8 - 2^63.
        assertEquals("008000000000000008 | ", encode(codec("Header", "size + " + largest + " + 2", header), ""));
        assertEquals("LENGTH_INCONSISTENT size@8", failure(codec("Header",
                "size + " + largest + " + " + largest + " - " + largest, header), ""));
    }

    /**
     * The content can give another type to the length. A reader of the content must get a value too (FR-ENC-004).
     * Found by fuzzing.
     */
    @Test
    void refusesALengthThatTheContentCannotRead() {
        String types = "struct Header { uint8 kind; int64 size; } struct Body { uint8 a; int64{q=%s%s} b; }";
        // 9 bytes: the content reads twice the length.
        assertEquals("000000000000000009 | ", encode(codec("Body", "size", types.formatted("2", "")), ""));
        assertEquals("LENGTH_INCONSISTENT b@8",
                failure(codec("Body", "size", types.formatted("9223372036854775807", "")), ""));
        assertEquals("LENGTH_INCONSISTENT b@8",
                failure(codec("Body", "size", types.formatted("9223372036854775807", ":min=1")), ""));
    }

    /** The failure names a field that the length depends on. */
    @Test
    void explainsAWrongLength() {
        WsgdCodec codec = codec("Header", "other - other + size + kind",
                "struct Header { uint8 kind; uint8 size; uint8 other; }");
        assertEquals("010209 | ", encode(codec, "kind=1, size=2, other=9"));
        EncodeException error = assertThrows(EncodeException.class,
                () -> Message.encode(codec, "kind=1, size=3, other=9"));
        assertEquals("the lengths of the map do not give, together, the size of the content",
                error.getMessage());
        assertEquals("kind", error.key().orElseThrow());
        String completed = codec("Header", "7", "struct Header { uint8 kind; }")
                .encode(Map.of("kind", 1), ByteBuffer.allocate(7)).diagnostics().kept().getFirst().text();
        assertTrue(completed.endsWith("complete the message: 6"), completed);
    }
}
