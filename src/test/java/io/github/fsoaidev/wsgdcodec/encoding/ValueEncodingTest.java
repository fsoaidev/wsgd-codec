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
import io.github.fsoaidev.wsgdcodec.testing.Message;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Writes every kind of value (FR-ENC-001, FR-ENC-002, FR-ENC-003, FR-ENC-008, FR-ENC-009, FR-ENC-010, FR-ENC-011,
 * FR-ENC-015, FR-ENC-021, FR-DSC-008). The expected bytes are worked out by hand.
 */
class ValueEncodingTest {

    /**
     * Each value takes its place, in the byte order in effect.
     *
     * @param order byte order outside the types
     * @param content content of the message
     * @param values the map
     * @param expected the bytes, then the diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            big    | uint16 a; int16 b;             | a=258, b=-2       | `0102fffe | `
            little | uint16 a; uint24 b;            | a=258, b=1        | `0201010000 | `
            big    | uint4 a; uint12 b;             | a=10, b=3021      | `abcd | `
            little | uint4 a; uint4 b;              | a=10, b=11        | `ab | `
            big    | int3 a; uint5 b;               | a=-1, b=1         | `e1 | `
            big    | uint1 a; uint8 b;              | a=1, b=255        | `ff80 | `
            big    | int64 a;                       | a=-2              | `fffffffffffffffe | `
            big    | int16{q=0.1} t;                | t=23.5d           | `00eb | `
            little | int16{q=0.1:o=-40} t;          | t=-16.5d          | `eb00 | `
            big    | float32 f;                     | f=1.5d            | `3fc00000 | `
            little | float64 f;                     | f=-2.0d           | `00000000000000c0 | `
            big    | bool8 a; bool16 b; bool8 c;    | a=true, b=true, c=false | `01000100 | `
            big    | char c; uint8 n;               | c=65, n=1         | `4101 | `
            big    | string s; uint8 n;             | s='ab', n=1       | `61620001 | `
            big    | string(4) s; uint8 n;          | s='ab', n=1       | `6162000001 | `
            big    | string_nl s; uint8 n;          | s='ab', n=1       | `61620a01 | `
            big    | string_nl(4) s;                | s='ab'            | `61620a00 | `
            big    | raw(3) r;                      | r=<0a0b0c>        | `0a0b0c | `
            big    | uint4 a; padding_bits p; uint8 b; | a=15, b=1      | `f001 | `
            big    | uint8 a; spare s; uint4 b;     | a=1, b=15         | `0100f0 | `
            big    | hide uint8 a;                  | a=7               | `07 | `
            big    | uint16 a; byte_order little_endian; uint16 b; | a=1, b=1 | `00010100 | `
            big    | uint16{byte_order=little_endian} a; uint16 b; | a=1, b=1 | `01000001 | `
            """)
    void writesValues(String order, String content, String values, String expected) {
        assertEquals(expected, Message.encode(Message.body(order, content), values));
    }

    /**
     * Structures, arrays and bitfields use the keys that decoding gives.
     *
     * @param order byte order outside the types
     * @param content content of the message
     * @param values the map
     * @param expected the bytes, then the diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            big    | struct { uint8 x; uint8 y; } p; | p.x=1, p.y=2     | `0102 | `
            big    | struct { uint8 x; } p; struct { uint8 x; } p; | p.x=1, p#2.x=2 | `0102 | `
            big    | uint8[3] a;                    | a[0]=1, a[2]=3    | `010003 | `
            big    | uint8[2][2] a;                 | a[0][1]=1, a[1][0]=2 | `00020100 | `
            big    | uint8[2] ""; uint8[2] "";            | [0]=1, [1]=2, [0]#2=3, [1]#2=4 | `01020304 | `
            big    | bitfield16 { uint4 low; uint8 high; } b; | b.low=1, b.high=2 | `0021 | `
            little | bitfield16 { uint4 low; uint8 high; } b; | b.low=1, b.high=2 | `2100 | `
            big    | bitfield8 { uint4{q=2} x; bool1 y; } b; uint8 n; | b.x=6, b.y=true, n=1 | `1301 | `
            big    | bitfield8 { uint8 x; } b; bitfield8 { uint2 x; } c; | b.x=255, c.x=1 | `ff01 | `
            """)
    void writesStructures(String order, String content, String values, String expected) {
        assertEquals(expected, Message.encode(Message.body(order, content), values));
    }

    /**
     * An absent value and a {@code null} one give the same bytes: the no-statement value as it is, otherwise 0.
     *
     * @param order byte order outside the types
     * @param type type of the field
     * @param expected the bytes, then the diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            big    | uint16                         | `0000 | `
            big    | uint16{q=0.1:ns=65535}         | `ffff | `
            little | uint16{ns=1}                   | `0100 | `
            big    | int8{ns=-1:max=-1}             | `ff | `
            big    | uint8{ns=9:max=5}              | `09 | `
            big    | float32{ns=1.5}                | `3fc00000 | `
            big    | float32{ns=0.1}                | `00000000 | `
            big    | uint8{ns=300}                  | `00 | `
            big    | string{ns="AB"}                | `414200 | `
            big    | string(3){ns="AB"}             | `414200 | `
            big    | string(1){ns="AB"}             | `00 | `
            big    | string_nl{ns="AB"}             | `41420a | `
            big    | string{ns=""}                  | `00 | `
            big    | bool8{min=1}                   | `00 | INVALID_DEFAULT a@0`
            big    | bool8                          | `00 | `
            big    | char                           | `00 | `
            big    | string(3)                      | `000000 | `
            big    | string_nl(2)                   | `0000 | `
            big    | string                         | `00 | `
            big    | string_nl                      | `0a | `
            big    | raw(2)                         | `0000 | `
            big    | uint8{min=5}                   | `00 | INVALID_DEFAULT a@0`
            big    | int8{max=-1}                   | `00 | INVALID_DEFAULT a@0`
            big    | uint8{o=3:max=2}               | `00 | INVALID_DEFAULT a@0`
            big    | uint8{o=3:min=3}               | `00 | `
            big    | Kind                           | `00 | INVALID_DEFAULT a@0`
            big    | Zero                           | `00 | `
            """)
    void writesMissingValues(String order, String type, String expected) {
        var codec = Message.codec("byte_order " + order + "_endian; enum8 Kind { one 1 } enum8 Zero { none 0 }"
                + " struct Body { " + type + " a; }");
        assertEquals(expected, Message.encode(codec, ""));
        assertEquals(expected, Message.encode(codec, "a=null"));
    }

    /** A missing member of a bitfield follows the same rules. */
    @Test
    void writesMissingMembers() {
        assertEquals("0730 | INVALID_DEFAULT b.y@0", Message.encode(Message.body("big",
                "bitfield16 { uint4 x; uint4{ns=3} s; uint4{ns=7} z; uint4{min=1} y; } b;"), ""));
    }

