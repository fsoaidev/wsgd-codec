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
import io.github.fsoaidev.wsgdcodec.api.DescriptionException;
import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.util.HexFormat;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Transformations by an expression, {@code tei} and {@code tef}, in both directions (FR-DEC-008, FR-ENC-008,
 * FR-MAP-008, ADR 0034). Every expected value and byte is calculated by hand.
 */
class ExpressionTransformationTest {

    /**
     * Loads a content.
     *
     * @param content content of the main type
     * @return the codec
     */
    private static WsgdCodec codec(String content) {
        return Message.codec("byte_order big_endian; const uint8 K::a = 2; alias Plus uint8{tei=this + 1};"
                + " alias Max Plus{max=3}; alias Missing uint8{ns=10}; bitfield8 B { uint4{tei=this * 3} a; uint4 b; }"
                + " struct Body { " + content + " }");
    }

    /**
     * Decodes a message, or shows the failure.
     *
     * @param codec the codec
     * @param message the bytes
     * @return the values and the diagnostics, or the code of the failure with its key
     */
    private static String decode(WsgdCodec codec, String message) {
        try {
            return Message.show(codec.decode(Message.bytes(message)));
        } catch (DecodeException e) {
            return e.code() + " " + e.key().orElse("-");
        }
    }

    /**
     * Encodes a map, or shows the failure.
     *
     * @param codec the codec
     * @param values the map
     * @return the bytes and the diagnostics, or the code of the failure with its key
     */
    private static String encode(WsgdCodec codec, String values) {
        try {
            return Message.encode(codec, values);
        } catch (EncodeException e) {
            return e.code() + " " + e.key().orElse("-");
        }
    }

