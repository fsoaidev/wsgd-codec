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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.DecodeException;
import io.github.fsoaidev.wsgdcodec.api.DescriptionException;
import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Constants, and specifications that must be calculated, are known once the description is loaded (FR-DSC-010,
 * FR-DEC-009, FR-DEC-026, FR-DEC-027, FR-ENC-010, ADR 0029).
 */
class ConstantTest {

    /** Marks the place that the error must give. Removed before loading. */
    private static final String MARK = "»";

    /** Definitions that the contents can use. */
    private static final String CONSTANTS = """
            byte_order big_endian;
            enum8 Kind { none 0 rain 2 }
            const uint8 Limits::low = 2;
            const uint16 Limits::high = Limits::low * 100 + 55;
            const float64 Limits::half = 1.0 / Limits::low;
            const Kind Limits::kind = Kind::rain;
            const string Limits::word = "a" + "b";
            """;

    /**
     * The results take the place of the expressions, for decoding as for encoding.
     *
     * @param type type of the field
     * @param message its bytes
     * @param expected its value, then the diagnostics of the decoding
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8{ns=Limits::high}                          | ff       | a=null
            uint8{ns=Limits::high - 1}                      | fe       | a=null
            uint8{ns=Limits::kind}                          | 02       | a=null
            float32{ns=Limits::half}                        | 3f000000 | a=null
            int8{ns=-Limits::low}                           | fe       | a=null
            int8{q=Limits::half}                            | 03       | a=1.5d
            int8{q=Limits::low}                             | 03       | a=6
            int8{q=1.0 / 4:o=-(Limits::low ** 3)}           | 04       | a=-7.0d
            uint8{min=Limits::low:max=Limits::low + 1}      | 03       | a=3
            uint8{min=-(3.0 / 2) * 2}                       | 00       | a=0
            uint8{o=Limits::word == "ab" ? 5 : 6}           | 01       | a=6
            """)
    void usesConstants(String type, String message, String expected) {
        WsgdCodec codec = Message.codec(CONSTANTS + "struct Body { " + type + " a; }");
        assertEquals(0, codec.loadDiagnostics().warningCount());
        assertEquals(expected + " | ", Message.show(codec.decode(Message.bytes(message))));
        assertEquals(message + " | ", Message.encode(codec, expected));
    }

    /** A calculated range is applied: a warning when decoding, an error when encoding. */
    @Test
    void appliesCalculatedRanges() {
        WsgdCodec codec = Message.codec(CONSTANTS + "struct Body { uint8{min=Limits::low:max=Limits::low * 2} a; }");
        assertEquals("a=5 | VALUE_OUT_OF_RANGE a@0", Message.show(codec.decode(Message.bytes("05"))));
        assertEquals(ErrorCode.VALUE_OUT_OF_RANGE, assertThrows(EncodeException.class,
                () -> Message.encode(codec, "a=5")).code());
    }

    /**
     * A constant keeps the value of its type.
     *
     * @param type its type
     * @param value its value
     * @param expected what is added to a field at 0
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8   | 255                 | a=255
            uint8   | 4 / 2.0             | a=2
            int8    | -128                | a=-128
            int64   | 2 ** 62             | a=4611686018427387904
            Kind    | 7                   | a=7
            Signed  | -1                  | a=-1
            Signed  | 127                 | a=127
            Short   | 3                   | a=3
            bool8   | 1                   | a=1
            char    | 65                  | a=65
            bool1   | 0.0                 | a=0
            float64 | 3                   | a=3.0d
            float32 | 0.1                 | a=0.10000000149011612d
            float32 | 16777217            | a=1.6777216E7d
            """)
    void keepsTheValueOfTheType(String type, String value, String expected) {
        assertEquals(expected, Message.decode(Message.codec(CONSTANTS
                + "enum8 Signed { one 1 minus -1 } alias Short uint8{q=2}; const " + type + " My::value = " + value
                + "; struct Body { uint8{o=My::value} a; }"), "00"));
    }

    /**
     * Texts can be constants too.
     *
     * @param definition the constant
     */
    @ParameterizedTest
    @ValueSource(strings = {"string My::value = \"x\"", "string_nl My::value = \"\" + \"x\""})
    void keepsTexts(String definition) {
        assertEquals("a=1", Message.decode(Message.codec(CONSTANTS + "const " + definition
                + "; struct Body { uint8{o=My::value == \"x\"} a; }"), "00"));
    }

