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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.fsoaidev.wsgdcodec.api.DescriptionException;
import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.MessageDirection;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Reserved key of the message identifier, in both directions (FR-MAP-001, FR-MAP-006, FR-MAP-009, FR-DEC-004,
 * FR-ENC-022, ADR 0032).
 */
class IdentifierKeyTest {

    /** Start of the descriptions. */
    private static final String START = "MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\n%s\n"
            + "PROTO_TYPE_DEFINITIONS byte_order big_endian; enum8 Kind { climate 1 door 2 }\n";

    /**
     * Loads a description.
     *
     * @param main value of the setting of the main type
     * @param definitions the definitions
     * @return the codec
     */
    private static WsgdCodec codec(String main, String definitions) {
        return Message.load(START.formatted("MSG_MAIN_TYPE " + main) + definitions, CodecOptions.defaults());
    }

    /**
     * Checks that a map is refused.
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
     * The global data are not in the map, so a field called {@code global} keeps its key, and is found when encoding.
     * Found by fuzzing.
     *
     * @param content fields of the content
     * @param message the bytes
     * @param expected the map
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 global; uint8 b;             | 0102   | @id=1, global=1, b=2
            uint8 global; uint8 global;        | 0102   | @id=1, global=1, global#2=2
            raw(0) global; uint8 global;       | 01     | @id=1, global=<>, global#2=1
            struct { uint8 count; } global;    | 01     | @id=1, global.count=1
            """)
    void doesNotCountTheNameOfTheGlobalData(String content, String message, String expected) {
        WsgdCodec codec = Message.load(START.formatted("MSG_MAIN_TYPE Any(kind)\nGLOBAL_DATA_TYPE Shared")
                + "struct Shared { var uint8 count = 1; } struct Header { uint8 kind; }"
                + " switch Any { case 1 : " + content + " }", CodecOptions.defaults());
        assertEquals(expected + " | ", Message.show(codec.decode(Message.bytes(message))));
        assertEquals(message + " | ", Message.encode(codec, codec.decode(Message.bytes(message)).values()));
    }

    /**
     * The key comes first, and holds the value of the field that chooses. The map gives the same bytes, with the key
     * of this field or without it.
     *
     * @param header content of the header
     * @param cases cases of the main type
     * @param message the bytes
     * @param values the values
     * @param own key of the identifier in this message
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            Kind kind; | case 1 : Header h; uint8 a; case 2 : Header hdr; uint8 b; | 01 05 \
            | @id='climate', h.kind='climate', a=5 | h.kind
            Kind kind; | case 1 : Header h; uint8 a; case 2 : Header hdr; uint8 b; | 02 05 \
            | @id='door', hdr.kind='door', b=5 | hdr.kind
            uint8 kind; | case 1 : Header h; default : Header d; uint8 x; | 09 05 | @id=9, d.kind=9, x=5 | d.kind
            bitfield8 { uint3 low; uint5 kind; } b; | case 2 : Header h; | 13 | @id=2, h.b.low=3, h.b.kind=2 | h.b.kind
            struct { uint8 n; uint8 kind; } s; | case 2 : Header h; | 07 02 | @id=2, h.s.n=7, h.s.kind=2 | h.s.kind
            string s; uint8 kind; | case 2 : Header h; | 41 42 00 02 | @id=2, h.s='AB', h.kind=2 | h.kind
            uint8 n; if (n) { uint8 o; } uint8 kind; | case 2 : Header h; | 01 09 02 \
            | @id=2, h.n=1, h.o=9, h.kind=2 | h.kind
            uint8 n; if (n) { uint8 o; } uint8 kind; | case 2 : Header h; | 00 02 | @id=2, h.n=0, h.kind=2 | h.kind
            string kind; | case "AB" : Header h; uint8 a; | 41 42 00 05 | @id='AB', h.kind='AB', a=5 | h.kind
            uint8 kind; if (kind == 2) { uint16 more; } | case 2 : Header h; | 02 00 05 \
            | @id=2, h.kind=2, h.more=5 | h.kind
            """)
    void namesTheMessage(String header, String cases, String message, String values, String own) {
        WsgdCodec codec = codec("Any(kind)", "struct Header { " + header + " } switch Any { " + cases + " }");
        assertEquals(values, Message.decode(codec, message));
        String expected = message.replace(" ", "") + " | ";
        assertEquals(expected, Message.encode(codec, values));
        Map<String, Object> without = new LinkedHashMap<>(Message.values(values));
        without.remove(own);
        assertEquals(expected, Message.encode(codec, without));
        without.remove("@id");
        assertEquals(ErrorCode.IDENTIFIER_REQUIRED,
                assertThrows(EncodeException.class, () -> Message.encode(codec, without)).code());
    }

    /**
     * Only one field of the header gives the key, whatever the form of the choice.
     *
     * @param main value of the setting
     * @param first the first value of the map
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Any(kind)            | @id=1
            Any(h.kind)          | @id=1
            Any(sub - 1)         | @id=2
            Any(kind & 15)       | @id=1
            Any(kind + kind - 1) | @id=1
            Any(rows[1] - 3)     | @id=4
            Any(kind + sub - 2)  | a.h.kind=1
            Any(rows[kind] - 3)  | a.h.kind=1
            Any(v)               | a.h.kind=1
            Any(1)               | a.h.kind=1
            Rule                 | @id=1
            Two                  | a.h.kind=1
            Late                 | a.h.kind=1
            None                 | a.h.kind=1
            Body                 | a.h.kind=1
            """)
    void needsOneField(String main, String first) {
        WsgdCodec codec = codec(main, """
                struct Header { struct { uint8 kind; uint8 sub; uint8[2] rows; } h; var uint8 v = 1;
                if (kind == 9) { uint8 late; } }
                switch Any { case 1 : Header a; }
                switch_expr Rule { case (kind == 1) : Header a; case (kind > 1 || kind == 0) : Header b; }
                switch_expr Two { case (kind == 1) : Header a; case (sub == 1) : Header b; }
                switch_expr Late { case (kind == 1) : Header a; case (late == 1) : Header b; }
                switch_expr None { case (1 == 1) : Header a; }
                struct Body { Header a; }
                """);
        assertEquals(first, Message.decode(codec, "01 02 03 04").split(", ")[0]);
        assertEquals(first.startsWith("@id"), codec.decode(Message.bytes("01 02 03 04")).values().containsKey("@id"));
    }

    /** Each side can choose in its own way: with one field, or with two. */
    @Test
    void countsTheFieldsOfEachDirection() {
        WsgdCodec codec = Message.load(START.formatted("MSG_FROM_MAIN_TYPE Any(kind)\nMSG_TO_MAIN_TYPE Any(kind + sub)")
                + "struct Header { uint8 kind; uint8 sub; } switch Any { default : Header h; }",
                CodecOptions.defaults());
        Map<String, Object> from = codec.decode(Message.bytes("01 02"), MessageDirection.FROM).values();
        assertEquals("@id=1, h.kind=1, h.sub=2", Message.show(from));
        ByteBuffer buffer = ByteBuffer.allocate(2);
        codec.encode(from, buffer, MessageDirection.FROM);
        assertEquals(Message.bytes("01 02"), buffer.flip());
        Map<String, Object> to = codec.decode(Message.bytes("01 02"), MessageDirection.TO).values();
        assertFalse(to.containsKey("@id"));
        assertEquals(ErrorCode.UNSUPPORTED_CONSTRUCT, assertThrows(EncodeException.class,
                () -> codec.encode(from, buffer.clear(), MessageDirection.TO)).code());
    }