    /**
     * The values are those of the expression, and give the same bytes back.
     *
     * @param content content of the main type
     * @param message the bytes
     * @param expected the values, with their Java type: {@code d} ends a float
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8{tei=this * 2 + 1} a; | 0a | a=21
            uint8{tei=this * 1000} a; | 0a | a=10000
            uint8{tei=0 - this} a; | 0a | a=-10
            uint8{tei=-this + 3} a; | 0a | a=-7
            uint8{ns=10}{tei=this + 1} a; | 0a | a=null
            uint8{ns=10}{tei=this + 1} a; | 0b | a=12
            Missing{tei=this + 1} a; | 0a | a=null
            uint8{tef=this * 0.5} a; | 0a | a=5.0d
            uint8{tef=this * 0.5} a; | 0b | a=5.5d
            uint8{tef=this * 0.1 + 0.2} a; | 03 | a=0.5d
            uint8{tef=this / 4.0} a; | 03 | a=0.75d
            uint8{tef=this > 5 ? this - 4.5 : 0.5} a; | 0a | a=5.5d
            uint8{tei=this > 5 ? this - 5 : 0} a; | 08 | a=3
            uint8{tei=this << 4} a; | 03 | a=48
            uint8{tei=this ^ 3} a; | 01 | a=2
            uint8{tei=this + K::a} a; | 03 | a=5
            uint8{tei=(this - 1) * 4 - 2} a; | 03 | a=6
            uint8{tei=this + this} a; | 03 | a=6
            uint4{tei=this * this} a; uint4 b; | 35 | a=9, b=5
            int8{tei=this * 2} a; | f9 | a=-14
            int16{tef=this * 0.5 + 1} a; | ff f9 | a=-2.5d
            char{tei=this + 1} a; | 41 | a=66
            char{tef=this * 0.5} a; | 41 | a=32.5d
            int64{tei=this - 1} a; | 00 20 00 00 00 00 00 02 | a=9007199254740993
            float32{tef=this * 2} a; | 40 20 00 00 | a=5.0d
            float32{tef=this * 2} a; | 80 00 00 00 | a=-0.0d
            float32{tef=this * 2} a; | 7f 80 00 00 | a=Infinityd
            float32{tef=0 - this} a; | 7f 80 00 00 | a=-Infinityd
            float32{tef=this / 2} a; | 40 20 00 00 | a=1.25d
            float64{tef=this - 0.25} a; | 40 04 00 00 00 00 00 00 | a=2.25d
            Plus a; | 03 | a=4
            uint8 n; uint8{tei=this + n} a; | 02 03 | n=2, a=5
            uint8{ns=2} n; uint8{tei=this + n} a; | 02 03 | n=null, a=5
            uint8 n; uint8{tei=n > 1 ? this * n : this} a; | 02 03 | n=2, a=6
            uint8 n; set n = n + 1; uint8{tei=this * n} a; | 02 03 | n=2, a=9
            uint8{tei=this * 2} a; uint8{tei=this + a} b; | 02 03 | a=4, b=7
            uint8{tei=this + 1}[3] a; | 01 02 03 | a[0]=2, a[1]=3, a[2]=4
            uint8 a; uint8{tei=this + a}[2] a; | 01 01 02 | a=1, a#2[0]=2, a#2[1]=3
            B b; | 52 | b.a=6, b.b=5
            uint8 n; var uint8{tei=this + 1} v = n; var int16 w = v; | 05 | n=5, v=6, w=6
            uint8 n; var uint8{tef=this * 0.5} v = n; | 05 | n=5, v=2.5d
            uint8{tei=this - 1} n; uint8[n] a; | 03 07 08 | n=2, a[0]=7, a[1]=8
            uint8{tei=this * 2} a; if (a == 4) { uint8 b; } | 02 05 | a=4, b=5
            """)
    void transformsBothWays(String content, String message, String expected) {
        WsgdCodec codec = codec(content);
        assertEquals(expected + " | ", decode(codec, message));
        assertEquals(message.replace(" ", "") + " | ",
                Message.encode(codec, codec.decode(Message.bytes(message)).values()));
    }

    /**
     * A reader gets no value, or reports it.
     *
     * @param content content of the main type
     * @param message the bytes
     * @param expected the values and the diagnostics, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8{tei=this * 0.5} a; | 0a | EVALUATION_FAILED a
            uint8{tef=this * 2} a; | 0a | EVALUATION_FAILED a
            uint8{tei=this > 5 ? this - 5 : this * 0.5} a; | 02 | EVALUATION_FAILED a
            uint8{tei='a'} a; | 0a | EVALUATION_FAILED a
            uint8{tei=10 / this} a; | 00 | EVALUATION_FAILED a
            float32{tei=this * 2} a; | 40 20 00 00 | EVALUATION_FAILED a
            int64{tei=this + 1} a; | 7f ff ff ff ff ff ff ff | ARITHMETIC_OVERFLOW a
            uint8{tei=this + 1}{max=9} a; | 0a | `a=11 @VALUE_OUT_OF_RANGE a@0`
            uint8{max=9}{tei=this + 1} a; | 08 | `a=9 @`
            Max a; | 03 | `a=4 @VALUE_OUT_OF_RANGE a@0`
            uint8{tei=this > 5} a; | 0a | `a=1 @`
            uint8{tef=1.0 / this} a; | 00 | EVALUATION_FAILED a
            uint8{tei=7} a; | 0a | `a=7 @`
            uint8[2] r; uint8{tei=r[this]} a; | 05 06 01 | UNSUPPORTED_CONSTRUCT a
            """)
    void reportsWhatAReaderCannotUse(String content, String message, String expected) {
        assertEquals(expected.replace(" @", " | "), decode(codec(content), message));
    }

    /**
     * One raw value at most is written, and never one chosen among several.
     *
     * @param content content of the main type
     * @param values the map
     * @param expected the bytes and the diagnostics, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8{tei=this > 5 ? this - 5 : 0} a; | a=3 | `08 @`
            uint8{tei=this > 5 ? this - 5 : 0} a; | a=0 | NOT_ENCODABLE a
            uint8{tei=this / 10} a; | a=3 | NOT_ENCODABLE a
            uint8{tei=this / 200} a; | a=3 | NOT_ENCODABLE a
            uint8{tei=7} a; | a=7 | NOT_ENCODABLE a
            uint8{tei=7} a; | a=8 | NOT_ENCODABLE a
            uint8{tei=this * this} a; | a=9 | NOT_ENCODABLE a
            uint4{tei=this * this} a; uint4 b; | a=10 | VALUE_DOES_NOT_FIT a
            uint4{tei=this / 2} a; uint4 b; | a=3 | NOT_ENCODABLE a
            uint8{tei=this * 2 + 1} a; | a=22 | `0a @`
            uint8{tei=this * 2 + 1} a; | a=20 | `0a @`
            uint8{tei=this * 2 + 1} a; | a=512 | VALUE_DOES_NOT_FIT a
            uint8{tei=this * 2 + 1} a; | a=0.5d | WRONG_VALUE_TYPE a
            uint8{tei=this ^ 3} a; | a=300 | VALUE_DOES_NOT_FIT a
            uint8{tei=this * 0 + 1} a; | a=1 | NOT_ENCODABLE a
            uint8{tei=this * 0.5} a; | a=5 | VALUE_DOES_NOT_FIT a
            uint8{tef=this * 0.5} a; | a=5.2d | `0a @`
            uint8{tef=this * 0.5} a; | a=5 | `0a @`
            uint8{tef=this * 0.5} a; | a=NaNd | VALUE_DOES_NOT_FIT a
            uint8{tef=1.0 / this} a; | a=0.5d | NOT_ENCODABLE a
            float32{tef=this * 2} a; | a=1e39d | VALUE_DOES_NOT_FIT a
            float32{tef=this * 2} a; | a=NaNd | `7fc00000 @`
            uint8{ns=10}{tei=this + 1} a; | a=11 | VALUE_DOES_NOT_FIT a
            uint8{ns=10}{tei=this + 1} a; | | `0a @`
            uint8{ns=3}{tei=this ^ 1} a; | a=2 | VALUE_DOES_NOT_FIT a
            uint8{tei=this + 1} a; | | `00 @`
            uint8{tei=this + 1}{min=5} a; | | `00 @INVALID_DEFAULT a@0`
            uint8{tei=this + 1}{max=5} a; | a=6 | VALUE_OUT_OF_RANGE a
            uint8{tei=10 / this} a; | | EVALUATION_FAILED a
            uint8{tei=+this + 1} a; | a=4 | `03 @`
            uint8{tei=!this} a; | a=0 | NOT_ENCODABLE a
            uint8{tei=this << 1 << 1} a; | a=12 | NOT_ENCODABLE a
            uint8{tei=this << 64} a; | a=12 | VALUE_DOES_NOT_FIT a
            uint8{tei=this << 62 << 0} a; | a=1 | NOT_ENCODABLE a
            uint8{tei=this * 9223372036854775807} a; | a=9223372036854775807 | `01 @`
            uint8{tei=this + 9223372036854775807} a; | a=9223372036854775807 | `00 @`
            uint8{tei=this * 2 + 9223372036854775807 - 9223372036854775807} a; | a=2 | VALUE_DOES_NOT_FIT a
            uint8{tef=1.5 - this} a; | a=-1.5d | `03 @`
            uint8{tei=2 * 3 * this} a; | a=18 | `03 @`
            uint8{tei=0 * this + 1} a; | a=1 | NOT_ENCODABLE a
            uint8{tei=1 / (this + 1)} a; | a=1 | NOT_ENCODABLE a
            uint8{tei='t' + this} a; | a=1 | VALUE_DOES_NOT_FIT a
            uint8{tei=this + 't'} a; | a=1 | VALUE_DOES_NOT_FIT a
            uint8{tef=this * 1.5 / 2 * 4} a; | a=9d | `03 @`
            uint8{tef=this / 2 * 1.5} a; | a=1.5d | NOT_ENCODABLE a
            uint8 n; uint8{tei=this + 10 / n} a; | n=0, a=3 | VALUE_DOES_NOT_FIT a
            uint8 n; uint8{tei=10 / n + this} a; | n=5, a=3 | `0501 @`
            float32{tef=this > 5 ? this - 4.5 : 0.5} a; | a=5.5d | `41200000 @`
            float32{tef=this > 5 ? this - 4.5 : 0.5} a; | a=0.1d | VALUE_DOES_NOT_FIT a
            float64{tef=this ** 2} a; | a=4d | NOT_ENCODABLE a
            float64{tef=this ** 2} a; | a=Infinityd | `7ff0000000000000 @`
            float64{tef=this ** 2} a; | a=-Infinityd | NOT_ENCODABLE a
            uint8 n; uint8{tei=this + n} a; | a=3 | `0003 @`
            uint8 n; uint8{tei=this + n} a; uint8[n] b; | a=3, b[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8{tei=this + n} a; uint8[n] b; | n=1, a=3, b[0]=1 | `010201 @`
            uint8 n; uint8{tei=this + n} a; uint8[n] b; | n=2, a=3, b[0]=1 | BRANCH_CHANGED_BY_LENGTH n
            uint8{tei=this - 1} n; uint8[n] a; | a[1]=8 | `030008 @`
            uint8{tei=this * 2} n; uint8[n] a; | a[1]=8 | `010008 @`
            uint8{tei=this * 2} n; uint8[n] a; | a[0]=8 | LENGTH_INCONSISTENT n
            uint8{tei=this * 2} n; uint8[n - 1] a; | a[0]=8 | `0108 @`
            uint8{tei=this / 2} n; uint8[n] a; | a[0]=8 | LENGTH_REQUIRED n
            uint8{tei=this > 9 ? this - 9 : 0} n; uint8[n] a; | n=7, a[0]=8 | `0a08 @LENGTH_REPLACED n@0`
            uint8{ns=2}{tei=this - 1} n; uint8[n] a; | n=null, a[1]=8 | `020008 @`
            uint8{ns=2}{tei=this - 1} n; uint8[n] a; | a[1]=8 | `030008 @`
            uint8 n; var uint8{tei=this + 1} c = n; uint8[c] a; | a[0]=8 | LENGTH_REQUIRED n
            uint8 n; var uint8{tei=this + 1} c = n; uint8[c] a; | n=1, a[1]=8 | `010008 @`
            uint8{tei=10 / this} n; uint8 m; uint8[m] a; if (m == 9) { uint8[n] b; } | a[0]=1 | EVALUATION_FAILED n
            """)
    void writesTheOnlyRawValue(String content, String values, String expected) {
        assertEquals(expected.replaceAll(" @(?=[A-Z]|$)", " | "), encode(codec(content), values == null ? "" : values));
    }

    /** The identifier is the result of the transformation (ADR 0034). */
    @Test
    void choosesTheMessageWithTheResult() {
        String text = "MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Any(kind)\nPROTO_TYPE_DEFINITIONS"
                + " struct Header { uint8 n; uint8{tei=%s} kind; } switch Any { case 1 : Header h; uint8 a; }";
        WsgdCodec codec = Message.load(text.formatted("this - 1"), CodecOptions.defaults());
        assertEquals("@id=1, h.n=5, h.kind=1, a=9 | ", decode(codec, "05 02 09"));
        assertEquals("050209 | ", encode(codec, "@id=1, h.n=5, a=9"));
        assertEquals("NO_MATCHING_CASE @id", encode(codec, "@id=2"));
        WsgdCodec ambiguous = Message.load(text.formatted("this / 2"), CodecOptions.defaults());
        assertEquals("NOT_ENCODABLE @id", encode(ambiguous, "@id=1"));
        WsgdCodec other = Message.load(text.formatted("this - n"), CodecOptions.defaults());
        assertEquals("@id=1, h.n=5, h.kind=1, a=9 | ", decode(other, "05 06 09"));
        assertEquals("UNSUPPORTED_CONSTRUCT @id", encode(other, "@id=1, h.n=5, a=9"));
    }

