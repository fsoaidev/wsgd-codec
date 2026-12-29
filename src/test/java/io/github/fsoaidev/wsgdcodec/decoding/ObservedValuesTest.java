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

import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Values of the messages that follow the behaviour observed in WSGD, beyond the cases of the comparison (FR-DSC-010,
 * FR-DEC-002, FR-DEC-003, FR-DEC-009, FR-DEC-025, FR-ENC-001, FR-ENC-010, FR-CFG-005, ADR 0031,
 * AMB-04, AMB-05, AMB-07, AMB-10, AMB-17, AMB-30, AMB-31, AMB-39).
 */
class ObservedValuesTest {

    /** Place of the fault, in the descriptions of the tests. */
    private static final String MARK = "»";

    /** Description whose header changes the byte order according to one of its fields. */
    private static final String CHANGING = """
            MSG_HEADER_TYPE Header
            MSG_ID_FIELD_NAME kind
            MSG_MAIN_TYPE Body
            PROTO_TYPE_DEFINITIONS
            byte_order big_endian;
            struct Header { %s uint8 kind; if (%s == 2) { byte_order little_endian; } }
            struct Body { Header h; uint16 a; }
            """;

    /**
     * Integers and texts can start inside a byte, and give the same bytes back (AMB-04).
     *
     * @param content content of the main type
     * @param message its bytes
     * @param expected its values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint4 a; byte_order little_endian; uint16 b; uint4 c; | 12 34 56 | a=1, b=17699, c=6
            uint4 a; int8 b; uint4 c;      | 1f e5       | a=1, b=-2, c=5
            uint4 a; char b; uint4 c;      | 14 15       | a=1, b=65, c=5
            uint4 a; string b; uint4 c;    | 14 14 20 05 | a=1, b='AB', c=5
            uint4 a; string(1) b; uint4 c; | 14 15       | a=1, b='A', c=5
            uint4 a; string(2) b; uint4 c; | 14 10 05    | a=1, b='A', c=5
            uint4 a; string_nl b; uint4 c; | 14 10 a5    | a=1, b='A', c=5
            uint4 a; string b; string c; uint4 d; | 10 04 10 05 | a=1, b='', c='A', d=5
            """)
    void acceptsAnyPosition(String content, String message, String expected) {
        WsgdCodec codec = Message.body("big", content);
        assertEquals(expected + " | ", Message.show(codec.decode(Message.bytes(message))));
        assertEquals(message.replace(" ", "") + " | ", Message.encode(codec, expected));
    }

    /**
     * The end of the message ends a text, with a warning. Encoding always writes the end mark (AMB-05).
     *
     * @param content content of the main type
     * @param message its bytes
     * @param expected its values, then its diagnostics
     * @param encoded bytes given back
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            string a;          | 41 42 | `a='AB' | UNTERMINATED_TEXT a@0`          | 414200
            uint8 n; string a; | 05    | `n=5, a='' | UNTERMINATED_TEXT a@8`       | 0500
            string_nl a;       | 41 0d | `a='A\r' | UNTERMINATED_TEXT a@0`         |
            uint4 n; string a; | 14 1f | `n=1, a='A' | UNTERMINATED_TEXT a@4, DISCARDED_BITS@12` | 141000
            """)
    void readsTextsUpToTheEndOfTheMessage(String content, String message, String expected, String encoded) {
        WsgdCodec codec = Message.body("big", content);
        var result = codec.decode(Message.bytes(message));
        assertEquals(expected.replace("\\r", "\r"), Message.show(result).replace("\\r", "\r"));
        assertEquals("the message ends before the end mark of the text", result.diagnostics().kept().getFirst().text());
        if (encoded == null) {
            // Followed by its line feed, the carriage return would be lost.
            assertEquals(ErrorCode.VALUE_DOES_NOT_FIT,
                    assertThrows(EncodeException.class, () -> Message.encode(codec, result.values())).code());
        } else {
            assertEquals(encoded, Message.encode(codec, result.values()).split(" ")[0]);
        }
    }

    /**
     * The order that the header leaves applies to the whole message, header included (AMB-30). When a value of the
     * header decides of it, encoding finds the order with which a reader gets the same values.
     *
     * @param values the map
     * @param message the bytes
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            h.size=258, h.kind=1, a=3 | 0102010003
            h.size=258, h.kind=2, a=3 | 0201020300
            h.size=258, h.kind=1, a=4 | 0102010004
            """)
    void findsTheOrderOfTheHeader(String values, String message) {
        WsgdCodec codec = Message.load(CHANGING.formatted("uint16 size;", "kind"), CodecOptions.defaults());
        assertEquals(values, Message.decode(codec, message));
        assertEquals(message + " | ", Message.encode(codec, values));
    }

    /** A diagnostic of the order that is tried and left does not come out, and neither does its failure. */
    @Test
    void forgetsTheOrderThatIsNotRight() {
        WsgdCodec codec = Message.load(CHANGING.formatted("uint16 size;", "kind"), CodecOptions.defaults());
        assertEquals("0201020300 | UNUSED_KEY b@-", Message.encode(codec, "h.size=258, h.kind=2, a=3, b=1"));
        EncodeException error = assertThrows(EncodeException.class,
                () -> Message.encode(codec, "h.size=258, h.kind=2, a=70000"));
        assertEquals(ErrorCode.VALUE_DOES_NOT_FIT, error.code());
        assertEquals("a", error.key().orElseThrow());
    }

