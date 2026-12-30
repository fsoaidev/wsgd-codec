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
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Decodes each basic type, with values worked out by hand (FR-DEC-002, FR-DEC-003, FR-DEC-007, FR-DEC-018, FR-DEC-023,
 * FR-MAP-004, FR-MAP-008, FR-CFG-001).
 */
class BasicTypeDecodingTest {

    /**
     * The same bytes give one value for each byte order.
     *
     * @param type type of the field
     * @param message the bytes
     * @param big value in big endian
     * @param little value in little endian
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8 | ff | 255 | 255
            int8 | ff | -1 | -1
            schar | 80 | -128 | -128
            uchar | 80 | 128 | 128
            uint16 | 01 02 | 258 | 513
            int16 | ff fe | -2 | -257
            uint24 | 01 02 03 | 66051 | 197121
            int24 | ff ff fe | -2 | -65537
            uint32 | ff 00 00 01 | 4278190081 | 16777471
            int32 | 80 00 00 01 | -2147483647 | 16777344
            uint40 | 01 02 03 04 05 | 4328719365 | 21542142465
            int40 | ff ff ff ff fe | -2 | -4294967297
            uint48 | 01 02 03 04 05 06 | 1108152157446 | 6618611909121
            int48 | ff ff ff ff ff fe | -2 | -1099511627777
            int64 | 80 00 00 00 00 00 00 01 | -9223372036854775807 | 72057594037928064
            bool8 | 01 | true | true
            bool16 | 00 00 | false | false
            bool16 | 00 01 | true | true
            bool32 | 00 00 00 00 | false | false
            bool32 | 01 00 00 00 | true | true
            """)
    void appliesTheByteOrder(String type, String message, String big, String little) {
        assertEquals("v=" + big, Message.decode(Message.body("big", type + " v;"), message));
        assertEquals("v=" + little, Message.decode(Message.body("little", type + " v;"), message));
    }

    /** Floats follow the byte order too. The values are the ones of the format IEEE 754, worked out by hand. */
    @Test
    void readsFloats() {
        WsgdCodec big = Message.body("big", "float32 a; float64 b;");
        WsgdCodec little = Message.body("little", "float32 a; float64 b;");
        String message = "3f c0 00 00  c0 00 00 00 00 00 00 00";
        assertEquals(Map.of("a", 1.5, "b", -2.0), big.decode(Message.bytes(message)).values());
        // The same bytes are 0x0000c03f, which is 49215, and 0xc0, which is 192: both without exponent.
        assertEquals(Map.of("a", Math.scalb(49215.0, -149), "b", Math.scalb(192.0, -1074)),
                little.decode(Message.bytes(message)).values());
        assertEquals(Map.of("a", 1.5, "b", -2.0),
                little.decode(Message.bytes("00 00 c0 3f  00 00 00 00 00 00 00 c0")).values());
    }

    /** Integers of every size are read at every position, compared with a calculation on the text of the bits. */
    @Test
    void readsIntegersOfEverySizeAtEveryPosition() {
        SplittableRandom random = new SplittableRandom(20);
        for (int size = 2; size <= 48; size += size < 32 ? 1 : 8) {
            for (int before = 1; before <= 8; before++) {
                String fields = "uint" + before + " a; int" + size + " b; uint" + size + " c; padding_bits p;";
                byte[] message = new byte[(before + 2 * size + 7) / 8];
                random.nextBytes(message);
                // The byte 1 keeps the zeros at the start. It is cut afterwards.
                String bits = new BigInteger(1, ByteBuffer.allocate(message.length + 1).put((byte) 1).put(message)
                        .array()).toString(2).substring(1);
                BigInteger signed = new BigInteger(bits.substring(before, before + size), 2);
                if (signed.testBit(size - 1)) {
                    signed = signed.subtract(BigInteger.TWO.pow(size));
                }
                String expected = "a=" + new BigInteger(bits.substring(0, before), 2) + ", b=" + signed
                        + ", c=" + new BigInteger(bits.substring(before + size, before + 2 * size), 2);
                assertEquals(expected,
                        Message.show(Message.body("big", fields).decode(ByteBuffer.wrap(message)).values()), fields);
            }
        }
    }