    /** What the field reports is told once, with its own key. */
    @Test
    void reportsTheFieldOnce() {
        WsgdCodec codec = codec("Any(kind)", "struct Header { Kind kind; } switch Any { default : Header h; }");
        assertEquals("@id=7, h.kind=7 | UNKNOWN_ENUM_VALUE h.kind@0",
                Message.show(codec.decode(Message.bytes("07"))));
        assertEquals("07 | UNKNOWN_ENUM_VALUE h.kind@0", Message.encode(codec, "@id=7, h.kind=7"));
    }

    /** With a calculated choice, the whole field is written, and another value of the same case is refused. */
    @Test
    void writesTheWholeField() {
        WsgdCodec codec = codec("Any(kind & 15)", "struct Header { uint8 kind; } switch Any { case 1 : Header h; }");
        assertEquals("f1 | ", Message.encode(codec, "@id=241"));
        assertEquals("IDENTIFIER_REQUIRED h.kind", failure(codec, "@id=241, h.kind=1"));
        assertEquals("@id=241, h.kind=241", Message.decode(codec, "f1"));
    }

    /** A boolean of the content tells less than the identifier: the bits are those of the key (FR-ENC-020). */
    @Test
    void keepsTheBitsThatABooleanHides() {
        WsgdCodec codec = codec("Any(kind)", "struct Header { uint8 kind; } switch Any { default : bool8 a; }");
        assertEquals("@id=5, a=true", Message.decode(codec, "05"));
        assertEquals("05 | ", Message.encode(codec, "@id=5, a=true"));
        assertEquals("IDENTIFIER_REQUIRED a", failure(codec, "@id=5, a=false"));
    }