    /**
     * A wrong constant is refused at load, even if no message needs it, with the place of the fault.
     *
     * @param definitions the definitions
     * @param code the code
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            const int8 A::a = 1 / »0;                                    | EVALUATION_FAILED
            const int8 A::a = 1; const int8 A::b = 1 / (»A::a - 1);      | EVALUATION_FAILED
            const int64 A::a = 2 ** »64;                                 | ARITHMETIC_OVERFLOW
            const int64 A::a = 1 + »"a";                                 | EVALUATION_FAILED
            const uint8 A::a = »300;                                     | INVALID_DEFINITION
            const uint8 A::a = »Limits::high + 1;                        | INVALID_DEFINITION
            const uint8 A::a = »-1;                                      | INVALID_DEFINITION
            const uint8 A::a = »2.5;                                     | INVALID_DEFINITION
            const uint8 A::a = »"a";                                     | INVALID_DEFINITION
            const uint8 A::a = »1e30;                                    | INVALID_DEFINITION
            const float32 A::a = »1e300;                                 | INVALID_DEFINITION
            const float32 A::a = »"a";                                   | INVALID_DEFINITION
            const string A::a = »1;                                      | INVALID_DEFINITION
            const char A::a = »"ab";                                     | INVALID_DEFINITION
            const char A::a = »"";                                       | INVALID_DEFINITION
            const char A::a = »200;                                      | INVALID_DEFINITION
            const bool8 A::a = »2;                                       | INVALID_DEFINITION
            const bool8 A::a = »-1;                                      | INVALID_DEFINITION
            const bool8 A::a = »"a";                                     | INVALID_DEFINITION
            const Kind A::a = »256;                                      | INVALID_DEFINITION
            const Kind A::a = »"rain";                                   | INVALID_DEFINITION
            struct A { uint8{ns=»Limits::high + 1} a; }                  | INVALID_NO_STATEMENT
            struct A { uint8{ns=»Limits::half} a; }                      | INVALID_NO_STATEMENT
            struct A { uint8{ns=»Limits::word} a; }                      | INVALID_NO_STATEMENT
            struct A { float32{ns=»"a" + "b"} a; }                       | INVALID_NO_STATEMENT
            struct A { uint8{ns=1 / »0} a; }                             | EVALUATION_FAILED
            alias A uint8{ns=»Limits::high * 2};                         | INVALID_NO_STATEMENT
            bitfield8 A { uint4{ns=»Limits::high} a; }                   | INVALID_NO_STATEMENT
            struct A { uint8{q=»Limits::low - 2} a; }                    | INVALID_DEFINITION
            struct A { uint8{q=»Limits::half - 0.5} a; }                 | INVALID_DEFINITION
            struct A { uint8{q=»Limits::word} a; }                       | INVALID_DEFINITION
            struct A { uint8{o=»"a"} a; }                                | INVALID_DEFINITION
            struct A { uint8{min=»"a"} a; }                              | INVALID_DEFINITION
            struct A { uint8{min=1:max=»Limits::word} a; }               | INVALID_DEFINITION
            struct A { uint8{tei=1 % »0} a; }                            | EVALUATION_FAILED
            struct A { uint8{tef=1 % »0} a; }                            | EVALUATION_FAILED
            struct A { raw(1 / »0) a; }                                  | EVALUATION_FAILED
            struct A { uint8[1 / »0] a; }                                | EVALUATION_FAILED
            struct A { struct { uint8[1 / »0] a; } b; }                  | EVALUATION_FAILED
            struct A { bitfield8 { uint8{q=1 / »0} a; } b; }             | EVALUATION_FAILED
            struct A { var int8 a = 1 / »0; }                            | EVALUATION_FAILED
            struct A { var int8{q=1 / »0} a = 1; }                       | EVALUATION_FAILED
            struct A { int8 a; set a = 1 / »0; }                         | EVALUATION_FAILED
            struct A { if (1 / »0) { } }                                 | EVALUATION_FAILED
            struct A { if (1) { uint8{q=1 / »0} a; } }                   | EVALUATION_FAILED
            struct A { if (1) { } else { uint8{q=1 / »0} a; } }          | EVALUATION_FAILED
            struct A { while (1 / »0) { } }                              | EVALUATION_FAILED
            struct A { while (1) { uint8{q=1 / »0} a; } }                | EVALUATION_FAILED
            struct A { loop_size_bytes 1 / »0 { } }                      | EVALUATION_FAILED
            struct A { move_position_bits 1 / »0; }                      | EVALUATION_FAILED
            struct A { switch (1 / »0) { case 1 : } }                    | EVALUATION_FAILED
            struct A { switch (1) { default : uint8{q=1 / »0} a; } }     | EVALUATION_FAILED
            struct A { switch_expr { case (1 / »0) : } }                 | EVALUATION_FAILED
            function int8 f () { return 1 / »0; }                        | EVALUATION_FAILED
            function void f (in int8 a = 1 / »0) { }                     | EVALUATION_FAILED
            function void f (in uint8{q=1 / »0} a) { }                   | EVALUATION_FAILED
            """)
    void refusesWrongConstants(String definitions, ErrorCode code) {
        String marked = CONSTANTS + definitions;
        DescriptionException error = assertThrows(DescriptionException.class,
                () -> Message.codec(marked.replace(MARK, "") + " struct Body { }"));
        assertEquals(code, error.code(), error.getMessage());
        String before = marked.substring(0, marked.indexOf(MARK));
        assertEquals(Optional.of(new SourceLocation(Message.FILE,
                        Message.FIRST_LINES + (int) before.lines().count(),
                        before.length() - before.lastIndexOf('\n'))),
                error.location());
    }

    /** The settings are checked too. */
    @ParameterizedTest
    @ValueSource(strings = {"MSG_MAIN_TYPE Any(1 / 0)", "MSG_MAIN_TYPE Any(1)\nMSG_TOTAL_LENGTH 1 / 0"})
    void refusesWrongSettings(String settings) {
        assertEquals(ErrorCode.EVALUATION_FAILED, assertThrows(DescriptionException.class, () -> Message.load(
                "MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\n" + settings + "\nPROTO_TYPE_DEFINITIONS"
                        + " struct Header { uint8 kind; } switch Any { default : }", CodecOptions.defaults())).code());
    }

