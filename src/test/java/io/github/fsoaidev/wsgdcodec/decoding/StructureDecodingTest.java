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

import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Decodes enums, bitfields, structures, arrays and aliases, with values worked out by hand (FR-DEC-001, FR-DEC-003,
 * FR-DEC-010, FR-DEC-011, FR-DEC-012, FR-DEC-023, FR-DEC-025, FR-MAP-001, FR-MAP-002, FR-MAP-003, FR-MAP-006).
 */
class StructureDecodingTest {

    /** Definitions that the contents under test can use. */
    private static final String TYPES = """
            byte_order big_endian;
            enum8 Sky { clear 0 cloudy - storm 0x10 thunder 0x10 }
            enum8 Drift { left -1 none 0 }
            enum16 Wide { one 1 many 0x100 }
            enum24 Large { one 1 many 0x10000 }
            enum32 Huge { one 1 many 0x1000000 }
            enum3 Small { off 0 on 5 }
            struct Point { int8 x; int8 y; }
            struct Empty { }
            struct Pair { uint16 a; uint16 b; }
            struct Mix { uint16 a; byte_order big_endian; uint16 b; }
            struct Switching { uint16 a; byte_order little_endian; }
            bitfield8 Flags { uint2 low; Small mode; bool1 on; }
            alias Level uint16{ns=0xffff};
            alias Little Level{byte_order=little_endian};
            alias Other Little{ns=1};
            alias Title string(3);
            alias Corner Point;
            """;

    /**
     * Loads a description that uses these types.
     *
     * @param content content of the main type
     * @return the codec
     */
    private static WsgdCodec body(String content) {
        return Message.codec(TYPES + "struct Body { " + content + " }");
    }