    /**
     * The ranges apply to the value that a reader gets.
     *
     * @param type type of the field
     * @param value value of the map
     * @param expected the bytes, or the code of the error
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8{min=5}                 | 5        | 05
            uint8{min=5}                 | 4        | VALUE_OUT_OF_RANGE
            int8{min=-5:max=-1}          | -3       | fd
            int8{min=-5:max=-1}          | 0        | VALUE_OUT_OF_RANGE
            int16{q=0.1:max=10}          | 10.04d   | 0064
            int16{q=0.1:max=10}          | 10.06d   | VALUE_OUT_OF_RANGE
            int16{q=0.1:min=0}           | -0.04d   | 0000
            float32{max=1}               | 1.0d     | 3f800000
            float32{max=1}               | NaNd     | 7fc00000
            bool8{min=1}                 | true     | 01
            bool8{min=1}                 | false    | VALUE_OUT_OF_RANGE
            string{ns="ab"}              | 'ab'     | VALUE_DOES_NOT_FIT
            string(3){ns="ab"}           | 'ab'     | VALUE_DOES_NOT_FIT
            string{ns="ab"}              | 'a'      | 6100
            uint8{ns=9:max=5}            | 9        | VALUE_DOES_NOT_FIT
            uint16{q=0.1:ns=65535}       | 6553.5d  | VALUE_DOES_NOT_FIT
            uint8                        | 256      | VALUE_DOES_NOT_FIT
            uint8                        | 1.0d     | WRONG_VALUE_TYPE
            uint8                        | 'a'      | WRONG_VALUE_TYPE
            bool8                        | 1        | WRONG_VALUE_TYPE
            string(2)                    | 'abc'    | VALUE_DOES_NOT_FIT
            string(2)                    | 1        | WRONG_VALUE_TYPE
            string                       | <00>     | WRONG_VALUE_TYPE
            char                         | 'a'      | WRONG_VALUE_TYPE
            char                         | 128      | VALUE_DOES_NOT_FIT
            char                         | -1       | ff
            raw(2)                       | <01>     | VALUE_DOES_NOT_FIT
            raw(1)                       | 'a'      | WRONG_VALUE_TYPE
            Kind                         | 'one'    | 01
            Kind                         | 1        | 01
            Kind                         | 'two'    | UNKNOWN_ENUM_MEMBER
            Kind                         | true     | WRONG_VALUE_TYPE
            """)
    void checksTheValues(String type, String value, String expected) {
        var codec = Message.codec("byte_order big_endian; enum8 Kind { one 1 } struct Body { uint8 n; "
                + type + " a; }");
        if (Character.isUpperCase(expected.charAt(0))) {
            EncodeException error = assertThrows(EncodeException.class,
                    () -> Message.encode(codec, "n=1, a=" + value));
            assertEquals(expected + " a@8", error.code() + " " + error.key().orElseThrow() + "@"
                    + error.bitOffset().orElseThrow());
            assertEquals(6, error.location().orElseThrow().line());
        } else {
            assertEquals("01" + expected + " | ", Message.encode(codec, "n=1, a=" + value));
        }
    }

    /** A number that no member has is written, and reported. */
    @Test
    void writesUnknownMembers() {
        assertEquals("09 | UNKNOWN_ENUM_VALUE a@0",
                Message.encode(Message.codec("enum8 Kind { one 1 } struct Body { Kind a; }"), "a=9"));
    }

    /** The key of a failure is the one of the map, even when it is not the path (ADR 0015). */
    @Test
    void namesTheExactKey() {
        EncodeException error = assertThrows(EncodeException.class, () -> Message.encode(
                Message.body("big", "uint8[1] \"\"; uint8[1] \"\";"), "[0]=1, [0]#2='a'"));
        assertEquals("[0]#2", error.key().orElseThrow());
    }
}