    /**
     * An expression that uses a field is not calculated, and its fault waits for a message.
     *
     * @param statement statement of a type that no message uses
     */
    @ParameterizedTest
    @ValueSource(strings = {"if (a && 1 / 0) { }", "if (1 / 0 + a) { }", "if (-a / 0) { }", "if (a ? 1 / 0 : 2) { }",
            "if (1 ? a : 1 / 0) { }", "if (1 ? 1 / 0 : a) { }", "if (to_integer(a) / 0) { }",
            "if (1 / 0 + to_integer(a, 1)) { }"})
    void leavesExpressionsWithFields(String statement) {
        assertEquals("", Message.decode(Message.codec(CONSTANTS + "struct A { int8 a; " + statement
                + " } struct Body { spare a; }"), "00"));
    }

    /**
     * What the library cannot calculate is announced at load, and stops only the operation that needs it (FR-DSC-006).
     *
     * @param constant the constant
     */
    @ParameterizedTest
    @ValueSource(strings = {"const uint8 A::a = to_integer(\"1\");", "const string A::a = shark::plugin_dir;",
            "const uint8 A::z = to_integer(\"1\"); const uint8 A::a = A::z + 1;", "const uint8 A::a = system::bits;"})
    void announcesWhatItCannotCalculate(String constant) {
        String definitions = CONSTANTS + constant + " struct Other { uint8{q=A::a} a; }";
        WsgdCodec unused = Message.codec(definitions + " struct Body { uint8 a; }");
        assertEquals("a=1", Message.decode(unused, "01"));
        assertTrue(unused.loadDiagnostics().warningCount() > 1);
        DecodeException error = assertThrows(DecodeException.class,
                () -> Message.decode(Message.codec(definitions + " struct Body { Other b; }"), "01"));
        assertEquals(ErrorCode.UNSUPPORTED_CONSTRUCT, error.code());
        assertEquals(Optional.of("b.a"), error.key());
    }

