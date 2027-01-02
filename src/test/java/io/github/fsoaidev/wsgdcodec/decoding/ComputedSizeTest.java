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

import io.github.fsoaidev.wsgdcodec.api.DecodeException;
import io.github.fsoaidev.wsgdcodec.api.DescriptionException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Sizes that come from the message, or go up to its end (FR-DEC-006, FR-DEC-012, FR-DEC-028, QR-SEC-003, ADR 0033).
 */
class ComputedSizeTest {

    /** Settings and definitions with a header of one byte, which the main type does not hold. */
    private static final String START = "MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Body\n%s"
            + "PROTO_TYPE_DEFINITIONS byte_order little_endian; struct Header { uint8 kind; }\n";

    /**
     * Loads a content that a trailer follows.
     *
     * @param trailer size of the trailer in bytes
     * @param content content of the main type
     * @return the codec
     */
    private static WsgdCodec trailed(String trailer, String content) {
        return Message.load(START.formatted("MSG_TRAILER_LENGTH " + trailer + "\n") + "struct Body { " + content + " }",
                CodecOptions.defaults());
    }

    /**
     * Decodes a message, and shows what happens.
     *
     * @param codec the codec
     * @param message the bytes
     * @return the values with the diagnostics, or the code of the failure with its key
     */
    private static String result(WsgdCodec codec, String message) {
        try {
            return Message.show(codec.decode(Message.bytes(message))).replaceAll(" \\| $", "");
        } catch (DecodeException e) {
            return e.code() + " " + e.key().orElse("-");
        }
    }

