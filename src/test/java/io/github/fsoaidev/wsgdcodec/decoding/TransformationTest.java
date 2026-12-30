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
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Applies quantums, offsets and ranges, with values worked out by hand (FR-DEC-007, FR-DEC-008, FR-DEC-009,
 * FR-DEC-025, FR-MAP-008).
 */
class TransformationTest {

    /**
     * Each content gives the values and the diagnostics expected.
     *
     * @param content content of the main type
     * @param message the bytes
     * @param expected values, then diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            int8{q=2:o=3} a; | 01 | `a=5 | `
            int8{q=2} a; | ff | `a=-2 | `
            uint8{o=-7} a; | 02 | `a=-5 | `
            int8{q=1.2} a; | 01 | `a=1.2d | `
            uint8{o=1.5} a; | 02 | `a=3.5d | `
            uint8{q=2.0} a; | 02 | `a=4.0d | `
            int8{q=0.5:o=-40} a; | f6 | `a=-45.0d | `
            float32{q=2:o=1} a; | 3f c0 00 00 | `a=4.0d | `
            uint16{q=0.1:ns=65535} a; uint16{q=0.1:ns=65535} b; | ff ff 00 eb | `a=null, b=23.5d | `
            bitfield8 { uint4{q=3:ns=15} a; uint4{o=1:max=4} b; } f; | 3f | `f.a=null, f.b=4 | `
            bitfield8 { uint4{q=3} a; uint4{o=1:max=4} b; } f; | 45 | `f.a=15, f.b=5 | VALUE_OUT_OF_RANGE f.b@0`
            uint8{min=1:max=4}[4] a; | 00 01 04 05 | `a[0]=0, a[1]=1, a[2]=4, a[3]=5 | OUT a[0]@0, OUT a[3]@24`
            uint8{min=2:max=3}{min=6}[3] a; | 03 05 06 | `a[0]=3, a[1]=5, a[2]=6 | OUT a[1]@8`
            uint8{q=2:min=4:max=6}[4] a; | 01 02 03 04 | `a[0]=2, a[1]=4, a[2]=6, a[3]=8 | OUT a[0]@0, OUT a[3]@24`
            uint8{ns=0:min=1} a; | 00 | `a=null | `
            float32{max=1} a; | 7f c0 00 00 | `a=NaNd | `
            float32{max=1} a; | ff 80 00 00 | `a=-Infinityd | `
            int64{max=9007199254740992.0} a; | 00 20 00 00 00 00 00 01 | `a=9007199254740993 | OUT a@0`
            Steps a; Steps{q=3} b; Steps{min=9} c; | 01 02 03 | `a=2, b=6, c=6 | OUT a@0`
            """)
    void transformsThenChecks(String content, String message, String expected) {
        String definitions = "byte_order big_endian; alias Two uint8{q=2}; alias Steps Two{min=4:max=6};";
        assertEquals(expected.replace("OUT ", "VALUE_OUT_OF_RANGE "), Message.show(Message.codec(
                definitions + "struct Body { " + content + " }").decode(Message.bytes(message))));
    }

    /**
     * An alias of an alias gives the same result as the type written in full (FR-DEC-025).
     *
     * @param message the byte
     */
    @ParameterizedTest
    @CsvSource({"00", "01", "04", "ff"})
    void givesTheSameResultThroughAliases(String message) {
        String full = "struct Body { uint8{q=2:ns=255}{min=2:max=6} a; }";
        String named = "alias Two uint8{q=2:ns=255}; alias Steps Two{min=2:max=6}; alias Other Steps;"
                + " struct Body { Other a; }";
        assertEquals(Message.show(Message.codec(full).decode(Message.bytes(message))),
                Message.show(Message.codec(named).decode(Message.bytes(message))));
    }

    /**
     * The diagnostic gives the ranges, never the value (QR-SEC-006).
     *
     * @param ranges the ranges
     * @param text text of the diagnostic
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {min=1:max=4}{min=12} | the value is outside its bounds: min=1, max=4, min=12
            {max=0.5} | the value is outside its bounds: max=0.5
            {max=1}{max=2}{max=3}{max=4}{max=5} | the value is outside its bounds: max=1, max=2, max=3, max=4, max=5
            {max=1}{max=2}{max=3}{max=4}{max=5}{max=6}{max=7} \
            | the value is outside its bounds: max=1, max=2, max=3, max=4, max=5, and 2 more
            """)
    void namesTheRanges(String ranges, String text) {
        assertEquals(text, Message.codec("struct Body { uint8" + ranges + " a; }").decode(Message.bytes("08"))
                .diagnostics().kept().getFirst().text());
    }

    /** An integer never wraps: beyond 64 bits, it is an error (QR-SEC-005). */
    @Test
    void refusesOverflow() {
        for (String specifications : new String[] {"{q=2}", "{o=1}"}) {
            DecodeException error = assertThrows(DecodeException.class, () ->
                    Message.codec("struct Body { int64" + specifications + " a; }")
                            .decode(Message.bytes("ff ff ff ff ff ff ff 7f")));
            assertEquals(ErrorCode.ARITHMETIC_OVERFLOW, error.code());
            assertEquals(Optional.of("a"), error.key());
        }
    }
}