    /**
     * Texts, bytes and skipped bits.
     *
     * @param content content of the structure
     * @param message the bytes
     * @param expected values, then diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            char a; char b; | 41 e9 | `a=65, b=-23 | `
            string a; uint8 b; | 41 42 00 07 | `a='AB', b=7 | `
            string a; uint8 b; | 00 07 | `a='', b=7 | `
            string a; uint8 b; | 41 0d 0a 00 07 | `a='A\r\n', b=7 | `
            string(3) a; uint8 b; | 41 42 43 07 | `a='ABC', b=7 | `
            string(3) a; uint8 b; | 41 00 00 07 | `a='A', b=7 | `
            string(3) a; uint8 b; | 41 00 43 07 | `a='A', b=7 | DISCARDED_BITS a@0`
            string(0) a; uint8 b; | 07 | `a='', b=7 | `
            string_nl a; uint8 b; | 41 0a 07 | `a='A', b=7 | `
            string_nl a; uint8 b; | 41 0d 0a 07 | `a='A', b=7 | `
            string_nl a; uint8 b; | 41 0d 00 07 | `a='A\r', b=7 | `
            string_nl(4) a; uint8 b; | 41 0d 0a 00 07 | `a='A', b=7 | `
            string(4) a; uint8 b; | 41 0d 0a 00 07 | `a='A\r\n', b=7 | `
            raw(2) a; uint8 b; | 00 ff 07 | `a=<00ff>, b=7 | `
            raw(0) a; uint8 b; | 07 | `a=<>, b=7 | `
            subproto(4) a; insproto(1) b; uint8 c; | 01 02 03 04 05 06 | `a=<01020304>, b=<05>, c=6 | `
            uint8 a; spare b; uint8 c; | 01 00 02 | `a=1, c=2 | `
            uint8 a; spare b; uint8 c; | 01 80 02 | `a=1, c=2 | DISCARDED_BITS b@8`
            uint8 a; spare ""; uint8 c; | 01 80 02 | `a=1, c=2 | DISCARDED_BITS@8`
            spare[3] a; uint8 b; | 01 00 02 07 | `b=7 | DISCARDED_BITS a[0]@0, DISCARDED_BITS a[2]@16`
            uint3 a; padding_bits b; uint8 c; | a0 07 | `a=5, c=7 | `
            uint3 a; padding_bits b; uint8 c; | a1 07 | `a=5, c=7 | DISCARDED_BITS b@3`
            uint8 a; padding_bits b; uint8 c; | ff 07 | `a=255, c=7 | `
            uint4 a; spare b; uint4 c; | 50 07 | `a=5, c=7 | `
            bool8 a; bool1 b; bool1 c; padding_bits p; | 02 80 | `a=true, b=true, c=false | UNUSUAL_BOOLEAN a@0`
            bool16 a; | 01 00 | `a=true | UNUSUAL_BOOLEAN a@0`
            """)
    void readsTextsBytesAndSkippedBits(String content, String message, String expected) {
        assertEquals(expected, Message.show(Message.body("big", content).decode(Message.bytes(message))));
    }

    /**
     * The no-statement value gives a key with {@code null}, whatever the byte order.
     *
     * @param type type of the field
     * @param message the bytes
     * @param expected the value
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8{ns=255} | ff | null
            uint8{ns=255} | fe | 254
            int8{ns=-1} | ff | null
            int16{ns=-2} | ff fe | null
            uint16{byte_order=little_endian:ns=0xfeff} | ff fe | null
            uint16{ns=0xfeff} | ff fe | 65534
            float32{ns=0} | 80 00 00 00 | null
            float32{ns=0.1} | 3d cc cc cd | 0.10000000149011612d
            float32{ns=2.5} | 40 20 00 00 | null
            float64{ns=0.1} | 3f b9 99 99 99 99 99 9a | null
            uint8{ns=300} | 2c | 44
            uint8{ns=-1} | ff | 255
            uint8{ns=2.5} | 02 | 2
            uint8{ns=2.0} | 02 | null
            float64{ns=-1.5} | bf f8 00 00 00 00 00 00 | null
            float64{ns=-1.5} | 3f f8 00 00 00 00 00 00 | 1.5d
            """)
    void comparesTheNoStatementValue(String type, String message, String expected) {
        assertEquals("v=" + expected, Message.decode(Message.body("big", type + " v;"), message));
    }

    /** The texts use the charset of the options. Bytes that do not suit it are replaced, with a warning (AMB-05). */
    @Test
    void usesTheCharsetOfTheOptions() {
        WsgdCodec codec = Message.codec("byte_order big_endian; struct Body { string(3) a; string b; }",
                CodecOptions.defaults().withStringCharset(StandardCharsets.UTF_8));
        assertEquals("a='\u20ac', b='\ufffd' | MALFORMED_TEXT b@24",
                Message.show(codec.decode(Message.bytes("e2 82 ac ff 00"))));
    }

    /** The order of the machine is the one of the JDK. */
    @Test
    void usesTheOrderOfTheMachine() {
        String expected = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN ? "v=513" : "v=258";
        assertEquals(expected, Message.decode(Message.codec(
                "byte_order as_host; struct Body { uint16 v; }"), "01 02"));
    }

    /** Without any order, little endian applies (AMB-10). */
    @Test
    void usesLittleEndianByDefault() {
        assertEquals("v=513", Message.decode(Message.codec("struct Body { uint16 v; }"), "01 02"));
    }
}
