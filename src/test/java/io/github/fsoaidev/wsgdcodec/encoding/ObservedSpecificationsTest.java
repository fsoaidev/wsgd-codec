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

import io.github.fsoaidev.wsgdcodec.api.DecodeResult;
import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Specifications, literals and arrays that follow what WSGD does, in both directions (FR-DSC-010, FR-DEC-007,
 * FR-DEC-009, FR-DEC-012, FR-DEC-013, FR-ENC-003, ADR 0017, ADR 0031).
 */
class ObservedSpecificationsTest {

    /** Definitions that the contents can use. */
    private static final String TYPES = """
            byte_order big_endian;
            enum8 Kind { none 0 rain 1 snow 2 }
            struct Point { uint8 x; }
            bitfield8 Bits { uint4 low; uint4 high; }
            """;

    /**
     * The contents give these values, and the same bytes back.
     *
     * @param content content of the main type
     * @param message its bytes
     * @param expected its values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            var int64 a = 010; var int64 b = -017; var int64 c = 00; var int64 d = 0x10; uint8 z; | 09 \
            | a=8, b=-15, c=0, d=16, z=9
            var int64 a = 0777777777777777777777; uint8 z; | 09 | a=9223372036854775807, z=9
            uint8{q=010:ns=012} a; uint8{q=010:ns=012} b; raw(02) c; | 01 0a 05 06 | a=8, b=null, c=<0506>
            uint8 k; switch (k) { case 010 : uint8 a; case 10 : uint8 b; } | 08 07 | k=8, a=7
            var string a = 'x'; var string b = 'say "x"'; var string c = "it's"; uint8 z; | 09 \
            | a='x', b='say "x"', c='it's', z=9
            var int8 a = 'A' == "A"; var string b = ''; uint8 z; | 09 | a=1, b='', z=9
            uint8[2][3] v; var int16 a = v[1][0] * 100 + v[0][1]; | 01 02 03 04 05 06 \
            | v[0][0]=1, v[1][0]=2, v[0][1]=3, v[1][1]=4, v[0][2]=5, v[1][2]=6, a=203
            uint8[2][1][2] v; | 01 02 03 04 | v[0][0][0]=1, v[1][0][0]=2, v[0][0][1]=3, v[1][0][1]=4
            struct { uint8 x; }[2][2] p; | 01 02 03 04 | p[0][0].x=1, p[1][0].x=2, p[0][1].x=3, p[1][1].x=4
            bitfield8 { uint8 x; }[2][2] p; | 01 02 03 04 | p[0][0].x=1, p[1][0].x=2, p[0][1].x=3, p[1][1].x=4
            uint8[0][2] v; uint8 z; | 05 | z=5
            uint8{ns=5} a; var int64 b = a; var int64 c = a + 1; var int8 d = (a); var int8 e = 1 ? a : 0; \
            var int8 f = b; | 05 | a=null, b=null, c=6, d=null, e=null, f=null
            uint8{ns=5} a; var int64 b = 0; set b = a; var int64 c = b; | 05 | a=null, b=0, c=null
            uint8{ns=5} a; var int64 b = 0; set b = a; set b = b + 0; var int64 c = b; | 05 | a=null, b=0, c=5
            uint8{ns=5} a; var int64{q=3} b = a; if (b == 5) { uint8 c; } | 05 07 | a=null, b=null, c=7
            uint8{ns=5} a; var int8 b = -a; var int8 c = +a; | 05 | a=null, b=-5, c=5
            string{ns="ab"} a; var string b = a; if (b == "ab") { uint8 c; } | 61 62 00 07 | a=null, b=null, c=7
            string{ns="ab"} a; | 61 00 | a='a'
            string(3){ns="ab"} a; | 61 62 00 | a=null
            string(3){ns="ab"} a; | 61 62 63 | a='abc'
            string_nl{ns="ab"} a; | 61 62 0a | a=null
            var string{ns="ab"} a = "ab"; var string{ns="ab"} b = "abc"; uint8 z; | 09 | a=null, b='abc', z=9
            string{ns=""} a; | 00 | a=''
            uint8{ns=5}[2] a; | 05 06 | a[0]=null, a[1]=6
            float32{ns=2.5} a; float64{ns=0.1} b; | 40 20 00 00 3f b9 99 99 99 99 99 9a | a=null, b=null
            var float32 a = 0.1; var int8 b = a == 0.1; var float32{ns=2.5} c = 2.5; uint8 z; | 09 \
            | a=0.1d, b=1, c=null, z=9
            bool8{min=0:max=1} a; | 01 | a=true
            """)
    void readsAndWrites(String content, String message, String expected) {
        WsgdCodec codec = Message.codec(TYPES + "struct Body { " + content + " }");
        assertEquals(0, codec.loadDiagnostics().warningCount());
        String bytes = message == null ? "" : message;
        DecodeResult result = codec.decode(Message.bytes(bytes));
        assertEquals(expected + " | ", Message.show(result));
        assertEquals(bytes.replace(" ", "") + " | ", Message.encode(codec, result.values()));
    }

    /**
     * The bounds of the alias, then those of the field, form one list tried in its order (AMB-39).
     *
     * @param alias specifications of the alias
     * @param field specifications of the field
     * @param accepted values accepted among 2, 7, 12, 32 and 64
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", textBlock = """
            -              | {max=10}{max=50}         | 2 7
            -              | {max=50}{max=10}         | 2 7 12 32
            -              | {max=5}{min=20}          | 2 32 64
            -              | {max=20}{min=5}          | 2 7 12 32 64
            -              | {min=5:max=10}{max=30}   | 7
            -              | {min=5:max=10}{min=30:max=40} | 7 32
            -              | {min=20:max=40}{min=1:max=3}  | 32
            -              | {min=30}{min=5:max=10}   | -
            -              | {max=10:min=5}           | 7
            {max=10}       | {max=50}                 | 2 7
            {max=5}        | {min=20}                 | 2 32 64
            {min=5:max=10} | {min=30:max=40}          | 7 32
            {min=5}        | {max=10}                 | 7
            """)
    void triesTheBoundsInTheirOrder(String alias, String field, String accepted) {
        WsgdCodec codec = Message.codec("alias Bounded uint8" + (alias == null ? "" : alias)
                + "; struct Body { Bounded" + field + " a; }");
        assertEquals(0, codec.loadDiagnostics().warningCount());
        List<String> expected = accepted == null ? List.of() : List.of(accepted.split(" "));
        for (int value : new int[] {2, 7, 12, 32, 64}) {
            String bytes = String.format("%02x", value);
            boolean isAccepted = expected.contains(Integer.toString(value));
            assertEquals("a=" + value + (isAccepted ? " | " : " | VALUE_OUT_OF_RANGE a@0"),
                    Message.show(codec.decode(Message.bytes(bytes))));
            if (isAccepted) {
                assertEquals(bytes + " | ", Message.encode(codec, "a=" + value));
            } else {
                assertEquals(ErrorCode.VALUE_OUT_OF_RANGE, assertThrows(
                        EncodeException.class, () -> Message.encode(codec, "a=" + value)).code());
            }
        }
    }

    /**
     * Between the same braces, the minimum comes before the maximum, whatever the text says. Between two pairs of
     * braces, the order of the text counts, and the alias comes first (AMB-39).
     *
     * @param alias specifications of the alias
     * @param field specifications of the field
     * @param isAccepted true if 10 is accepted
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", textBlock = """
            -       | {max=5:min=1}  | false
            -       | {min=1:max=5}  | false
            -       | {max=5}{min=1} | true
            -       | {min=1}{max=5} | false
            {max=5} | {min=1}        | true
            {min=1} | {max=5}        | false
            """)
    void putsTheMinimumFirstBetweenTheSameBraces(String alias, String field, boolean isAccepted) {
        WsgdCodec codec = Message.codec("alias Bounded uint8" + (alias == null ? "" : alias)
                + "; struct Body { Bounded" + field + " a; }");
        assertEquals("a=10 | " + (isAccepted ? "" : "VALUE_OUT_OF_RANGE a@0"),
                Message.show(codec.decode(Message.bytes("0a"))));
        if (isAccepted) {
            assertEquals("0a | ", Message.encode(codec, "a=10"));
        } else {
            assertEquals(ErrorCode.VALUE_OUT_OF_RANGE, assertThrows(
                    EncodeException.class, () -> Message.encode(codec, "a=10")).code());
        }
    }

    /**
     * What has no effect is accepted, and reported at its place.
     *
     * @param content content of the main type, with a mark before the place
     * @param code the diagnostic
     * @param message the bytes
     * @param expected the values, then the diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            bool8{»ns=1} a;               | IGNORED_SPECIFICATION | 01    | `a=true | `
            bool8{»ns=2} a;               | IGNORED_SPECIFICATION | 02    | `a=true | UNUSUAL_BOOLEAN a@0`
            Kind{»ns=1} a;                | IGNORED_SPECIFICATION | 01    | `a='rain' | `
            Point{»ns=1} a;               | IGNORED_SPECIFICATION | 01    | `a.x=1 | `
            Point{»q=2} a;                | IGNORED_SPECIFICATION | 01    | `a.x=1 | `
            Point{»min=2} a;              | IGNORED_SPECIFICATION | 01    | `a.x=1 | `
            Bits{»max=0} a;               | IGNORED_SPECIFICATION | 21    | `a.low=1, a.high=2 | `
            Bits{»ns=1} a;                | IGNORED_SPECIFICATION | 21    | `a.low=1, a.high=2 | `
            raw(1){»ns=1} a;              | IGNORED_SPECIFICATION | 01    | `a=<01> | `
            raw(1){»q=2} a;               | IGNORED_SPECIFICATION | 01    | `a=<01> | `
            spare{»q=2} a; uint8 b;       | IGNORED_SPECIFICATION | 00 01 | `b=1 | `
            spare{»min=2} a; uint8 b;     | IGNORED_SPECIFICATION | 00 01 | `b=1 | `
            uint8{ns=»300} a;             | IGNORED_SPECIFICATION | 2c    | `a=44 | `
            uint8{ns=»-1} a;              | IGNORED_SPECIFICATION | ff    | `a=255 | `
            uint8{ns=»2.5} a;             | IGNORED_SPECIFICATION | 02    | `a=2 | `
            float32{ns=»0.1} a;           | IGNORED_SPECIFICATION | 3d cc cc cd | `a=0.10000000149011612d | `
            string(1){ns=»"ab"} a;        | IGNORED_SPECIFICATION | 61    | `a='a' | `
            string{ns=»""} a;             | -                     | 00    | `a='' | `
            uint8 k; switch (k) { default : uint8 d; »case 1 : uint8 a; } | IGNORED_SPECIFICATION | 01 07 \
            | `k=1, d=7 | `
            uint8 k; switch (k) { case 2 : uint8 b; default : uint8 d; »case 1 : uint8 a; case 3 : } \
            | IGNORED_SPECIFICATION | 02 07 | `k=2, b=7 | `
            uint8 k; switch_expr { default : uint8 d; »case (k == 1) : uint8 a; } | IGNORED_SPECIFICATION | 01 07 \
            | `k=1, d=7 | `
            """)
    void reportsWhatHasNoEffect(String content, String code, String message, String expected) {
        String text = TYPES + "struct Body { " + content + " }";
        WsgdCodec codec = Message.codec(text.replace("»", ""));
        List<Diagnostic> kept = codec.loadDiagnostics().kept();
        if ("-".equals(code)) {
            assertEquals(List.of(), kept);
        } else {
            assertEquals(List.of(DiagnosticCode.valueOf(code)), kept.stream().map(Diagnostic::code).toList());
            assertEquals(text.indexOf('»') - text.lastIndexOf('\n'),
                    kept.getFirst().location().orElseThrow().column());
        }
        DecodeResult result = codec.decode(Message.bytes(message));
        assertEquals(expected, Message.show(result));
        if (result.diagnostics().kept().isEmpty()) {
            assertEquals(message.replace(" ", "") + " | ", Message.encode(codec, result.values()));
        }
    }

    /** A no-statement text that the charset cannot hold is never found, and is not written. */
    @Test
    void reportsATextThatTheCharsetCannotHold() {
        WsgdCodec codec = Message.codec("struct Body { string{ns=\"\u00e9\"} a; }",
                CodecOptions.defaults().withStringCharset(StandardCharsets.US_ASCII));
        assertEquals(DiagnosticCode.IGNORED_SPECIFICATION, codec.loadDiagnostics().kept().getFirst().code());
        assertEquals("00 | ", Message.encode(codec, ""));
    }