    /**
     * Each content gives the keys and the values expected.
     *
     * @param content content of the main type
     * @param message the bytes
     * @param expected values, then diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            Sky a; Sky b; Sky c; | 00 01 10 | `a='clear', b='cloudy', c='storm' | `
            uint8 z; Sky a; | 00 07 | `z=0, a=7 | UNKNOWN_ENUM_VALUE a@8`
            Drift a; Drift b; | ff fe | `a='left', b=-2 | UNKNOWN_ENUM_VALUE b@8`
            Wide a; byte_order little_endian; Wide b; | 00 01 00 01 | `a='one', b='many' | `
            Large a; byte_order little_endian; Large b; | 00 00 01 00 00 01 | `a='one', b='many' | `
            Huge a; byte_order little_endian; Huge b; | 00 00 00 01 00 00 00 01 | `a='one', b='many' | `
            Small a; uint5 b; | a3 | `a='on', b=3 | `
            Flags f; | 36 | `f.low=2, f.mode='on', f.on=true | `
            Flags f; | d2 | `f.low=2, f.mode=4, f.on=false | UNKNOWN_ENUM_VALUE f.mode@0, DISCARDED_BITS f@0`
            uint8 z; Flags ""; | 00 34 | `z=0, low=0, mode='on', on=true | `
            bitfield16 { uint4 a; uint12 b; } f; | 12 34 | `f.a=4, f.b=291 | `
            byte_order little_endian; bitfield16 { uint4 a; uint12 b; } f; | 12 34 | `f.a=2, f.b=833 | `
            bitfield24 { uint8 a; uint16 b; } f; | 01 02 03 | `f.a=3, f.b=258 | `
            byte_order little_endian; bitfield24 { uint8 a; uint16 b; } f; | 01 02 03 | `f.a=1, f.b=770 | `
            bitfield32 { uint1 a; uint31 b; } f; | 80 00 00 01 | `f.a=1, f.b=1073741824 | `
            byte_order little_endian; bitfield32 { uint1 a; uint31 b; } f; | 80 00 00 01 | `f.a=0, f.b=8388672 | `
            bitfield32 { uint32 a; } f; | ff ff ff ff | `f.a=4294967295 | `
            bitfield8 { uint4{ns=15} a; uint2 ""; uint2 b; } f; | 9f | `f.a=null, f=1, f.b=2 | `
            Point p; | 01 ff | `p.x=1, p.y=-1 | `
            struct { Point a; struct { int8 z; } b; } c; | 01 02 03 | `c.a.x=1, c.a.y=2, c.b.z=3 | `
            Point ""; Point ""; | 01 02 03 04 | `x=1, y=2, x#2=3, y#2=4 | `
            Point p; Point p; int8 p; | 01 02 03 04 05 | `p.x=1, p.y=2, p#2.x=3, p#2.y=4, p#3=5 | `
            Empty e; Point e; | 01 02 | `e#2.x=1, e#2.y=2 | `
            uint8 ""; uint8 ""; | 01 02 | `=1, #2=2 | `
            uint8[3] a; | 01 02 03 | `a[0]=1, a[1]=2, a[2]=3 | `
            uint8[0] a; uint8[1] b; | 01 | `b[0]=1 | `
            uint8[2][3] a; | 01 02 03 04 05 06 | `a[0][0]=1, a[1][0]=2, a[0][1]=3, a[1][1]=4, a[0][2]=5, a[1][2]=6 | `
            Point[2] p; | 01 02 03 04 | `p[0].x=1, p[0].y=2, p[1].x=3, p[1].y=4 | `
            struct { int8 z; }[2] s; | 01 02 | `s[0].z=1, s[1].z=2 | `
            Point[1] ""; Point[1] ""; | 01 02 03 04 | `[0].x=1, [0].y=2, [0].x#2=3, [0].y#2=4 | `
            bitfield8 { uint8 a; }[2] f; | 02 01 | `f[0].a=2, f[1].a=1 | `
            Level a; Little b; Other c; | 00 01 00 01 00 01 | `a=1, b=256, c=256 | `
            Level a; Little b; Other c; Other d; | ff ff ff ff 01 00 ff ff | `a=null, b=null, c=null, d=65535 | `
            Little{byte_order=big_endian:ns=2} a; | 00 01 | `a=1 | `
            Title t; Corner c; | 41 42 43 01 02 | `t='ABC', c.x=1, c.y=2 | `
            uint8 a; error "wrong"; fatal "worse"; | 01 | `a=1 | REPORTED_BY_DESCRIPTION@8, REPORTED_BY_DESCRIPTION@8`
            """)
    void decodesContent(String content, String message, String expected) {
        assertEquals(expected, Message.show(body(content).decode(Message.bytes(message))));
    }

    /**
     * The byte order is a state of the message. One given to a field ends with this field (AMB-30).
     *
     * @param content content of the main type
     * @param message the bytes
     * @param expected the values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            Switching s; uint16 c; | 00 01 00 01 | `s.a=1, c=256`
            byte_order little_endian; uint4 a; bool1 b; Small c; uint16 d; | 1d 00 01 | `a=1, b=true, c='on', d=256`
            uint3{byte_order=little_endian} a; uint5 b; uint16 c; | a3 00 01 | `a=5, b=3, c=1`
            Switching[2] s; | 00 01 00 01 | `s[0].a=1, s[1].a=256`
            uint16{byte_order=little_endian} a; uint16 b; | 00 01 00 01 | `a=256, b=1`
            Pair{byte_order=little_endian} p; uint16 c; | 00 01 00 01 00 01 | `p.a=256, p.b=256, c=1`
            byte_order little_endian; Mix p; uint16 c; | 00 01 00 01 00 01 | `p.a=256, p.b=1, c=1`
            byte_order little_endian; Mix{byte_order=little_endian} p; int16 c; | 000100010001 | `p.a=256, p.b=1, c=256`
            byte_order little_endian; uint16{byte_order=big_endian} a; uint16 b; | 00 01 00 01 | `a=1, b=256`
            """)
    void followsTheByteOrder(String content, String message, String expected) {
        assertEquals(expected, Message.decode(body(content), message));
    }

    /** A little endian header can precede a big endian body, and the next message starts again (AMB-30). */
    @Test
    void readsLittleEndianHeaderThenBigEndianBody() {
        WsgdCodec codec = Message.codec("""
                byte_order little_endian;
                struct Start { uint16 code; uint32 size; byte_order big_endian; }
                struct Body { Start start; uint16 speed; struct { uint32 count; } last; }
                """);
        for (int i = 0; i < 2; i++) {
            assertEquals("start.code=513, start.size=16777216, speed=258, last.count=1",
                    Message.decode(codec, "01 02  00 00 00 01  01 02  00 00 00 01"));
        }
    }

    /** The main type can be a bitfield, or an alias with its own order. */
    @Test
    void acceptsOtherMainTypes() {
        assertEquals("low=2, high=833", Message.decode(Message.codec("""
                byte_order big_endian;
                bitfield16 Bits { uint4 low; uint12 high; }
                alias Body Bits{byte_order=little_endian};
                """), "12 34"));
    }

    /** The place of a remark is the one of its field, or of the bitfield for the bits that no member holds. */
    @Test
    void locatesRemarks() {
        List<Integer> places = Message.codec("""
                byte_order big_endian; enum2 Few { one 1 }
                struct Body {
                  bitfield8 {
                    Few a;
                    bool1 b; } f;
                  bool8 c;
                }
                """).decode(Message.bytes("80 05")).diagnostics().kept().stream()
                .map(one -> one.location().orElseThrow().line() - Message.FIRST_LINES).toList();
        assertEquals(List.of(4, 3, 6), places);
    }
}
