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

import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * A command {@code byte_order} applies from its place, and never to what comes before it, in both readings of the
 * header (FR-DEC-003, FR-DEC-004, FR-MAP-009, FR-ENC-001, FR-ENC-014, ADR 0006, AMB-30). Little endian by default.
 */
class ByteOrderScopeTest {

    /** Largest number of commands of a header that depend on each other. */
    private static final int LARGEST_CHAIN = 7;

    /**
     * Loads a description.
     *
     * @param settings settings of the main type, and others
     * @param definitions the definitions
     * @return the codec
     */
    private static WsgdCodec codec(String settings, String definitions) {
        return Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\n" + settings
                + "\nPROTO_TYPE_DEFINITIONS\n" + definitions, CodecOptions.defaults());
    }

    /**
     * Checks both directions.
     *
     * @param codec the codec
     * @param message the bytes
     * @param values the values
     */
    private static void check(WsgdCodec codec, String message, String values) {
        assertEquals(values, Message.decode(codec, message));
        assertEquals(message.replace(" ", "") + " | ", Message.encode(codec, values));
    }

    /**
     * The header is at the start of the content, and its fields have the same value in both readings.
     *
     * @param header content of the header
     * @param message the bytes, which end with a {@code uint16}
     * @param values the values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint16 kind; byte_order big_endian;                                | 01 00 00 01 | h.kind=1, y=1
            uint16 seq; byte_order big_endian; uint16 kind; \
            | 05 00 00 01 00 01 | h.seq=5, h.kind=1, y=1
            bitfield16 { uint4 lo; uint12 kind; } f; byte_order big_endian;    | 13 00 00 01 | h.f.lo=3, h.f.kind=1, y=1
            uint16 kind; uint8 e; if (e == 1) { byte_order big_endian; }       | 01 00 01 00 01 | h.kind=1, h.e=1, y=1
            uint16 kind; uint8 e; if (e == 1) { byte_order big_endian; }       | 01 00 00 01 00 | h.kind=1, h.e=0, y=1
            uint8 e; if (e == 1) { byte_order big_endian; } uint16 kind;       | 01 00 01 00 01 | h.e=1, h.kind=1, y=1
            uint8 e; if (e == 1) { byte_order big_endian; } uint16 kind;       | 00 01 00 01 00 | h.e=0, h.kind=1, y=1
            byte_order big_endian; uint16 kind;                                | 00 01 00 01 | h.kind=1, y=1
            uint16 kind; byte_order big_endian; uint16 a; byte_order little_endian; \
            | 01 00 00 02 03 00 | h.kind=1, h.a=2, y=3
            uint16 kind; uint16{byte_order=big_endian} a; uint16 b; \
            | 01 00 00 02 03 00 04 00 | h.kind=1, h.a=2, h.b=3, y=4
            uint16 kind; struct { uint16 a; byte_order big_endian; uint16 b; } s; \
            | 01 00 02 00 00 03 00 04 | h.kind=1, h.s.a=2, h.s.b=3, y=4
            Sub{byte_order=big_endian} s; uint16 kind;     | 00 02 03 00 01 00 04 00 | h.s.a=2, h.s.b=3, h.kind=1, y=4
            """)
    void keepsTheValuesOfTheHeader(String header, String message, String values) {
        String definitions = "struct Sub { uint16 a; byte_order little_endian; uint16 b; } struct Header { " + header
                + " } struct Body { Header h; uint16 y; } switch Any { case 1 : Header h; uint16 y; }";
        check(codec("MSG_MAIN_TYPE Any(kind)", definitions), message, "@id=1, " + values);
        check(codec("MSG_MAIN_TYPE Body", definitions), message, values);
    }

    /**
     * Without the header, the content repeats its commands at the same places, until it has its own (AMB-30).
     *
     * @param header content of the header
     * @param content the content
     * @param message the bytes
     * @param values the values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint16 kind; byte_order big_endian; | uint16 k; uint16 y; | 01 00 00 01 | k=1, y=1
            uint16 kind; byte_order big_endian; | byte_order little_endian; uint16 k; uint16 y; | 01 00 01 00 | k=1, y=1
            uint16 kind; byte_order big_endian; | uint16 k; uint16 y; byte_order little_endian; uint16 z; \
            | 01 00 00 01 01 00 | k=1, y=1, z=1
            uint16 kind; byte_order big_endian; | uint16 k; uint16{byte_order=little_endian} y; uint16 z; \
            | 01 00 01 00 00 01 | k=1, y=1, z=1
            uint16 kind; byte_order big_endian; | Row{byte_order=little_endian} r; uint16 z; \
            | 01 00 02 00 00 03 | r.a=1, r.b=2, z=3
            uint16 kind; byte_order big_endian; | Header{byte_order=little_endian} h; uint16 z; \
            | 01 00 00 03 | h.kind=1, z=3
            uint16 kind; byte_order big_endian; uint16 a; byte_order little_endian; \
            | uint16 k; uint16 b; uint16 c; | 01 00 00 02 03 00 | k=1, b=2, c=3
            uint16 kind; string s; byte_order big_endian; | uint16 k; string t; uint16 y; \
            | 01 00 41 00 00 01 | k=1, t='A', y=1
            uint16 kind; string s; byte_order big_endian; | uint16 k; uint16 t; uint16 y; \
            | 01 00 41 00 00 01 | k=1, t=65, y=1
            uint16 kind; uint8 e; if (e == 1) { byte_order big_endian; } | uint16 k; uint8 f; uint16 y; \
            | 01 00 01 00 01 | k=1, f=1, y=1
            uint16 kind; uint8 e; if (e == 1) { byte_order big_endian; } | uint16 k; uint8 f; uint16 y; \
            | 01 00 00 01 00 | k=1, f=0, y=1
            """)
    void repeatsTheCommandsOfTheHeader(String header, String content, String message, String values) {
        String definitions = "struct Header { " + header + " } struct Row { uint16 a; uint16 b; } struct Body { "
                + content + " } switch Any { case 1 : " + content + " }";
        check(codec("MSG_MAIN_TYPE Any(kind)", definitions), message, "@id=1, " + values);
        check(codec("MSG_MAIN_TYPE Body", definitions), message, values);
    }

    /** The other forms of the main type, and of the first order. */
    @Test
    void acceptsTheOtherForms() {
        check(codec("MSG_MAIN_TYPE Header", "struct Header { uint16 kind; byte_order big_endian; uint16 c; }"),
                "01 00 00 01", "kind=1, c=1");
        check(codec("MSG_MAIN_TYPE Body", "byte_order big_endian; struct Header { uint16 kind;"
                + " byte_order little_endian; } struct Body { Header h; uint16 y; }"), "00 01 01 00", "h.kind=1, y=1");
        check(codec("MSG_MAIN_TYPE Any(kind)", "struct Header { uint8 kind; uint16 a; byte_order big_endian; }"
                + " switch Any { case 1 : Header h; uint16 y; Header g; uint16 z; }"),
                "01 05 00 00 01 02 00 06 00 01", "@id=1, h.kind=1, h.a=5, y=1, g.kind=2, g.a=6, z=1");
        // A value that starts before the command keeps its order, even if it ends after it.
        check(codec("MSG_MAIN_TYPE Body", "struct Header { uint8 kind; byte_order big_endian; uint8 a; }"
                + " struct Body { uint16 x; uint16 y; }"), "01 00 00 01", "x=1, y=1");
        // An alias can give its order to the whole message: the commands of the header do not change it.
        check(codec("MSG_MAIN_TYPE Turned(kind)", "struct Header { uint16 kind; byte_order big_endian; }"
                + " switch Any { case 1 : uint16{byte_order=little_endian} k; uint16 y; }"
                + " alias Turned Any{byte_order=little_endian};"), "01 00 01 00", "@id=1, k=1, y=1");
    }

    /** The total length can be before the command, or after it, and after a text. */
    @Test
    void writesTheTotalLength() {
        String settings = "MSG_TOTAL_LENGTH size\nMSG_MAIN_TYPE Any(kind)";
        String content = " switch Any { case 1 : Header h; uint16 y; case 2 : uint16 a; uint16 b; uint16 c; }";
        WsgdCodec before = codec(settings,
                "struct Header { uint16 size; byte_order big_endian; uint16 kind; }" + content);
        check(before, "06 00 00 01 00 01", "@id=1, h.size=6, h.kind=1, y=1");
        assertEquals("060000010001 | ", Message.encode(before, "@id=1, y=1"));
        assertEquals("060000020003 | ", Message.encode(before, "@id=2, c=3"));
        WsgdCodec after = codec(settings,
                "struct Header { uint16 kind; string s; byte_order big_endian; uint16 size; }" + content);
        assertEquals("0100410000080001 | ", Message.encode(after, "@id=1, h.s='A', y=1"));
        assertEquals("@id=1, h.kind=1, h.s='A', h.size=8, y=1", Message.decode(after, "01 00 41 00 00 08 00 01"));
    }

    /** The bits of the identifier are those of the header, whatever the order of the content. */
    @Test
    void readsTheIdentifierOnce() {
        WsgdCodec codec = codec("MSG_MAIN_TYPE Any(kind)", "enum16 Kind { one 1 } struct Header { uint16 kind;"
                + " byte_order big_endian; } switch Any { case 1 : byte_order big_endian; Kind k; uint16 y; }");
        // The bytes 01 00 are 256 in big endian: the content reads another number, on the same bits.
        assertEquals("@id=1, k=256, y=2", Message.decode(codec, "01 00 00 02"));
        assertEquals("01000002 | UNKNOWN_ENUM_VALUE k@0", Message.encode(codec, "@id=1, k=256, y=2"));
        assertEquals("01000002 | UNKNOWN_ENUM_VALUE k@0", Message.encode(codec, "@id=1, y=2"));
    }

    /** The header that a reader finds can hold another identifier of the same case: also refused (FR-ENC-022). */
    @Test
    void refusesAnotherIdentifierOfTheSameCase() {
        WsgdCodec codec = codec("MSG_MAIN_TYPE Any(kind)", "byte_order big_endian; struct Header { uint16 n;"
                + " if (n == 1) { uint8 pad; } uint8 kind; }"
                + " switch Any { default : byte_order little_endian; Header h; }");
        // The header alone is read with n = 256, so without a pad: the identifier is the byte that follows n.
        assertEquals("01000303 | ", Message.encode(codec, "@id=3, h.n=1, h.pad=3"));
        EncodeException error = assertThrows(EncodeException.class,
                () -> Message.encode(codec, "@id=3, h.n=1, h.pad=2"));
        assertEquals("IDENTIFIER_REQUIRED @id", error.code() + " " + error.key().orElseThrow());
    }

    /**
     * Each command can depend on a value that the previous one changes. The message is then written again, a limited
     * number of times.
     */
    @Test
    void limitsTheCommandsThatDependOnEachOther() {
        assertEquals("010000010100 | UNUSED_KEY none@-", Message.encode(chain(2), "v0=1, v1=1, v2=1, none=1"));
        // Written three times, reported once.
        assertEquals("01000001010005 | REPORTED_BY_DESCRIPTION@48",
                Message.encode(chain(2, " error \"e\"; uint8 last; }"), "v0=1, v1=1, v2=1, last=5"));
        StringBuilder values = new StringBuilder("v0=1");
        StringBuilder message = new StringBuilder("0100");
        for (int index = 1; index <= LARGEST_CHAIN; index++) {
            values.append(", v").append(index).append("=1");
            message.append(index % 2 == 0 ? "0100" : "0001");
        }
        check(chain(LARGEST_CHAIN), message.toString(), values.toString());
        EncodeException error = assertThrows(EncodeException.class,
                () -> Message.encode(chain(LARGEST_CHAIN + 1), values + ", v8=1, none=1"));
        assertEquals(ErrorCode.UNSUPPORTED_CONSTRUCT, error.code());
        assertEquals("a header whose conditions change the byte order so many times is not supported yet",
                error.getMessage());
        // A failure gives the diagnostics that precede it, once.
        EncodeException wrong = assertThrows(EncodeException.class,
                () -> Message.encode(chain(1, " error \"e\"; uint8 last; }"), "v0=1, v1=300, last=300"));
        assertEquals("VALUE_DOES_NOT_FIT last", wrong.code() + " " + wrong.key().orElseThrow());
        assertEquals("REPORTED_BY_DESCRIPTION@32", Message.show(wrong.diagnostics()));
    }

    /**
     * Makes a header where each value of 1 changes the order of the next one, and a content without this header.
     *
     * @param count number of commands
     * @return the codec
     */
    private static WsgdCodec chain(int count) {
        return chain(count, " }");
    }

    /**
     * Makes the same header, with an end for the content.
     *
     * @param count number of commands
     * @param end end of the content
     * @return the codec
     */
    private static WsgdCodec chain(int count, String end) {
        StringBuilder header = new StringBuilder();
        StringBuilder content = new StringBuilder();
        for (int index = 0; index < count; index++) {
            header.append("uint16 k%1$d; if (k%1$d == 1) { byte_order %2$s_endian; } "
                    .formatted(index, index % 2 == 0 ? "big" : "little"));
            content.append("uint16 v").append(index).append("; ");
        }
        return codec("MSG_MAIN_TYPE Body", "struct Header { " + header
                + "raw(0) kind; } struct Body { " + content + "uint16 v" + count + ";" + end);
    }
}
