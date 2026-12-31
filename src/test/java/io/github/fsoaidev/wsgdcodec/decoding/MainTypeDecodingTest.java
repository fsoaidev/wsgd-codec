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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.DecodeException;
import io.github.fsoaidev.wsgdcodec.api.DecodeResult;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.MessageDirection;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.nio.ByteBuffer;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Chooses the main type from the header, and finds the end of the message (FR-DEC-003, FR-DEC-004, FR-DEC-005,
 * FR-DEC-006, FR-DEC-013, FR-DEC-021, FR-DEC-022, FR-DEC-024, FR-DIA-004, FR-DSC-006, FR-MAP-005).
 */
class MainTypeDecodingTest {

    /** Definitions of a small protocol. */
    private static final String GREENHOUSE = """
            byte_order big_endian;
            enum8 Kind { climate 1 door 2 }
            enum8 More expand Kind { light 3 }
            struct Header { Kind kind; uint8 size; }
            struct Climate { Header header; int16{q=0.1} warmth; }
            struct Door { Header header; bool8 open; }
            switch Report {
              case Kind::climate : Climate "";
              case More::door : Door "";
              case 4 :
              case 5 : Header header; uint8 rest;
            }
            """;

    /**
     * Loads a description.
     *
     * @param main value of the setting of the main type
     * @param others other settings, each on its line
     * @param definitions the definitions, with the type {@code Header}
     * @return the codec
     */
    private static WsgdCodec codec(String main, String others, String definitions) {
        return Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE " + main + "\n" + others
                + "PROTO_TYPE_DEFINITIONS\n" + definitions, CodecOptions.defaults());
    }

    /**
     * The field of the header chooses the content, which starts again from the first byte.
     *
     * @param message the bytes
     * @param expected values, then diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            01 00 00 eb | `@id='climate', header.kind='climate', header.size=0, warmth=23.5d | `
            02 00 01 | `@id='door', header.kind='door', header.size=0, open=true | `
            05 00 07 | `@id=5, header.kind=5, header.size=0, rest=7 | UNKNOWN_ENUM_VALUE header.kind@0`
            04 00 | `@id=4 | REMAINING_BYTES@0`
            06 00 | `@id=6 | NO_MATCHING_CASE@0, REMAINING_BYTES@0`
            """)
    void choosesTheContent(String message, String expected) {
        assertEquals(expected, Message.show(codec("Report(kind)", "", GREENHOUSE).decode(Message.bytes(message))));
    }

    /** The main type can also be the header itself, or a structure. */
    @Test
    void acceptsTheThreeForms() {
        assertEquals("kind='door', size=9", Message.decode(codec("Header", "", GREENHOUSE), "02 09"));
        assertEquals("header.kind='climate', header.size=9, open=false",
                Message.decode(codec("Door", "", GREENHOUSE), "01 09 00"));
    }

    /**
     * Every kind of value can be compared with the cases. What an expression sees is not always what the map
     * gives (AMB-16).
     *
     * @param field type of the field of the header
     * @param message the bytes
     * @param cases the cases
     * @param expected the values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 kind; | 10 | case 0x10 : uint8 a; | @id=16, a=16
            int8 kind; | fe | case 254 : uint8 a; case -2 : uint8 b; | @id=-2, b=254
            uint8 kind; | 02 | case 2 : uint8 a; case 2 : uint8 b; | @id=2, a=2
            uint8 kind; | 02 | default : uint8 a; case 2 : uint8 b; | @id=2, a=2
            uint8 kind; | 03 | default : uint8 a; case 2 : uint8 b; | @id=3, a=3
            uint8{q=2} kind; | 02 | case 2 : uint8 a; case 4 : uint8 b; | @id=4, b=2
            uint8{q=0.5} kind; | 04 | case 2 : uint8 a; case 4 : uint8 b; | @id=2.0d, a=4
            uint8{q=0.5} kind; | 03 | case 1 : uint8 a; case 2 : uint8 b; default : uint8 c; | @id=1.5d, c=3
            uint8{q=2:ns=2} kind; | 02 | case 2 : uint8 a; case 4 : uint8 b; | @id=null, a=2
            bool8 kind; | 02 | case 2 : uint8 a; case 1 : uint8 b; | @id=true, a=2
            bool8 kind; | 00 | case 0 : uint8 a; case 1 : uint8 b; | @id=false, a=0
            char kind; | 41 | case 0x42 : uint8 a; case 0x41 : uint8 b; | @id=65, b=65
            string(2) kind; | 41 42 | case "A" : uint16 a; case "AB" : uint16 b; | @id='AB', b=16706
            float32 kind; | 40 00 00 00 | case 2 : uint32 a; | @id=2.0d, a=1073741824
            float64 kind; | 43 e0 00 00 00 00 00 00 | case 0x7fffffffffffffff : uint8 a; default : uint8 b; \
            | @id=9.223372036854776E18d, b=67
            float32 kind; | 7f 80 00 00 | case 2 : uint32 a; default : uint32 b; | @id=Infinityd, b=2139095040
            uint8[2] kind; | 01 02 | case 2 : uint16 a; | @id=2, a=258
            struct { uint8 kind; }[2] rows; | 01 02 | case 2 : uint16 a; | @id=2, a=258
            uint8 kind; struct { uint8 kind; } last; | 01 02 | case 2 : uint16 a; | @id=2, a=258
            uint8 kind; uint8 kind; | 01 02 | case 2 : uint16 a; | @id=2, a=258
            uint8 kind; uint8 mankind; | 01 02 | case 1 : uint16 a; case 2 : uint16 b; | @id=1, a=258
            """)
    void comparesValues(String field, String message, String cases, String expected) {
        String name = field.startsWith("uint8[2]") ? "kind[1]" : "kind";
        assertEquals(expected, Message.decode(codec("Any(" + name + ")", "",
                "byte_order big_endian; struct Header { " + field + " } switch Any { " + cases + " }"), message));
    }

    /**
     * The value can be written in several ways.
     *
     * @param main value of the setting
     * @param expected the values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            Any(first.kind) | @id=1, one=258
            Any(2) | two=258
            Any(2.0) | two=258
            Any(Kind::two) | two=258
            Any("word") | three=258
            Fixed | two=258
            Turned(first.kind) | @id=1, one=513
            """)
    void acceptsSeveralForms(String main, String expected) {
        WsgdCodec codec = codec(main, "", """
                byte_order big_endian;
                enum8 Kind { one 1 two - }
                struct Header { struct { uint8 kind; } first; uint8 other; }
                switch Any { case "word" : uint16 three; case Kind::one : uint16 one; case Kind::two : uint16 two; }
                alias Fixed Any(2);
                alias Turned Any{byte_order=little_endian};
                """);
        assertEquals(0, codec.loadDiagnostics().warningCount());
        assertEquals(expected, Message.decode(codec, "01 02"));
    }

    /**
     * What must be calculated is announced at load, and stops the decoding that needs it.
     *
     * @param main value of the setting
     * @param cases the cases
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Any(to_integer("1")) | case 1 : uint8 a;
            Any(Limits::later) | case 1 : uint8 a;
            Any(kind) | case Limits::later : uint8 a; case 1 : uint8 b;
            Any(kind) | case Limits::later : uint8 a; default : uint8 b;
            Any(kind) | case 2 : uint8 a; case Limits::later : uint8 b;
            """)
    void refusesWhatMustBeCalculated(String main, String cases) {
        WsgdCodec codec = codec(main, "", """
                byte_order big_endian; const uint8 Limits::later = to_integer("1");
                struct Header { uint8 kind; uint8[2] rows; raw(1) data; }
                switch Any { %s }
                """.formatted(cases));
        assertTrue(codec.loadDiagnostics().kept().stream().map(Diagnostic::code)
                .anyMatch(DiagnosticCode.UNSUPPORTED_CONSTRUCT::equals));
        DecodeException error = assertThrows(DecodeException.class,
                () -> codec.decode(Message.bytes("01 02 03 04")));
        assertEquals(ErrorCode.UNSUPPORTED_CONSTRUCT, error.code());
        assertTrue(error.location().isPresent());
    }

    /**
     * Raw data, and a text compared with a number, never choose a content by accident.
     *
     * @param field field of the header given to the switch
     * @param cases the cases
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            data | case 1 : uint8 a; default : uint8 b;
            kind | case "1" : uint8 a; default : uint8 b;
            word | case 1 : uint8 a; default : uint8 b;
            word | case "b" : uint8 a; case 1 : uint8 b; default : uint8 c;
            """)
    void refusesValuesOfAnotherKind(String field, String cases) {
        WsgdCodec codec = codec("Any(" + field + ")", "", "byte_order big_endian;"
                + " struct Header { uint8 kind; raw(1) data; string(1) word; } switch Any { " + cases + " }");
        DecodeException error = assertThrows(DecodeException.class, () -> codec.decode(Message.bytes("01 02 41")));
        assertEquals(ErrorCode.EVALUATION_FAILED, error.code());
        assertTrue(error.location().isPresent());
    }

    /**
     * Constants, texts with backslashes and calculations choose a content too (FR-DSC-010).
     *
     * @param main value of the setting
     * @param cases the cases
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Any(Limits::one) | case 1 : uint8 a;
            Any("\\n") | case "n" : uint8 b; case "\\n" : uint8 a;
            Any("C:\\" + "#") # "note" | case "C:\\" : uint8 b; case "C:\\#" : uint8 a;
            Any("a" + "b") | case "ab" : uint8 a;
            Any(2 - Limits::one) | case 1 : uint8 a;
            Any(kind) | case Limits::one : uint8 a; case 1 : uint8 b;
            Any(kind + 1) | case 1 : uint8 b; case 2 : uint8 a;
            """)
    void choosesWithConstants(String main, String cases) {
        WsgdCodec codec = codec(main, "", "byte_order big_endian; const uint8 Limits::one = 1;"
                + " struct Header { uint8 kind; } switch Any { " + cases + " }");
        assertEquals(0, codec.loadDiagnostics().warningCount());
        assertEquals(main.contains("kind") ? "@id=1, a=1" : "a=1", Message.decode(codec, "01"));
    }

    /** A case that must be calculated has no effect after the one that matches. */
    @Test
    void ignoresLaterCases() {
        assertEquals("@id=1, a=1", Message.decode(codec("Any(kind)", "", """
                byte_order big_endian; const uint8 Limits::two = to_integer("2");
                struct Header { uint8 kind; }
                switch Any { case 1 : uint8 a; case Limits::two : uint8 b; case Limits::two : uint8 c; }
                """), "01"));
    }

    /**
     * Conditions on the header can choose the content too: the first one that holds wins.
     *
     * @param message the bytes
     * @param expected the values and the diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            01 | `@id=1, a=1 | `
            02 | `@id=2, b=2 | `
            0a | `@id=10, c=10 | `
            09 | `@id=9 | NO_MATCHING_CASE@0, REMAINING_BYTES@0`
            """)
    void choosesByConditions(String message, String expected) {
        assertEquals(expected, Message.show(codec("Any", "", "byte_order big_endian; struct Header { uint8 kind; }"
                + " switch_expr Any { case (kind == 1) : uint8 a; case (kind < 5) : uint8 b;"
                + " case (kind == 10) : uint8 c; }").decode(Message.bytes(message))));
    }

    /** Each direction has its switch, on the same field. */
    @Test
    void choosesTheSwitchOfTheDirection() {
        WsgdCodec codec = Message.load("""
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_FROM_MAIN_TYPE Answer(kind)
                MSG_TO_MAIN_TYPE Request(kind)
                PROTO_TYPE_DEFINITIONS byte_order big_endian;
                struct Header { uint8 kind; }
                switch Request { case 1 : uint8 kind; uint8 wanted; }
                switch Answer { case 1 : uint8 kind; int8 warmth; }
                """, CodecOptions.defaults());
        assertEquals("@id=1, kind=1, warmth=-1",
                Message.show(codec.decode(Message.bytes("01 ff"), MessageDirection.FROM).values()));
        assertEquals("@id=1, kind=1, wanted=255",
                Message.show(codec.decode(Message.bytes("01 ff"), MessageDirection.TO).values()));
    }

    /**
     * The total length gives the end of the message, and two messages can follow one another.
     *
     * @param length value of the setting
     * @param first size given by the first message
     * @param second size given by the second one
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            size | 04 | 03
            size + 2 | 02 | 01
            2 + size | 02 | 01
            size - 1 | 05 | 04
            size + size - 4 | 04 | 03
            size + size - size | 04 | 03
            """)
    void takesTheEndFromTheTotalLength(String length, String first, String second) {
        WsgdCodec codec = codec("Report(kind)", "MSG_TOTAL_LENGTH " + length + "\n", GREENHOUSE);
        ByteBuffer buffer = Message.bytes("01 " + first + " 00 eb  02 " + second + " 01");
        assertEquals("@id='climate', header.kind='climate', header.size="
                + Integer.parseInt(first) + ", warmth=23.5d | ",
                Message.show(codec.decode(buffer)));
        assertEquals(4, buffer.position());
        if (length.endsWith("4")) {
            // 3 + 3 - 4 leaves only the header.
            assertEquals(ErrorCode.TRUNCATED_MESSAGE,
                    assertThrows(DecodeException.class, () -> codec.decode(buffer)).code());
            assertEquals(4, buffer.position());
        } else {
            assertEquals("@id='door', header.kind='door', header.size=" + Integer.parseInt(second) + ", open=true | ",
                    Message.show(codec.decode(buffer)));
            assertEquals(7, buffer.position());
        }
    }

    /** A constant length is accepted. Bytes that remain inside it are counted, not those that follow (FR-DEC-021). */
    @Test
    void reportsBytesInsideTheLength() {
        WsgdCodec codec = codec("Header", "MSG_TOTAL_LENGTH 4\n", GREENHOUSE);
        ByteBuffer buffer = Message.bytes("01 02 03 04 05 06");
        DecodeResult result = codec.decode(buffer);
        assertEquals("kind='climate', size=2 | REMAINING_BYTES@16", Message.show(result));
        assertEquals("bytes remain after the content of the message: 2",
                result.diagnostics().kept().getFirst().text());
        assertEquals(4, buffer.position());
    }

    /**
     * An impossible length is refused, and the failure names the field that gives it.
     *
     * @param type type of the field
     * @param length value of the setting
     * @param message the bytes; the header has two of them
     * @param place key and offset of the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8 | size | 01 04 00 | size@8
            uint8 | size | 01 01 00 | size@8
            int8 | size | 01 ff 00 | size@8
            uint8 | size + 9223372036854775807 | 01 01 00 | size@8
            uint8 | 0 - 9223372036854775807 - size | 01 02 00 | size@8
            uint8{q=0.5} | size | 01 05 00 | size@8
            string(1) | size | 01 41 00 | size@8
            uint8 | 9 + kind - size | 01 02 00 | kind@0
            """)
    void refusesImpossibleLengths(String type, String length, String message, String place) {
        WsgdCodec codec = codec("Header", "MSG_TOTAL_LENGTH " + length + "\n",
                "byte_order big_endian; struct Header { uint8 kind; " + type + " size; }");
        ByteBuffer buffer = Message.bytes(message);
        DecodeException error = assertThrows(DecodeException.class, () -> codec.decode(buffer));
        assertEquals(ErrorCode.INVALID_MESSAGE_LENGTH, error.code());
        assertEquals(place, error.key().orElseThrow() + "@" + error.bitOffset().orElseThrow());
        assertEquals(4, error.location().orElseThrow().line());
        assertEquals(0, buffer.position());
    }

    /** A constant length that is wrong names no field. */
    @Test
    void refusesImpossibleConstantLength() {
        DecodeException error = assertThrows(DecodeException.class, () ->
                codec("Header", "MSG_TOTAL_LENGTH 9\n", GREENHOUSE).decode(Message.bytes("01 02")));
        assertEquals("the total length is 9 bytes, with a header of 2 bytes and 2 bytes in the buffer",
                error.getMessage());
        assertEquals(Optional.empty(), error.key());
    }

    /**
     * Any expression on the header can give the length (FR-DEC-006). It must be an integer: a float is refused, even if
     * it is whole.
     *
     * @param length value of the setting
     * @param expected the end of the message, or the text of the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            size * 2              | 4
            2 * size - 1          | 3
            (size + 1) + 1        | 4
            size > 1 ? 3 : 1 / 0  | 3
            Limits::three         | 3
            size[0 * kind]        | 'size' has no value at this point of the message
            -size                 | the total length is -2 bytes, with a header of 2 bytes and 4 bytes in the buffer
            size - 1              | the total length is 1 bytes, with a header of 2 bytes and 4 bytes in the buffer
            size + 3              | the total length is 5 bytes, with a header of 2 bytes and 4 bytes in the buffer
            1.5                   | the total length is not an integer
            size * 1.5            | the total length is not an integer
            size * 1.0            | the total length is not an integer
            size * 4611686018427387904 * 2 | the total length exceeds 64 bits
            size / (size - 2)     | a division by zero has no result
            """)
    void calculatesAnyLength(String length, String expected) {
        WsgdCodec codec = codec("Header", "MSG_TOTAL_LENGTH " + length + "\n",
                "const uint8 Limits::three = 3;" + GREENHOUSE);
        assertEquals(0, codec.loadDiagnostics().kept().stream().filter(one -> one.text().contains("length")).count());
        ByteBuffer buffer = Message.bytes("01 02 03 04");
        String result;
        try {
            codec.decode(buffer);
            result = Integer.toString(buffer.position());
        } catch (DecodeException e) {
            assertEquals(0, buffer.position());
            result = e.getMessage();
        }
        assertEquals(expected, result);
    }

    /** Data of Wireshark is refused when decoding needs it. */
    @Test
    void refusesDataOfWireshark() {
        for (String setting : new String[] {"pinfo.fd.pkt_len", "this_msg"}) {
            WsgdCodec codec = codec("Header",
                    "GLOBAL_DATA_TYPE Shared\nMSG_TOTAL_LENGTH " + setting + "\n",
                    GREENHOUSE + "struct Shared { var uint8 size = 2; }");
            DecodeException error = assertThrows(DecodeException.class, () -> codec.decode(Message.bytes("01 02")));
            assertEquals(ErrorCode.UNSUPPORTED_CONSTRUCT, error.code());
        }
    }

    /**
     * The stated length of the header is compared with the one that was read.
     *
     * @param stated stated length
     * @param header content of the header
     * @param expected diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            11 | uint8 kind; raw(10) rest; | ``
            14 | uint8 kind; raw(10) rest; | HEADER_LENGTH_MISMATCH@88
            10 | uint8 kind; raw(9) rest; uint4 half; spare gap; uint4 end; | HEADER_LENGTH_MISMATCH@96
            1 | uint8 kind; uint4 half; | HEADER_LENGTH_MISMATCH@12
            """)
    void checksTheLengthOfTheHeader(long stated, String header, String expected) {
        WsgdCodec codec = codec("Body", "MSG_HEADER_LENGTH " + stated + "\n", "byte_order big_endian;"
                + " struct Header { " + header + " } struct Body { raw(12) all; }");
        DecodeResult result = codec.decode(ByteBuffer.allocate(12));
        assertEquals(expected, Message.show(result.diagnostics()));
        for (Diagnostic one : result.diagnostics().kept()) {
            assertEquals("the header has " + one.bitOffset().orElseThrow() + " bits, and the description states "
                    + stated + " bytes", one.text());
            assertTrue(one.location().isPresent());
        }
    }

    /** What the header reports comes once, whether its reading succeeds or not. */
    @Test
    void reportsHeaderDiagnosticsOnce() {
        WsgdCodec codec = codec("Header", "", "byte_order big_endian; struct Header { bool8 kind; uint8 next; }");
        assertEquals("kind=true, next=0 | UNUSUAL_BOOLEAN kind@0",
                Message.show(codec.decode(Message.bytes("05 00"))));
        DecodeException error = assertThrows(DecodeException.class, () -> codec.decode(Message.bytes("05")));
        assertEquals("next", error.key().orElseThrow());
        assertEquals("UNUSUAL_BOOLEAN kind@0", Message.show(error.diagnostics()));
    }

    /** The main type starts with the byte order that the header leaves (AMB-30). */
    @Test
    void keepsTheByteOrderOfTheHeader() {
        assertEquals("a=513", Message.decode(codec("Body", "", "byte_order big_endian;"
                + " struct Header { byte_order little_endian; uint16 kind; } struct Body { uint16 a; }"), "01 02"));
    }
}