    /** The first bytes after the end mark of a text are still reported when it is the no-statement one. */
    @Test
    void keepsTheRemarksOfAMissingText() {
        WsgdCodec codec = Message.body("big", "string(4){ns=\"ab\"} a;");
        assertEquals("a=null | DISCARDED_BITS a@0", Message.show(codec.decode(Message.bytes("61 62 00 01"))));
        assertEquals("61620000 | ", Message.encode(codec, "a=null"));
    }

    /**
     * The members that an enum adds start from 0 (AMB-57). A value defined twice shows its first name.
     *
     * @param bits the byte
     * @param expected the value, then the diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            00 | `a='none' | `
            01 | `a='rain' | `
            02 | `a='snow' | `
            03 | `a='hail' | `
            04 | `a=4 | UNKNOWN_ENUM_VALUE a@0`
            """)
    void numbersTheMembersAdded(String bits, String expected) {
        WsgdCodec codec = Message.codec(TYPES + "enum8 More expand Kind { fog - ice - hail 3 }"
                + " struct Body { More a; }");
        assertEquals(expected, Message.show(codec.decode(Message.bytes(bits))));
        assertEquals("00 | ", Message.encode(codec, "a='fog'"));
        assertEquals("01 | ", Message.encode(codec, "a='ice'"));
    }

    /**
     * Two values of an enum can have one name, which alone stands for the first one (AMB-58).
     *
     * @param definitions the enum
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "enum8 Twice { one 1 one 2 }", "enum8 First { one 1 } enum8 Twice expand First { one 2 }"})
    void acceptsANameTwice(String definitions) {
        WsgdCodec codec = Message.codec(definitions + " struct Body { Twice a; var int8 b = Twice::one; }");
        List<Diagnostic> kept = codec.loadDiagnostics().kept();
        assertEquals(List.of(DiagnosticCode.DISCOURAGED_NAME), kept.stream().map(Diagnostic::code).toList());
        assertEquals(definitions.lastIndexOf("one") + 1, kept.getFirst().location().orElseThrow().column());
        assertEquals("a='one', b=1 | ", Message.show(codec.decode(Message.bytes("01"))));
        assertEquals("a='one', b=1 | ", Message.show(codec.decode(Message.bytes("02"))));
        assertEquals("01 | ", Message.encode(codec, "a='one'"));
        assertEquals("02 | ", Message.encode(codec, "a=2"));
    }

    /**
     * After the name of an enum, a switch accepts its members alone, with their full name, or by their number.
     *
     * @param label the case
     */
    @ParameterizedTest
    @ValueSource(strings = {"snow", "Kind::snow", "2"})
    void acceptsAMemberAlone(String label) {
        WsgdCodec codec = Message.codec(TYPES + "switch Pick Kind { case none : uint8 n; case " + label
                + " : uint8 s; } struct Body { Kind k; Pick(k) p; }");
        assertEquals(0, codec.loadDiagnostics().warningCount());
        assertEquals("k='snow', p.s=7 | ", Message.show(codec.decode(Message.bytes("02 07"))));
        assertEquals("k='none', p.n=7 | ", Message.show(codec.decode(Message.bytes("00 07"))));
        assertEquals("0207 | ", Message.encode(codec, "k='snow', p.s=7"));
    }