    /** The total length goes through both expressions. */
    @Test
    void computesATransformedTotalLength() {
        WsgdCodec codec = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_TOTAL_LENGTH size - 1\n"
                + "MSG_MAIN_TYPE Body\nPROTO_TYPE_DEFINITIONS"
                + " struct Header { uint8 kind; uint8{tei=this * 2 + 1} size; } struct Body { Header h; uint8[*] a; }",
                CodecOptions.defaults());
        // 4 bytes: size is 5, so its byte is 2.
        assertEquals("01020708 | ", encode(codec, "h.kind=1, a[0]=7, a[1]=8"));
        assertEquals("h.kind=1, h.size=5, a[0]=7, a[1]=8 | ", decode(codec, "01 02 07 08"));
        assertEquals("LENGTH_INCONSISTENT h.size", encode(codec, "h.kind=1, a[0]=7"));
    }

    /**
     * Two transformations of the same value are refused at load.
     *
     * @param type type of the field
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8{tei=this}{tef=this * 0.5}
            uint8{tei=this}{tei=this}
            uint8{q=2}{tei=this}
            uint8{tei=this}{o=2}
            Plus{tei=this}
            Plus{q=2}
            Twice{tei=this}
            Twice{tef=this * 0.5}
            bool8{tei=this}
            string{tei=this}
            raw(1){tef=this}
            E{tei=this}
            """)
    void refusesTwoTransformations(String type) {
        assertEquals(ErrorCode.INVALID_DEFINITION, assertThrows(DescriptionException.class, () -> Message.codec(
                "alias Plus uint8{tei=this + 1}; alias Twice uint8{q=2}; enum8 E { one 1 } struct Body { " + type
                        + " a; }")).code());
    }

    /**
     * The load tells when several raw values can give the same value (FR-ENC-008).
     *
     * @param value the transformation
     * @param isInvertible false if the load must tell it
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8{tei=this * 2 + 1} | true
            uint8{tei=3 - this} | true
            uint8{tei=3 * this * 2} | true
            uint8{tei=-this} | true
            uint8{tei=this << 2} | true
            uint8{tei=this ^ 5} | true
            uint8{tei=1 + 2 + (this - n)} | true
            uint8{tef=this / 2.0} | true
            float32{tef=this / 2} | true
            uint8{tei=this / 2} | false
            uint8{tei=2 / this} | false
            uint8{tei=1 << this} | false
            uint8{tei=this << 1 << 1} | false
            uint8{tei=this * 0} | false
            uint8{tei=0 * this} | false
            uint8{tei=this * n} | false
            uint8{tei=this + this} | false
            uint8{tei=!this} | false
            uint8{tei=this > 5} | false
            uint8{tei=this > 5 ? this : 0} | false
            uint8{tei=7} | false
            uint8{tei=n * 2} | false
            """)
    void tellsWhatCannotAlwaysBeUndone(String value, boolean isInvertible) {
        assertEquals(isInvertible ? "" : "TRANSFORMATION_NOT_INVERTIBLE", Message.codec(
                "byte_order big_endian; struct Body { uint8 n; " + value + " a; }").loadDiagnostics()
                .kept().stream().map(one -> one.code().name())
                .reduce("", String::concat));
    }

    /**
     * Every raw value of 8 bits comes back, for a linear expression (FR-ENC-008).
     *
     * @param type type of the field
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8{tei=this * %d + %d}
            int8{tei=%2$d - this * %1$d}
            uint8{tei=%2$d + %1$d * (this - 3)}
            uint8{tef=this * %d + %d.25}
            int8{tef=(this + 0.1) * %d / 7.0 - %d}
            uint8{tef=-this / %d.5 + %d}
            """)
    void givesEveryRawValueBack(String type) {
        for (int[] numbers : new int[][] {{1, 0}, {2, 1}, {7, 100}, {255, 9}, {100_000, 3}}) {
            WsgdCodec codec = codec(type.formatted(numbers[0], numbers[1]) + "[256] a;");
            byte[] message = new byte[256];
            for (int raw = 0; raw < message.length; raw++) {
                message[raw] = (byte) raw;
            }
            String bytes = HexFormat.of().formatHex(message);
            assertEquals(bytes + " | ", Message.encode(codec, codec.decode(ByteBuffer.wrap(message)).values()));
        }
    }

    /**
     * A transformation follows its raw value and the lengths that it uses, whatever changes last. The result is always
     * the same: it was once found in an order that changed from one run to the next (FR-ENC-008).
     *
     * @param content content of the main type
     * @param values the map
     * @param expected the bytes and the diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 n; uint8{tei=this ^ n}[3] x; uint8[n] a; | n=3, x[0]=10, x[1]=11, x[2]=12, a[2]=1 | 0309080f000001
            uint8 n; uint8{tei=this + n}[3] x; uint8[n] a; | n=3, x[0]=10, x[1]=11, x[2]=12, a[2]=1 | 03070809000001
            uint8 n; uint8 m; uint8[n - 1] b; uint8{tei=this - n}[2][3] n; uint8[m][n] a; \
            | n=0, m=45, n#2[0][0]=1 | 002d010000000000 @INVALID_SIZE b@16
            """)
    void followsTheRawValueAndTheLengths(String content, String values, String expected) {
        WsgdCodec codec = codec(content);
        for (int round = 0; round < 64; round++) {
            assertEquals(expected.contains("@") ? expected.replace(" @", " | ") : expected + " | ",
                    encode(codec, values));
        }
    }

    /** An integer beyond 64 bits is the value of no raw value. */
    @Test
    void refusesALargerIntegerThanAnyResult() {
        for (String type : new String[] {"uint8{tei=this ^ 3}", "uint8{tei=this * 2}"}) {
            assertEquals(ErrorCode.VALUE_DOES_NOT_FIT, assertThrows(EncodeException.class, () -> Message.encode(
                    codec(type + " a;"), Map.of("a", BigInteger.TWO.pow(70)))).code());
        }
    }
}