    /** With some values, no order suits: whatever the bytes, a reader gets something else. */
    @Test
    void refusesAHeaderThatContradictsItself() {
        WsgdCodec codec = Message.load(CHANGING.formatted("uint16 size;", "size"), CodecOptions.defaults());
        assertEquals("0001010003 | ", Message.encode(codec, "h.size=1, h.kind=1, a=3"));
        // In big endian, a reader sees 2 and goes to little endian. In little endian, it sees 512 and stays in big.
        EncodeException error = assertThrows(EncodeException.class,
                () -> Message.encode(codec, "h.size=2, h.kind=1, a=3"));
        assertEquals(ErrorCode.UNSUPPORTED_CONSTRUCT, error.code());
        assertEquals("a header whose byte order depends on this order itself is not supported yet",
                error.getMessage());
    }

    /**
     * A field of several bytes that can come before any byte order is reported once, at its place (AMB-10).
     *
     * @param definitions the definitions, where a mark precedes the field
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "struct Body { uint8 a; »uint16 b; uint32 c; }",
        "struct Body { »uint12 b; }",
        "struct Body { »float32[2] b; }",
        "struct Body { uint16{byte_order=big_endian} a; »uint16 b; }",
        "enum16 Big { one 1 } struct Body { »Big b; }",
        "enum16 Big { one 1 } alias Other Big; struct Body { »Other b; }",
        "alias Pair uint16[2]; struct Body { »Pair b; }",
        "bitfield16 Bits { uint4 x; } struct Body { »Bits b; }",
        "struct Body { »bitfield16 { uint4 x; } b; }",
        "struct Body { struct { »uint16 b; } a; }",
        "struct Row { »uint16 b; } struct Body { Row r; }",
        "struct Row { »uint16 b; } alias Rows Row[2]; struct Body { Rows r; }",
        "struct Later; struct Body { uint8 n; if (n) { Later l; } } struct Later { »uint16 b; }",
        "struct Body { uint8 n; if (n) { byte_order big_endian; } »uint16 b; }",
        "struct Body { uint8 n; if (n) { byte_order big_endian; } else { uint8 c; } »uint16 b; }",
        "struct Body { uint8 n; if (n) { »uint16 b; } else { byte_order big_endian; } }",
        "struct Body { uint8 n; if (n) { byte_order big_endian; } else { »uint16 b; } }",
        "struct Body { uint8 n; while (n) { byte_order big_endian; set n = 0; } »uint16 b; }",
        "struct Body { uint8 n; while (n) { »uint16 b; } }",
        "struct Body { uint8 n; switch (n) { case 1 : byte_order big_endian; } »uint16 b; }",
        "struct Body { uint8 n; switch (n) { case 1 : byte_order big_endian; default : uint8 c; } »uint16 b; }",
        "struct Body { uint8 n; switch_expr { case (n) : »uint16 b; default : } }",
        "switch Any { case 1 : »uint16 b; } struct Body { uint8 n; Any(n) a; }"
    })
    void reportsFieldsBeforeAnyOrder(String definitions) {
        List<Diagnostic> kept = Message.codec(definitions.replace(MARK, "")).loadDiagnostics().kept();
        assertEquals(List.of(DiagnosticCode.BYTE_ORDER_NOT_STATED), kept.stream().map(Diagnostic::code).toList());
        assertEquals("a message can hold this field before any byte order: little endian is assumed",
                kept.getFirst().text());
        assertEquals(Message.FIRST_LINES + 1, kept.getFirst().location().orElseThrow().line());
        assertEquals(definitions.indexOf(MARK) + 1, kept.getFirst().location().orElseThrow().column());
    }

    /**
     * Nothing is reported when the order cannot matter, or is always known.
     *
     * @param definitions the definitions
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "struct Body { uint8 a; bool1 b; char c; string d; raw(4) e; bitfield8 { uint4 x; } f; }",
        "byte_order little_endian; struct Body { uint16 b; }",
        "struct Body { byte_order big_endian; uint16 b; }",
        "struct Body { uint16{byte_order=big_endian} b; }",
        "struct Row { uint16 b; } struct Body { Row{byte_order=big_endian} r; }",
        "struct Row { uint16 b; } struct Body { byte_order big_endian; Row r; }",
        "struct Start { byte_order big_endian; } struct Body { Start s; uint16 b; }",
        "struct Body { uint8 n; if (n) { byte_order big_endian; } else { byte_order little_endian; } uint16 b; }",
        "struct Body { uint8 n; switch (n) { case 1 : byte_order big_endian; default : byte_order little_endian; }"
            + " uint16 b; }",
        "struct Unused { uint16 b; } struct Body { uint8 n; }"
    })
    void acceptsAKnownOrder(String definitions) {
        assertEquals("", Message.show(Message.codec(definitions).loadDiagnostics()));
    }

    /**
     * The header comes first, then each main type. An order set by the header is enough for both sides.
     *
     * @param header content of the header
     * @param line line of the diagnostic, or 0 if there is none
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint16 kind;                         | 6
            uint8 kind;                          | 8
            uint8 kind; byte_order big_endian;   | 0
            """)
    void startsWithTheHeader(String header, int line) {
        List<Diagnostic> kept = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\n"
                + "MSG_FROM_MAIN_TYPE From\nMSG_TO_MAIN_TYPE To\nPROTO_TYPE_DEFINITIONS\nstruct Header { " + header
                + " }\nstruct From { uint8 a; }\nstruct To { uint16 b; }", CodecOptions.defaults())
                .loadDiagnostics().kept();
        assertEquals(line, kept.isEmpty() ? 0 : kept.getFirst().location().orElseThrow().line());
    }

    /** The no-statement value of an enum has no effect, and is reported (AMB-07). */
    @Test
    void ignoresTheNoStatementValueOfAnEnum() {
        WsgdCodec codec = Message.codec("enum8 Kind { one 1 }\nstruct Body { Kind{ns=1} a; Kind{ns=9} b; }");
        assertEquals("a='one', b=9 | UNKNOWN_ENUM_VALUE b@8", Message.show(codec.decode(Message.bytes("01 09"))));
        assertEquals("0001 | INVALID_DEFAULT a@0", Message.encode(codec, "b='one'"));
        List<Diagnostic> kept = codec.loadDiagnostics().kept();
        assertEquals(List.of(DiagnosticCode.IGNORED_SPECIFICATION, DiagnosticCode.IGNORED_SPECIFICATION),
                kept.stream().map(Diagnostic::code).toList());
        assertEquals("'ns' has no effect on an enum", kept.getFirst().text());
        assertEquals("struct Body { Kind{".length() + 1, kept.getFirst().location().orElseThrow().column());
    }