    /**
     * A size is what an expression sees. It is calculated once, before the first element. If it is negative or is not
     * an integer, the field is skipped.
     *
     * @param content what follows {@code n}
     * @param message the bytes
     * @param expected the values, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 n; uint8[n] a; uint8 next;       | 02 0a 0b 05       | n=2, a[0]=10, a[1]=11, next=5
            uint8 n; uint8[n] a; uint8 next;       | 00 05             | n=0, next=5
            uint8 n; uint8[n - 1] a; uint8 next;   | 00 05             | n=0, next=5 @INVALID_SIZE a@8
            uint8 n; uint8[n * 0.5] a; uint8 next; | 04 0a             | n=4, next=10 @INVALID_SIZE a@8
            uint8 n; uint8[n > 1 ? "x" : 1] a; uint8 next; | 04 0a     | n=4, next=10 @INVALID_SIZE a@8
            uint8 n; uint8[n] a;                   | 05 0a 0b          | TRUNCATED_MESSAGE a[2]
            uint8{ns=2} n; uint8[n] a;             | 02 0a 0b          | n=null, a[0]=10, a[1]=11
            uint8 n; uint8[2][n] a; | 02 0a 0b 0c 0d | n=2, a[0][0]=10, a[1][0]=11, a[0][1]=12, a[1][1]=13
            uint8 n; uint8[n][2] a; | 02 0a 0b 0c 0d | n=2, a[0][0]=10, a[1][0]=11, a[0][1]=12, a[1][1]=13
            uint8 n; uint8[n][n - 9] a; uint8 next; | 02 05            | n=2, next=5 @INVALID_SIZE a@8
            uint8 n; uint8[n - 9][n - 9] a; uint8 next; | 02 05        | n=2, next=5 @INVALID_SIZE a@8
            uint8 n; string(n) t; uint8 next;      | 02 41 42 05       | n=2, t='AB', next=5
            uint8 n; string(n) t; uint8 next;      | 00 05             | n=0, t='', next=5
            uint8 n; string(n - 1) t; uint8 next;  | 00 05             | n=0, next=5 @INVALID_SIZE t@8
            uint8 n; string(n) t;                  | 03 41 42          | TRUNCATED_MESSAGE t
            uint8 n; string_nl(n) t; uint8 next;   | 02 41 0a 05       | n=2, t='A', next=5
            uint8 n; string(n)[2] t; uint8 next;   | 01 41 42 05       | n=1, t[0]='A', t[1]='B', next=5
            uint8 n; string(n){ns="AB"} t;         | 02 41 42          | n=2, t=null
            uint8 n; raw(n) t; uint8 next;         | 02 41 42 05       | n=2, t=<4142>, next=5
            uint8 n; raw(n - 1) t; uint8 next;     | 00 05             | n=0, next=5 @INVALID_SIZE t@8
            uint8 n; subproto(n) t; uint8 next;    | 01 41 05          | n=1, t=<41>, next=5
            uint8 n; insproto(n) t; uint8 next;    | 01 41 05          | n=1, t=<41>, next=5
            uint8 n; P[n] p; uint8 next;           | 02 01 02 05       | n=2, p[0].x=1, p[1].x=2, next=5
            uint8 n; P[n] "";                      | 02 01 02          | n=2, [0].x=1, [1].x=2
            uint8 n; struct { uint8 n; }[n] p; | 02 07 08              | n=2, p[0].n=7, p[1].n=8
            uint8 n; bitfield8 { uint8 b; }[n] p;  | 01 07             | n=1, p[0].b=7
            uint8 n; Row r; uint8 next;            | 02 07 08 05       | n=2, r[0]=7, r[1]=8, next=5
            uint8 n; var uint8[n] a = 3;           | 02                | n=2, a[0]=3, a[1]=3
            uint8 n; var uint8[n - 3] a = 3; uint8 next; | 02 05       | n=2, next=5 @INVALID_SIZE a@8
            uint8 n; var string(n) t = "ab";       | 02                | n=2, t='ab'
            uint8 n; var string(n) t = "abc";      | 02                | EVALUATION_FAILED t
            uint8 n; set n = n + 1; uint8[n] a;    | 01 07 08          | n=1, a[0]=7, a[1]=8
            bool8 n; uint8[n] a;                   | 01 07             | n=true, a[0]=7
            char n; uint8[n] a;                    | 01 07             | n=1, a[0]=7
            E n; uint8[n] a;                       | 01 07             | n='one', a[0]=7
            uint8{q=2} n; uint8[n] a;              | 01 07 08          | n=2, a[0]=7, a[1]=8
            uint8{q=0.5} n; uint8[n] a; uint8 next; | 04 07            | n=2.0d, next=7 @INVALID_SIZE a@8
            float32 n; uint8[n] a; uint8 next;     | 00 00 00 40 07    | n=2.0d, next=7 @INVALID_SIZE a@32
            uint8 n; uint8[1 / n] a;               | 00                | EVALUATION_FAILED a
            uint8 n; loop_size_bytes n * 1.0 { uint8 x; } | 01 07      | EVALUATION_FAILED -
            uint8 n; loop_size_bytes n - 1 { uint8 x; } uint8 next; | 00 07 | n=0, next=7 @LOOP_SIZE_EXCEEDED@8
            uint8 n; uint8[S::two * 1] a;          | 00 07 08          | n=0, a[0]=7, a[1]=8
            uint8 n; uint8[E::one] a;              | 00 07             | n=0, a[0]=7
            """)
    void readsASizeInTheMessage(String content, String message, String expected) {
        WsgdCodec codec = Message.codec("byte_order little_endian; const uint8 S::two = 2; enum8 E { one 1 }"
                + " struct P { uint8 x; } alias Row uint8[n]; struct Body { " + content + " }");
        assertEquals("", Message.show(codec.loadDiagnostics()));
        assertEquals(expected.replace(" @", " | "), result(codec, message));
    }

    /**
     * An open content goes up to the trailer, even without a total length and inside a structure.
     *
     * @param trailer size of the trailer
     * @param content content of the main type
     * @param message the bytes
     * @param expected the values, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            1 | uint8[*] a; uint8 last;               | 0a 0b 0c    | a[0]=10, a[1]=11, last=12
            0 | uint8[*] a; uint8 last;               | 0a 0b 0c    | TRUNCATED_MESSAGE last
            1 | uint8[+] a;                           | 0d          | a[0]=13
            1 | uint16[*] a;                          | 0a 00 0b 0d | a[0]=10, a[1]=3339
            0 | uint16[*] a;                          | 0a 00 0b    | TRUNCATED_MESSAGE a[1]
            0 | uint8 k; uint8[*] a;                  | 0a          | k=10
            0 | uint8 k; uint8[+] a;                  | 0a          | EMPTY_ARRAY a
            9 | uint8 k; uint8[*] a; uint8 last;      | 0a 0b       | k=10, last=11
            99999999999 | uint8 k; uint8[*] a; uint8 last; | 0a 0b  | k=10, last=11
            0 | uint8[*] a; uint8[*] b;               | 0a          | a[0]=10
            0 | uint8[*] a; uint8[+] b;               | 0a          | EMPTY_ARRAY b
            1 | struct { uint8[*] a; } s; uint8 last; | 0a 0b       | s.a[0]=10, last=11
            0 | uint8[2][*] a; | 0a 0b 0c 0d          | a[0][0]=10, a[1][0]=11, a[0][1]=12, a[1][1]=13
            0 | uint8[2][*] a;                        | 0a 0b 0c    | TRUNCATED_MESSAGE a[1][1]
            0 | uint4[*] a;                           | 12          | a[0]=1, a[1]=2
            0 | string[*] t;                          | 41 00 42 00 | t[0]='A', t[1]='B'
            0 | loop_size_bytes 1 { uint8[*] a; }     | 0a 0b       | a[0][0]=10, a[0][1]=11 @LOOP_SIZE_EXCEEDED@16
            1 | raw(*) a; uint8 last;                 | 0a 0b 0c    | a=<0a0b>, last=12
            0 | raw(*) a; uint8 last;                 | 0a          | TRUNCATED_MESSAGE last
            0 | uint8 k; raw(*) a; raw(*) b;          | 0a          | k=10, a=<>, b=<>
            3 | uint8 k; raw(*) a; uint8 last;        | 0a 0b       | k=10, a=<>, last=11
            0 | uint4 k; raw(*) a;                    | 0a 0b       | UNSUPPORTED_CONSTRUCT a
            1 | raw(*)[2] a; uint8 last;              | 0a 0b       | a[0]=<0a>, a[1]=<>, last=11
            0 | subproto(*) a;                        | 0a          | a=<0a>
            0 | insproto(*) a;                        | 0a          | a=<0a>
            0 | Open a;                               | 0a 0b       | a[0]=10, a[1]=11
            0 | Rest a;                               | 0a 0b       | a=<0a0b>
            """)
    void readsUpToTheEnd(String trailer, String content, String message, String expected) {
        WsgdCodec codec = Message.load(START.formatted("MSG_TRAILER_LENGTH " + trailer + "\n")
                + "alias Open uint8[*]; alias Rest raw(*); struct Body { " + content + " }",
                CodecOptions.defaults());
        assertEquals("", Message.show(codec.loadDiagnostics()));
        assertEquals(expected.replace(" @", " | "), result(codec, message));
    }

    /** The end is the one that the total length gives, not the limit of the buffer. */
    @Test
    void stopsAtTheTotalLength() {
        WsgdCodec codec = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Body\n"
                + "MSG_TOTAL_LENGTH (size & 0xf) * 2\nMSG_TRAILER_LENGTH 1\nPROTO_TYPE_DEFINITIONS"
                + " struct Header { uint8 kind; uint8 size; }"
                + " struct Body { Header h; uint8[*] a; uint8 last; }", CodecOptions.defaults());
        assertEquals("h.kind=1, h.size=242, a[0]=5, last=6", result(codec, "01 f2 05 06 07 08"));
    }

    /** The header can hold such sizes too: its own end is the limit of the buffer. */
    @Test
    void readsSizesInTheHeader() {
        WsgdCodec codec = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Any(kind)\n"
                + "MSG_TOTAL_LENGTH n + 3\nPROTO_TYPE_DEFINITIONS"
                + " struct Header { uint8 n; uint8[n] path; uint8 kind; }"
                + " switch Any { case 7 : Header h; uint8 x; }", CodecOptions.defaults());
        assertEquals("@id=7, h.n=2, h.path[0]=5, h.path[1]=6, h.kind=7, x=8", result(codec, "02 05 06 07 08 09"));
    }

    /** Global data can give a size, and have some (W-17). */
    @Test
    void readsSizesInTheGlobalData() {
        WsgdCodec codec = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Body\n"
                + "GLOBAL_DATA_TYPE Shared\nPROTO_TYPE_DEFINITIONS struct Header { uint8 kind; }"
                + " struct Shared { var uint8 count = 2; var uint8[global.count] row = 5; }"
                + " struct Body { uint8[global.count] a; var uint8 r = global.row[1]; }", CodecOptions.defaults());
        assertEquals("a[0]=7, a[1]=8, r=5", result(codec, "07 08"));
    }

    /**
     * A constant size that no message could make valid is refused at load.
     *
     * @param content content of the main type
     */
    @ParameterizedTest
    @ValueSource(strings = {"uint8[1 - 2] a;", "uint8[4 * 0.5] a;", "uint8[2.0] a;", "uint8['x'] a;", "raw(1 - 2) a;",
        "string(S::less) a;", "var uint8[1 - 2] a = 1;", "struct { uint8 x; }[1 - 2] a;", "bitfield8 { }[1 - 2] a;",
        "uint8[*][2] a;", "uint8[+][2] a;", "uint8[*][*] a;", "Open[2] a;", "struct { uint8 x; }[*][2] a;"})
    void refusesAWrongConstantSize(String content) {
        assertEquals(ErrorCode.INVALID_DEFINITION, assertThrows(DescriptionException.class,
                () -> Message.codec("const int8 S::less = -1; alias Open uint8[*]; struct Body { " + content + " }"))
                .code());
    }

    /** A constant size that must be calculated is known when loading, so it can be encoded. */
    @Test
    void encodesACalculatedConstantSize() {
        WsgdCodec codec = Message.codec("const uint8 S::one = 1; struct Body {"
                + " uint8[S::one + 1] a; string(S::one * 2) t; raw(3 - S::one) r; struct { uint8 x; }[S::one] s; }");
        String values = "a[0]=1, a[1]=2, t='AB', r=<0506>, s[0].x=7";
        assertEquals(values, result(codec, "01 02 41 42 05 06 07"));
        assertEquals("01024142050607 | ", Message.encode(codec, values));
    }

    /**
     * Nothing is allocated from a size alone: a message of 10 bytes that announces 2 billion elements or bytes fails at
     * once (QR-SEC-003, TH-13).
     *
     * @param content content of the main type
     * @param expected the failure
     */
    @ParameterizedTest
    @CsvSource({"uint32 n; uint8[n] a;, LIMIT_EXCEEDED a", "uint32 n; string(n) a;, TRUNCATED_MESSAGE a",
        "uint32 n; string_nl(n) a;, TRUNCATED_MESSAGE a", "uint32 n; raw(n) a;, TRUNCATED_MESSAGE a",
        "uint32 n; string(n * 4294967296) a;, TRUNCATED_MESSAGE a", "uint32 n; uint8[n][n] a;, LIMIT_EXCEEDED a",
        "uint32 n; string(n)[n] a;, LIMIT_EXCEEDED a", "uint32 n; P[n] a;, LIMIT_EXCEEDED a",
        "uint32 n; var uint8[n] a = 1;, LIMIT_EXCEEDED a"})
    void neverTrustsAHugeSize(String content, String expected) {
        assertEquals(expected, result(Message.codec("byte_order little_endian; struct P { } struct Body { " + content
                + " }"), "00 94 35 77 01 02 03 04 05 06"));
    }

    /**
     * An open array stops at its first element that reads nothing, if another one would follow: it would never end
     * (QR-SEC-002, TH-30). One bit read is enough to go on.
     *
     * @param trailer size of the trailer
     * @param content content of the main type
     * @param message the bytes
     * @param expected the values, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            0 | raw(0)[+] a;                          | 01          | LIMIT_EXCEEDED a
            0 | raw(0)[*] a;                          | 01          | LIMIT_EXCEEDED a
            0 | raw(0)[2][*] a;                       | 01          | LIMIT_EXCEEDED a
            0 | struct { }[*] a;                      | 01          | LIMIT_EXCEEDED a
            0 | uint8 n; raw(n)[*] a;                 | 00 01       | LIMIT_EXCEEDED a
            0 | uint8 n; raw(n)[+] a;                 | 00 01       | LIMIT_EXCEEDED a
            0 | uint8 n; raw(n)[*] a;                 | 01 07 08    | n=1, a[0]=<07>, a[1]=<08>
            0 | uint8 n; raw(n)[*] a;                 | 00          | n=0
            0 | uint8 n; raw(n)[+] a;                 | 00          | EMPTY_ARRAY a
            1 | uint8 n; raw(n)[*] a; uint8 last;     | 00 05       | n=0, last=5
            1 | uint8 n; raw(n)[+] a; uint8 last;     | 00 05       | n=0, a[0]=<>, last=5
            0 | struct { uint8 x; raw(x)[*] y; }[*] a; | 01 07 08   | a[0].x=1, a[0].y[0]=<07>, a[0].y[1]=<08>
            0 | struct { uint8 x; if (x) { raw(0)[*] y; } }[*] a; | 00 01 02 | LIMIT_EXCEEDED a[1].y
            0 | uint8 x; struct { if (x) { uint8 y; } set x = 0; }[*] a; | 01 07 08 | LIMIT_EXCEEDED a
            0 | uint1[*] a;                           | a0          | a[0]=1, a[1]=0, a[2]=1, a[3]=0, a[4]=0, \
            a[5]=0, a[6]=0, a[7]=0
            """)
    void stopsAnOpenArrayThatReadsNothing(String trailer, String content, String message, String expected) {
        assertEquals(expected, result(trailed(trailer, content), message));
    }

    /** The first such element is enough: the work does not depend on the limits (TH-30). */
    @Test
    void stopsAtTheFirstElementThatReadsNothing() {
        CodecOptions options = CodecOptions.defaults().withLimit(Limit.LOOP_ITERATIONS, Integer.MAX_VALUE)
                .withLimit(Limit.EVALUATION_STEPS, Integer.MAX_VALUE).withLimit(Limit.MAP_ENTRIES, 1);
        WsgdCodec codec = Message.codec("struct Body { raw(0)[+] a; }", options);
        DecodeException error = assertThrows(DecodeException.class, () -> codec.decode(Message.bytes("01")));
        assertEquals(ErrorCode.LIMIT_EXCEEDED, error.code());
        assertEquals(Optional.of(Limit.LOOP_ITERATIONS), error.limit());
    }

    /** The limit on elements applies to calculated sizes, to the unit, and to open arrays. */
    @Test
    void limitsTheElements() {
        CodecOptions options = CodecOptions.defaults().withLimit(Limit.LOOP_ITERATIONS, 3);
        String sized = "struct P { } struct Body { uint8 n; P[n] a; }";
        assertEquals("n=3", result(Message.codec(sized, options), "03"));
        assertEquals("LIMIT_EXCEEDED a", result(Message.codec(sized, options), "04"));
        String open = "struct Body { uint8[*] a; }";
        assertEquals("a[0]=1, a[1]=2, a[2]=3", result(Message.codec(open, options), "01 02 03"));
        assertEquals("LIMIT_EXCEEDED a", result(Message.codec(open, options), "01 02 03 04"));
        DecodeException error = assertThrows(DecodeException.class, () -> Message.codec(
                "struct P { } struct Body { P[*] a; }").decode(Message.bytes("01")));
        assertEquals(Optional.of(Limit.LOOP_ITERATIONS), error.limit());
    }
}