    /** A variable that is a boolean accepts any number that its size can hold (AMB-03). */
    @Test
    void acceptsAnyNumberInABoolean() {
        WsgdCodec codec = Message.body("big", "uint8 n; var bool8 a = n; var int16 b = a; if (a == 2) { uint8 z; }");
        assertEquals("n=2, a=true, b=2, z=7 | UNUSUAL_BOOLEAN a@8",
                Message.show(codec.decode(Message.bytes("02 07"))));
        assertEquals("0207 | ", Message.encode(codec, "n=2, z=7"));
        assertEquals(ErrorCode.EVALUATION_FAILED, assertThrows(EncodeException.class, () -> Message.encode(
                Message.body("big", "uint8 n; var bool8 a = n + 1;"), "n=255")).code());
    }

    /**
     * A boolean is written as 0 or 1, so a content chosen by another number changes (F-03, AMB-03). Both directions
     * report it, and the message written does not change any more. Found by fuzzing.
     */
    @Test
    void writesAnotherContentForAnUnusualBoolean() {
        WsgdCodec codec = Message.body("big",
                "bool8 k; switch (k) { case 1 : uint8 a; default : uint8 b; }");
        DecodeResult result = codec.decode(Message.bytes("05 07"));
        assertEquals("k=true, b=7 | UNUSUAL_BOOLEAN k@0", Message.show(result));
        assertEquals("0100 | UNUSED_KEY b@-", Message.encode(codec, result.values()));
        DecodeResult again = codec.decode(Message.bytes("01 00"));
        assertEquals("k=true, a=0 | ", Message.show(again));
        assertEquals("0100 | ", Message.encode(codec, again.values()));
    }