    /** The ranges of an enum are those of its number, in both directions (AMB-31). */
    @Test
    void checksTheRangesOfAnEnum() {
        WsgdCodec codec = Message.codec("enum8 Kind { one 1 two 2 } struct Body { Kind{max=1} a; }");
        assertEquals("a='one' | ", Message.show(codec.decode(Message.bytes("01"))));
        assertEquals("a='two' | VALUE_OUT_OF_RANGE a@0", Message.show(codec.decode(Message.bytes("02"))));
        assertEquals("01 | ", Message.encode(codec, "a='one'"));
        assertEquals(ErrorCode.VALUE_OUT_OF_RANGE,
                assertThrows(EncodeException.class, () -> Message.encode(codec, "a='two'")).code());
    }

    /** The ranges of an alias hide those of the field, which are reported (AMB-39). */
    @Test
    void keepsTheRangesOfTheAlias() {
        for (String alias : List.of("alias Small uint8{max=4};", "alias Tiny uint8{max=4}; alias Small Tiny;")) {
            WsgdCodec codec = Message.codec(alias + "\nstruct Body { Small{max=9} a; Small b; }");
            assertEquals("a=4, b=4 | ", Message.show(codec.decode(Message.bytes("04 04"))));
            assertEquals("a=7, b=4 | VALUE_OUT_OF_RANGE a@0", Message.show(codec.decode(Message.bytes("07 04"))));
            assertEquals(ErrorCode.VALUE_OUT_OF_RANGE,
                    assertThrows(EncodeException.class, () -> Message.encode(codec, "a=7, b=4")).code());
            List<Diagnostic> kept = codec.loadDiagnostics().kept();
            assertEquals(List.of(DiagnosticCode.IGNORED_SPECIFICATION), kept.stream().map(Diagnostic::code).toList());
            assertEquals("these ranges have no effect: those of the alias apply", kept.getFirst().text());
        }
    }