    /** A text can be the identifier: the two keys must hold the same one. */
    @Test
    void comparesTexts() {
        WsgdCodec codec = codec("Any(kind)", "struct Header { string(3) kind; } switch Any { default : Header h; }");
        assertEquals("414200 | ", Message.encode(codec, "@id='AB', h.kind='AB'"));
        assertEquals("IDENTIFIER_REQUIRED h.kind", failure(codec, "@id='AB', h.kind='AC'"));
        assertEquals("VALUE_DOES_NOT_FIT @id", failure(codec, "@id='ABCD'"));
    }

    /** The key matches nothing if no message has to be chosen, and any other reserved key matches nothing. */
    @Test
    void reportsUselessReservedKeys() {
        WsgdCodec plain = codec("Header", "struct Header { uint8 kind; }");
        assertEquals("01 | UNUSED_KEY @id@-", Message.encode(plain, "@id=1, kind=1"));
        WsgdCodec codec = codec("Any(kind)", "struct Header { uint8 kind; } switch Any { default : Header h; }");
        assertEquals("01 | UNUSED_KEY @other@-", Message.encode(codec, "@id=1, @other=1"));
    }

    /** A switch inside a structure is not a main type: its identifier is an ordinary field, 0 if it is missing. */
    @Test
    void leavesTheOtherSwitchesAlone() {
        WsgdCodec codec = codec("Body", "struct Header { uint8 kind; } switch Any { case 1 : uint8 a; default : }"
                + " struct Body { Header h; Any(h.kind) any; }");
        assertEquals("h.kind=1, any.a=5", Message.decode(codec, "01 05"));
        assertEquals("00 | ", Message.encode(codec, ""));
    }

    /**
     * No name of a description can hold the sign of the reserved keys.
     *
     * @param definitions the definitions
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "struct Body { uint8 @id; }", "struct Body { uint8 a@b; }", "struct Body { uint8 a@; }",
        "struct Body { struct { uint8 a; } @id; }", "struct Body { bitfield8 { uint4 @id; } b; }",
        "struct Body { var uint8 @id = 1; }", "struct @id { uint8 a; } struct Body { uint8 a; }"
    })
    void refusesTheSignInNames(String definitions) {
        assertEquals(ErrorCode.SYNTAX_ERROR,
                assertThrows(DescriptionException.class, () -> Message.codec(definitions)).code());
    }
}
