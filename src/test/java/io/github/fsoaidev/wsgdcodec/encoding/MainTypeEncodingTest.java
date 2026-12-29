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
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.MessageDirection;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Chooses the content of a message from the identifier of the map (FR-ENC-014, FR-ENC-022, FR-DSC-006).
 */
class MainTypeEncodingTest {

    /**
     * Loads a description whose main type is a switch on the field {@code kind}.
     *
     * @param definitions the definitions, with the types {@code Header} and {@code Any}
     * @return the codec
     */
    private static WsgdCodec codec(String definitions) {
        return codec("Any(kind)", definitions);
    }

    /**
     * Loads a description.
     *
     * @param main value of the setting of the main type
     * @param definitions the definitions, with the type {@code Header}
     * @return the codec
     */
    private static WsgdCodec codec(String main, String definitions) {
        return Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE " + main
                + "\nPROTO_TYPE_DEFINITIONS byte_order big_endian; " + definitions, CodecOptions.defaults());
    }

    /**
     * Checks that a message is refused.
     *
     * @param codec the codec
     * @param values the map
     * @return the code, then the key or a hyphen
     */
    private static String failure(WsgdCodec codec, String values) {
        EncodeException error = assertThrows(EncodeException.class, () -> Message.encode(codec, values));
        return error.code() + " " + error.key().orElse("-");
    }

    /**
     * The identifier is read where each case places the header.
     *
     * @param values the map
     * @param expected the bytes, then the diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            header.kind='climate', header.size=7, warmth=23.5d | `010700eb | `
            header.kind=1, warmth=0.0d                         | `01000000 | `
            top.kind='door', top.size=1, open=true             | `020101 | `
            kind=5, size=2, rest=7                             | `050207 | UNKNOWN_ENUM_VALUE kind@0`
            body.header.kind=6, body.x=1                       | `060001 | UNKNOWN_ENUM_VALUE body.header.kind@0`
            small=7                                            | `0700 | UNUSED_KEY header.warmth@-`
            """)
    void findsTheIdentifier(String values, String expected) {
        WsgdCodec codec = codec("""
                enum8 Kind { climate 1 door 2 }
                struct Header { Kind kind; uint8 size; }
                struct Climate { Header header; int16{q=0.1} warmth; }
                struct Door { Header top; bool8 open; }
                struct Outer { struct { Header header; uint8 x; } body; }
                switch Any {
                  case Kind::climate : Climate "";
                  case Kind::door : Door "";
                  case 5 : Header ""; uint8 rest;
                  case 6 : Outer "";
                  case 7 : uint8 small; uint8 size;
                }
                """);
        String more = expected.contains("UNUSED") ? ", header.warmth=1" : "";
        assertEquals(expected, Message.encode(codec, values + more));
    }

    /**
     * A field of another type can take the place of the identifier: what counts is what a reader of the header gets.
     *
     * @param field field of the header
     * @param cases the cases
     * @param values the map
     * @param expected the bytes
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 kind;               | case 2 : uint8{q=0.5} a;                | a=1.0d       | 02
            uint8{q=2} kind;          | case 2 : uint8 a; case 4 : uint8 b;     | b=2          | 02
            uint8{q=2:ns=2} kind;     | case 2 : uint8 a; case 4 : uint8 b;     | a=2          | 02
            int8 kind;                | case -2 : uint8 a;                      | a=254        | fe
            bool8 kind;               | case 1 : bool8 a;                       | a=true       | 01
            float32 kind;             | case 2 : float32 a;                     | a=2.0d       | 40000000
            uint16 kind;              | case 513 : uint16{byte_order=little_endian} a; | a=258 | 0201
            uint16{byte_order=little_endian} kind; | case 513 : uint16 a;       | a=258        | 0102
            char kind;                | case 65 : char a;                       | a=65         | 41
            uint8 kind;               | case 65 : char a;                       | a=65         | 41
            char kind;                | case -2 : uint8 a;                      | a=254        | fe
            string(2) kind;           | case "AB" : string(2) a;                | a='AB'       | 4142
            string(2) kind;           | case "A" : string(2) a;                 | a='A'        | 4100
            string kind;              | case "AB" : string a; uint8 n;          | a='AB', n=1  | 41420001
            string s; uint8 kind;     | case 2 : string t; uint8 b;             | t='A', b=2   | 410002
            string_nl s; uint8 kind;  | case 2 : string_nl t; uint8 b;          | t='A', b=2   | 410a02
            spare s; uint8 kind;      | case 2 : uint8 a; uint8 b;              | a=0, b=2     | 0002
            char c; uint8 kind;       | case 2 : uint8 a; uint8 b;              | a=65, b=2    | 4102
            uint8{byte_order=little_endian} kind; | case 2 : uint8 a;           | a=2          | 02
            uint16{byte_order=little_endian} kind; | case 513 : bitfield16 { uint16 a; } b; | b.a=258 | 0102
            uint8 n; padding_bits p; uint8 kind; | case 2 : uint8 n; uint8 b;   | n=1, b=2     | 0102
            uint4 n; padding_bits p; uint8 kind; | case 2 : uint8 n; uint8 b;   | n=16, b=2    | 1002
            uint3 n; padding_bits p; uint8 kind; | case 2 : uint8 n; uint8 b;   | n=32, b=2    | 2002
            bitfield8 { uint4 x; } n; uint8 kind; | case 2 : uint8 n; uint8 b;  | n=1, b=2     | 0102
            bitfield8 { uint1 x; uint3 y; uint4 kind; } n;| case 2 : bitfield8 { uint4 x; uint4 y; } c;|c.x=1, c.y=2| 21
            raw(2) n; uint8 kind;     | case 2 : uint16 n; uint8 b;             | n=1, b=2     | 000102
            uint8 kind; uint8 kind;   | case 2 : uint8 a; uint8 b;              | a=1, b=2     | 0102
            bitfield8 { uint4 low; uint4 kind; } b; | case 2 : bitfield8 { uint4 x; uint4 y; } c; | c.x=1, c.y=2 | 21
            """)
    void readsTheIdentifierAsTheHeaderDoes(String field, String cases, String values, String expected) {
        WsgdCodec codec = codec("struct Header { " + field + " } switch Any { " + cases + " }");
        assertEquals(expected + " | ", Message.encode(codec, values));
        // The decoder agrees: it goes to the same case.
        assertEquals(values, Message.decode(codec, expected));
    }

    /** Between two bitfields of opposite orders, the members do not take the same bits: nothing is guessed. */
    @Test
    void refusesABitfieldInTheOtherOrder() {
        String definitions = "struct Header { bitfield16 { uint8 low; uint8 kind; } b; } switch Any { case 0x12 :"
                + " struct { %s bitfield16 { uint8 x; uint8 y; } c; } d; }";
        assertEquals("1234 | ", Message.encode(codec(definitions.formatted("")), "d.c.x=52, d.c.y=18"));
        assertEquals("UNSUPPORTED_CONSTRUCT -",
                failure(codec(definitions.formatted("byte_order little_endian;")), "d.c.x=18, d.c.y=52"));
    }

    /**
     * A wrong or missing identifier is refused: a message is never chosen by accident.
     *
     * @param values the map
     * @param expected code and key
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            ``                   | IDENTIFIER_REQUIRED a.kind
            a.kind=null          | IDENTIFIER_REQUIRED a.kind
            x=1                  | IDENTIFIER_REQUIRED a.kind
            a.kind=2             | IDENTIFIER_REQUIRED b.kind
            b.kind=1             | IDENTIFIER_REQUIRED a.kind
            a.kind=9             | NO_MATCHING_CASE a.kind
            a.kind=1, b.kind=2   | IDENTIFIER_REQUIRED -
            a.kind='x'           | WRONG_VALUE_TYPE a.kind
            a.kind=256           | VALUE_DOES_NOT_FIT a.kind
            a.kind=3             | UNSUPPORTED_CONSTRUCT -
            a.kind=4             | UNSUPPORTED_CONSTRUCT -
            """)
    void refusesAWrongIdentifier(String values, String expected) {
        assertEquals(expected, failure(codec("""
                struct Header { uint8 kind; }
                switch Any {
                  case 1 : Header a; uint8 x;
                  case 2 : Header b;
                  case 3 : uint16 c;
                  case 4 : if (1 == 1) { Header a; }
                }
                """), values));
    }

    /**
     * A case that cuts the bits of the header in another way does not hold its identifier: nothing is guessed.
     *
     * @param field field of the header
     * @param content content of the only case
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8 kind;            | uint4 a; uint4 b;
            uint8 kind;            | uint16 a;
            char kind;             | string(1) a;
            string(2) kind;        | string(3) a;
            string kind;           | string_nl a;
            string s; uint8 kind;  | string_nl s; uint8 a;
            string s; uint8 kind;  | uint8 a; uint8 b;
            uint4 n; uint4 kind;   | uint8 a;
            uint8 n; uint8 kind;   | uint8 a;
            bitfield8 { uint4 kind; } b; | uint4 a;
            """)
    void refusesAnotherLayout(String field, String content) {
        WsgdCodec codec = codec("struct Header { " + field + " } switch Any { default : " + content + " }");
        EncodeException error = assertThrows(EncodeException.class, () -> Message.encode(codec, "a=1"));
        assertEquals("a message whose content does not hold the identifier as the header does is not supported yet",
                error.getMessage());
        assertTrue(error.location().isPresent());
    }

    /** When a construct hides the identifier of a case, the failure names this construct. */
    @Test
    void namesTheConstructThatHidesTheIdentifier() {
        WsgdCodec codec = codec("function void nothing () { return; } struct Header { uint8 kind; }"
                + " switch Any { case 1 : Header a; default : call nothing (); Header a; }");
        EncodeException error = assertThrows(EncodeException.class, () -> Message.encode(codec, "a.kind=2"));
        assertEquals("'call' is not supported yet", error.getMessage());
        assertEquals(4, error.location().orElseThrow().line());
    }

    /** A header that no reader can read stops every message, with its place. */
    @Test
    void refusesAnUnsupportedHeader() {
        assertEquals("UNSUPPORTED_CONSTRUCT rest",
                failure(codec("Body", "struct Header { uint8 kind; uint8[kind] rest; } struct Body { uint8 a; }"), ""));
        assertEquals("UNSUPPORTED_CONSTRUCT -", failure(codec("Body",
                "struct Header { uint8 kind; move_position_bits 1; } struct Body { uint8 a; }"), ""));
    }

    /** A switch without any case chooses nothing. */
    @Test
    void refusesASwitchWithoutCases() {
        assertEquals("NO_MATCHING_CASE -", failure(codec("struct Header { uint8 kind; } switch Any { }"), "kind=1"));
    }

    /** A key of another message is not an identifier when one case suits. */
    @Test
    void ignoresKeysOfOtherMessages() {
        WsgdCodec codec = codec("struct Header { uint8 kind; } switch Any { case 1 : Header a; uint8 b;"
                + " case 2 : uint8 b; }");
        assertEquals("0107 | ", Message.encode(codec, "a.kind=1, b=7"));
        assertEquals("02 | ", Message.encode(codec, "b=2"));
    }

    /** The default takes the other identifiers. A decoded map gives the same message. */
    @Test
    void usesTheDefault() {
        WsgdCodec codec = codec("struct Header { uint8 kind; } switch Any { case 1 : Header a;"
                + " default : Header b; uint8 x; }");
        assertEquals("0905 | ", Message.encode(codec, "b.kind=9, x=5"));
        assertEquals("IDENTIFIER_REQUIRED a.kind", failure(codec, "b.kind=1"));
    }

    /**
     * The description itself can choose the case, or have no switch at all.
     *
     * @param main value of the setting
     * @param values the map
     * @param expected the bytes
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Any(2)      | two=258 | 0102
            Fixed       | two=258 | 0201
            Header      | kind=1  | 0100
            Plain       | x=5     | 05000000
            """)
    void needsNoIdentifier(String main, String values, String expected) {
        assertEquals(expected + " | ", Message.encode(codec(main, """
                struct Header { uint8 kind; uint8 other; } struct Plain { uint32{byte_order=little_endian} x; }
                switch Any { case 1 : uint16 one; case 2 : uint16 two; } alias Fixed Any(2){byte_order=little_endian};
                """), values));
    }

    /**
     * What this version cannot encode gives a clear error, and never a message.
     *
     * @param main value of the setting of the main type, or of the total length
     * @param definitions the definitions
     * @param expected code and key
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Any(3)        | switch Any { case 1 : uint8 a; }                  | NO_MATCHING_CASE -
            Any(kind + 1) | switch Any { case 1 : uint8 kind; }               | NO_MATCHING_CASE kind
            Any(data)     | switch Any { case 1 : uint8 kind; }               | UNSUPPORTED_CONSTRUCT -
            Any(kind)     | switch Any { case "a" : uint8 kind; }             | EVALUATION_FAILED kind
            Any           | switch_expr Any { case (kind == 2) : uint8 kind; } | NO_MATCHING_CASE kind
            Body          | struct Body { uint8 kind; move_position_bits 1; } | UNSUPPORTED_CONSTRUCT -
            Body          | struct Body { uint8[kind] kind; }                 | UNSUPPORTED_CONSTRUCT kind
            Body          | struct Body { uint4 kind; }                       | LENGTH_INCONSISTENT -
            """)
    void refusesWhatItCannotEncode(String main, String definitions, String expected) {
        assertEquals(expected, failure(
                codec(main, "struct Header { uint8 kind; raw(1) data; } " + definitions), "kind=1"));
    }

    /** The bits that complete the last byte count: a header can end inside it. */
    @Test
    void acceptsAContentThatFillsTheHeader() {
        String header = "struct Header { uint8 kind; uint4 half; }";
        assertEquals("0180 | ", Message.encode(codec("Body", header + " struct Body { uint8 a; uint1 b; }"),
                "a=1, b=1"));
        WsgdCodec tooShort = codec("Body", header + " struct Body { uint8 a; }");
        EncodeException error = assertThrows(EncodeException.class, () -> Message.encode(tooShort, "a=1"));
        assertEquals(ErrorCode.LENGTH_INCONSISTENT, error.code());
        assertEquals("the content has 8 bits, and a header has at least 12", error.getMessage());
        assertTrue(error.location().isEmpty());
    }

    /**
     * A reader starts with the header, even if the main type does not hold it. A message where the header could not be
     * read is refused.
     *
     * @param last last field of the header
     * @param values the map
     * @param expected the bytes, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            string last;                     | kind=1, a=258 | `010102 | `
            string last;                     | kind=1, a=256 | `010100 | `
            string_nl last;                  | kind=1, a=266 | `01010a | `
            string(3) last;                  | kind=1, a=0   | LENGTH_INCONSISTENT -
            string(2) last;                  | kind=1, a=258 | `010102 | `
            raw(2) last;                     | kind=1, a=258 | `010102 | `
            char c; char d;                  | kind=1, a=258 | `010102 | `
            uint4 c; padding_bits p; spare s; | kind=1, a=0  | `010000 | `
            error "e"; bitfield16 { uint4 c; } d; | kind=1, a=0 | `010000 | `
            uint4 c; byte_order little_endian; uint12 d; | kind=1, a=0 | UNSUPPORTED_BYTE_ORDER -
            """)
    void refusesAMessageWithoutAWholeHeader(String last, String values, String expected) {
        WsgdCodec codec = codec("Body", "struct Header { uint8 kind; " + last + " } struct Body { uint8 kind;"
                + " uint16 a; }");
        assertEquals(expected, expected.contains(" | ") ? Message.encode(codec, values) : failure(codec, values));
        if (expected.contains(" | ")) {
            assertEquals(values, Message.decode(codec, expected.substring(0, expected.indexOf(' '))));
        }
    }

    /** Each direction has its switch. Without a direction, encoding cannot choose. */
    @Test
    void usesTheDirection() {
        WsgdCodec codec = Message.load("""
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_FROM_MAIN_TYPE Answer(kind)
                MSG_TO_MAIN_TYPE Request(kind)
                PROTO_TYPE_DEFINITIONS byte_order big_endian;
                struct Header { uint8 kind; }
                switch Request { case 1 : uint8 kind; uint16 wanted; }
                switch Answer { case 1 : uint8 kind; int8 warmth; }
                """, CodecOptions.defaults());
        ByteBuffer buffer = ByteBuffer.allocate(5);
        assertEquals(2, codec.encode(Message.values("kind=1, warmth=-1"), buffer, MessageDirection.FROM)
                .writtenBytes());
        assertEquals(3, codec.encode(Message.values("kind=1, wanted=2"), buffer, MessageDirection.TO)
                .writtenBytes());
        assertEquals(Message.bytes("01 ff 01 00 02"), buffer.flip());
        assertEquals("DIRECTION_REQUIRED -", failure(codec, "kind=1"));
    }
}
