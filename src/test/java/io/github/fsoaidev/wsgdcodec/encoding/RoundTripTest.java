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

import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Encodes a decoded map, and gets the same bytes (FR-ENC-020). The property over generated descriptions comes with the
 * total length.
 */
class RoundTripTest {

    /**
     * The message is found again to the byte.
     *
     * @param content content of the message
     * @param message the bytes
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8 a; int8 b; uint16 c; int24 d; uint40 e; int64 f; | 01 fe 0102 fffffe 0102030405 8000000000000000
            float32 a; float64 b; float32 c; | 80000000 3ff8000000000001 7f800000
            float32{ns=1.5} a; float32{ns=1.5} b; | 3fc00000 3fc00001
            float32{q=2} a; float32{q=-0.5} b; float64{q=2} c; | 80000000 80000000 8000000000000000
            float32{q=-1} a; float32{q=-1} b; | 00000000 80000000
            float64{q=3:o=0.1} a; | c0e3640aff850aff
            bool8 a; bool32 b; bool1 c; uint7 d; | 01 00000000 ff
            char a; char b; string c; string(3) d; string_nl e; string_nl(4) f; | 00 41 6162 00 410000 610a 61620a00
            string a; string_nl b; | c3a900 c3a90a
            int16{q=0.1} a; uint16{q=0.1:o=-40} b; uint8{q=3:o=1} c; | 00eb 0190 ff
            uint16{q=0.1:ns=65535} a; uint16{q=0.1:ns=65535} b; | ffff fffe
            Kind a; Kind b; Signed c; | 01 02 ff
            bitfield16 { uint4 low; bool1 flag; Kind kind; } a; | 003a
            byte_order little_endian; bitfield16 { uint4 low; uint12 high; } a; uint16 b; | 3a01 0100
            struct { uint8 x; } p; struct { uint8 x; } p; uint8[2] ""; uint8[2] ""; | 01 02 03 04 05 06
            struct { uint8[2] x; byte_order little_endian; uint16 y; }[2] p; | 01020300 04050600
            """)
    void givesTheSameBytes(String content, String message) {
        WsgdCodec codec = Message.codec("byte_order big_endian; enum8 Kind { one 1 two 2 uno 1 }"
                + " enum8 Signed { minus -1 } enum3 Small { one 1 } struct Body { "
                + content.replace("Kind kind", "Small kind") + " }");
        Map<String, Object> values = codec.decode(Message.bytes(message)).values();
        assertEquals(message.replace(" ", "") + " | ", Message.encode(codec, values));
    }
}