    /**
     * A loop whose size is negative is skipped, and reported in both directions (AMB-50).
     *
     * @param size the size
     */
    @ParameterizedTest
    @ValueSource(strings = {"loop_size_bytes n - 1", "loop_size_bits n - 1", "loop_size_bytes (n - 2) * 3",
        "loop_size_bytes -9223372036854775807 - 1 + n"})
    void skipsALoopOfNegativeSize(String size) {
        WsgdCodec codec = Message.body("big", "uint8 n; " + size + " { uint8 v; } uint8 z;");
        DecodeResult result = codec.decode(Message.bytes("00 07"));
        assertEquals("n=0, z=7 | LOOP_SIZE_EXCEEDED@8", Message.show(result));
        assertEquals("the size of the loop is negative: the loop is skipped",
                result.diagnostics().kept().getFirst().text());
        assertEquals("0007 | LOOP_SIZE_EXCEEDED@8", Message.encode(codec, "n=0, z=7"));
    }

    /** The array of an alias is read whole for each element of the field (AMB-34, AMB-60). */
    @Test
    void readsTheArrayOfAnAliasWhole() {
        WsgdCodec codec = Message.codec("alias Grid uint8[2][2]; struct Body { Grid[2] g; }");
        String expected = "g[0][0][0]=1, g[1][0][0]=2, g[0][1][0]=3, g[1][1][0]=4, "
                + "g[0][0][1]=5, g[1][0][1]=6, g[0][1][1]=7, g[1][1][1]=8 | ";
        DecodeResult result = codec.decode(Message.bytes("01 02 03 04 05 06 07 08"));
        assertEquals(expected, Message.show(result));
        assertEquals("0102030405060708 | ", Message.encode(codec, result.values()));
    }

    /** A message identifier that is a no-statement text has no value, so the map cannot choose the message. */
    @Test
    void cannotChooseAMessageWithoutIdentifier() {
        WsgdCodec codec = Message.load("""
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_MAIN_TYPE Any(kind)
                PROTO_TYPE_DEFINITIONS
                struct Header { string(2){ns="ab"} kind; }
                struct Body { Header h; uint8 a; }
                switch Any { case "ab" : Body ""; case "cd" : Body ""; }
                """, CodecOptions.defaults());
        assertEquals("@id=null, h.kind=null, a=7 | ", Message.show(codec.decode(Message.bytes("61 62 07"))));
        assertEquals(ErrorCode.IDENTIFIER_REQUIRED, assertThrows(EncodeException.class,
                () -> Message.encode(codec, "@id=null, a=7")).code());
        assertEquals(ErrorCode.VALUE_DOES_NOT_FIT, assertThrows(EncodeException.class,
                () -> Message.encode(codec, "@id='ab', a=7")).code());
        assertEquals("636407 | ", Message.encode(codec, "@id='cd', a=7"));
    }
}