    /** A backslash is a plain character, and deserves no diagnostic (AMB-24). */
    @Test
    void acceptsBackslashes() {
        WsgdCodec codec = Message.codec("byte_order big_endian; const string A::a = \"C:\\dossier\\\";"
                + " const uint8 A::b = A::a + \"\\n\" == \"C:\\dossier\\\\n\"; struct Body { uint8{max=A::b} a; }");
        assertEquals("", Message.show(codec.loadDiagnostics()));
        assertEquals("a=1", Message.decode(codec, "01"));
        assertEquals("VALUE_OUT_OF_RANGE a@0", Message.show(codec.decode(Message.bytes("02")).diagnostics()));
    }

    /** The work of the loading is limited: the exact number of steps passes, and one less fails (QR-SEC-002). */
    @Test
    void limitsTheWork() {
        // 1 + 2 has 3 steps, and A::a * 2 too.
        String text = "byte_order big_endian; const uint8 A::a = 1 + 2; struct Body { uint8{max=A::a * 2} b; }";
        CodecOptions options = CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, 6);
        Message.codec(text, options);
        DescriptionException error = assertThrows(DescriptionException.class,
                () -> Message.codec(text, options.withLimit(Limit.EVALUATION_STEPS, 5)));
        assertEquals(ErrorCode.LIMIT_EXCEEDED, error.code());
        assertEquals(Optional.of(Limit.EVALUATION_STEPS), error.limit());
    }

    /**
     * The deepest text accepted suits a small stack (CWE-674).
     *
     * @param open what opens a level
     * @param close what closes it
     * @throws InterruptedException never
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            ( | )
            1+( | )
            -( | )
            1?1&&( | ):1
            """)
    void suitsASmallStack(String open, String close) throws InterruptedException {
        // The structure and the braces of the specification use the other levels. A choice is a level too.
        int depth = open.contains("?") ? 95 : 190;
        assertLoadsOnSmallStack("struct Body { uint8{o=0 && 0 * (" + open.repeat(depth) + "1" + close.repeat(depth)
                + ")} a; }");
    }

    /**
     * Statements that hold one another suit a small stack too.
     *
     * @throws InterruptedException never
     */
    @Test
    void suitsASmallStackWithStatements() throws InterruptedException {
        int depth = 190;
        assertLoadsOnSmallStack("struct Body { " + "struct { if (1) { switch_expr { default : ".repeat(depth / 3)
                + "} } } a; ".repeat(depth / 3) + "}");
    }

    /**
     * Loads a description in a thread that has a stack of 512 KiB.
     *
     * @param definitions the definitions
     * @throws InterruptedException never
     */
    private static void assertLoadsOnSmallStack(String definitions) throws InterruptedException {
        Throwable[] failure = new Throwable[1];
        Thread thread = new Thread(
                null, () -> Message.codec("byte_order big_endian; " + definitions), "small", 512 * 1024);
        thread.setUncaughtExceptionHandler((_, error) -> failure[0] = error);
        thread.start();
        thread.join();
        assertNull(failure[0]);
    }
}