    /** The mark that some editors write before a text in UTF-8 is skipped, whatever the charset (AMB-17). */
    @Test
    void skipsTheMarkOfAFile() {
        for (Charset charset : List.of(
                StandardCharsets.ISO_8859_1, StandardCharsets.UTF_8, Charset.forName("windows-1252"))) {
            assertEquals("a=1", Message.decode(Message.load("\ufeffMSG_HEADER_TYPE Body\nMSG_ID_FIELD_NAME a\n"
                    + "MSG_MAIN_TYPE Body\nPROTO_TYPE_DEFINITIONS struct Body { uint8 a; }",
                    CodecOptions.defaults().withDescriptionCharset(charset)), "01"));
        }
    }

    /** By default, a text of the description is compared with the message byte by byte (AMB-17). */
    @Test
    void comparesTextsByteByByte() {
        String content = "struct Body { string s; if (s == \"\u00e9\") { uint8 a; } }";
        assertEquals("s='\u00c3\u00a9', a=5", Message.decode(Message.codec(content), "c3 a9 00 05"));
        CodecOptions wide = CodecOptions.defaults().withDescriptionCharset(StandardCharsets.UTF_8)
                .withStringCharset(StandardCharsets.UTF_8);
        assertEquals("s='\u00e9', a=5", Message.decode(Message.codec(content, wide), "c3 a9 00 05"));
    }
}
