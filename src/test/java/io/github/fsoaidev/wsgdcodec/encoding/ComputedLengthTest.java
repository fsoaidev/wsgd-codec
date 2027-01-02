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

import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeout;

/**
 * Lengths and sizes that the content of a message gives when it is written (FR-ENC-004, FR-ENC-005, FR-ENC-006,
 * FR-ENC-007, FR-ENC-014, FR-ENC-016, FR-ENC-023, FR-ENC-024, FR-ENC-025, ADR 0018, ADR 0033). Every expected byte is
 * calculated by hand.
 */
class ComputedLengthTest {

    /** Settings and definitions with a header of one byte, which the main type does not hold. */
    private static final String START = "MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Body\n"
            + "MSG_TRAILER_LENGTH %s\nPROTO_TYPE_DEFINITIONS byte_order big_endian; struct Header { uint8 kind; }\n"
            + " enum8 E { one 1 three 3 } struct P { uint8 x; } struct Pad { spare s; }"
            + " switch Sw { case 1 : uint8 y; default : } struct Deep { Deep d; }\n"
            + " struct Body { %s }";

    /**
     * Encodes a map, and shows what happens.
     *
     * @param codec the codec
     * @param values the map
     * @return the bytes with the diagnostics, or the code of the failure with its key
     */
    private static String result(WsgdCodec codec, String values) {
        try {
            return Message.encode(codec, values).replaceAll(" \\| $", "");
        } catch (EncodeException e) {
            return e.code() + " " + e.key().orElse("-");
        }
    }

    /**
     * Encodes a content, and checks that a reader finds the same values.
     *
     * @param trailer size of the trailer in bytes
     * @param content content of the main type
     * @param values the map
     * @param expected the bytes with the diagnostics, or the failure
     */
    private static void check(String trailer, String content, String values, String expected) {
        WsgdCodec codec = Message.load(START.formatted(trailer, content), CodecOptions.defaults());
        String found = result(codec, values == null ? "" : values);
        assertEquals(expected.replace(" @", " | "), found);
        if (found.matches("[0-9a-f]*( \\|.*)?")) {
            String bytes = found.replaceAll(" .*", "");
            // The message written gives itself back, without any remark on the lengths.
            assertEquals(bytes, Message.encode(codec, codec.decode(Message.bytes(bytes)).values())
                    .replaceAll(" \\|.*", ""));
        }
    }

    /**
     * One value is possible: it is written, and replaces another one. A huge index fails before anything is written
     * (QR-SEC-003, TH-17).
     *
     * @param content content of the main type
     * @param values the map
     * @param expected the bytes with the diagnostics, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 n; uint8[n] a; | a[0]=10, a[1]=11 | 020a0b
            uint8 n; uint8[n] a; | a[0]=10, a[2]=12 | 030a000c
            uint8 n; uint8[n] a; | n=5, a[0]=10 | 010a @LENGTH_REPLACED n@0
            uint8 n; uint8[n] a; | n=300, a[0]=10 | 010a @LENGTH_REPLACED n@0
            uint8 n; uint8[n] a; | | 00
            uint8{max=3} n; uint8[n] a; | n=9, a[0]=1 | 0101 @LENGTH_REPLACED n@0
            uint8 n; uint8[n] a; | n=5 | 00 @LENGTH_REPLACED n@0
            uint8 n; uint8[n] a; | a[2000000000]=1 | LIMIT_EXCEEDED a[2000000000]
            uint8 n; uint8[n] a; uint8[n] b; | a[0]=1, a[1]=2, b[0]=3 | LENGTH_INCONSISTENT n
            uint8 n; set n = n - 2; uint8[n] a; | a[0]=1 | 0301
            uint8 n; var uint8 c = n - 2; uint8[c] a; | a[0]=1 | 0301
            uint8 n; uint8[n / 2] a; | a[0]=10 | LENGTH_REQUIRED n
            uint8 n; uint8[n / 2] a; | n=3, a[0]=10 | 030a
            uint8 n; uint8[n / 2] a; | n=9, a[0]=10 | LENGTH_INCONSISTENT n
            uint8{ns=9} n; uint8[n > 7 ? 2 : 2] a; | n=null, a[0]=1, a[1]=2 | 090102
            uint8 n; uint8[n > 7 ? 2 : 2] a; | n=null, a[0]=1, a[1]=2 | LENGTH_REQUIRED n
            uint8 n; uint8[n] a; if (n > 1) { uint8 b; } | a[0]=1, a[1]=2, b=3 | 02010203
            uint8 n; uint8[n] a; if (n > 1) { uint8 b; } | n=5, a[0]=1 | 0101 @LENGTH_REPLACED n@0
            uint8 n; uint8[9 - n] a; | a[0]=1 | 0801
            uint8 n; uint8[5 + -n] a; | a[0]=1 | 0401
            uint8 n; uint8[n * 2] a; | a[1]=1 | 010001
            uint8 n; uint8[n * 2] a; | a[0]=1 | LENGTH_INCONSISTENT n
            uint8 n; uint8[n << 1] a; | a[1]=1 | 010001
            uint8 n; uint8[n >> 1] a; | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[n >> 1] a; | n=3, a[0]=1 | 0301
            uint8 n; uint8[n ^ 3] a; | a[0]=1 | 0201
            uint8 n; uint8[n & 15] a; | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[n & 15] a; | n=17, a[0]=1 | 1101
            uint8 n; uint8[n % 4] a; | n=6, a[0]=1 | LENGTH_INCONSISTENT n
            uint8 n; uint8[n / 1] a; | a[0]=1 | 0101
            uint8 n; uint8[n + n] a; | a[1]=1 | 010001
            uint8 n; uint8[n - n + 1] a; | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[(n - 2) * 4] a; | a[3]=1 | 0300000001
            uint8 n; uint8[n > 2 ? n : 0] a; | a[2]=1 | 03000001
            uint8 n; uint8[n > 2 ? n : 0] a; | a[1]=1 | LENGTH_INCONSISTENT n
            uint8 n; uint8[2 ** n] a; | a[1]=1 | LENGTH_REQUIRED n
            uint8 n; var uint8 h = n * 0.5; uint8[h] a; | a[0]=1 | 0201
            uint8 n; uint8[n * 0.5] a; | a[0]=1 | LENGTH_INCONSISTENT n
            uint4{max=7} n; uint4 z; uint8[n & 7] a; | a[0]=1 | 1001
            uint4 n; uint4 z; uint8[n & 7] a; | a[0]=1 | LENGTH_REQUIRED n
            uint4 n; uint4 z; uint8[n & 7] a; | n=9, a[0]=1 | 9001
            uint8{q=2} n; uint8[n] a; | a[1]=1 | 010001
            uint8{q=2} n; uint8[n] a; | a[0]=1 | LENGTH_INCONSISTENT n
            uint8{q=0.5} n; uint8[n] a; | a[0]=1 | LENGTH_INCONSISTENT n
            uint8{ns=4:q=2} n; uint8[n] a; | a[3]=1 | 0200000001
            uint8{ns=4:q=2} n; uint8[n] a; | n=null, a[3]=1 | 0400000001
            uint8{max=1} n; uint8[n] a; | a[1]=1 | LENGTH_INCONSISTENT n
            E n; uint8[n] a; | a[2]=1 | 03000001
            E n; uint8[n] a; | a[1]=1 | 020001 @UNKNOWN_ENUM_VALUE n@0
            bitfield8 { uint3 n; uint5 z; } b; uint8[b.n] a; | b.z=1, a[1]=1 | 0a0001
            uint8 r; uint8 c; uint8[r][c] a; | a[1][0]=5, a[0][2]=6 | 0203000500000600
            uint8 r; uint8 c; uint8[r][c] a; | r=2, c=0 | 0200
            uint8 r; uint8 c; uint8[r][c] a; | r=2 | 0200
            uint8 r; uint8 c; uint8[r * c] a; | r=2, a[3]=1 | 020200000001
            uint8 r; uint8 c; uint8[r * c] a; | a[3]=1 | LENGTH_REQUIRED r
            uint8 r; uint8 c; uint8[r * c] a; | r=2, c=3, a[3]=1 | LENGTH_INCONSISTENT r
            uint8 r; uint8 c; uint8[r] a; uint8[r * c] b; | c=9, a[1]=1, b[3]=2 \
            | 0202000100000002 @LENGTH_REPLACED c@8
            uint8 r; uint8 c; uint8[r * c] b; uint8[r] a; | a[1]=1, b[3]=2 | 0202000000020001
            uint8 r; uint8 c; uint8[r * c] b; if (c > 1) { uint8 d; } | r=2, b[3]=2, d=7 | 02020000000207
            uint8 n; uint8[n] a; set n = n + 1; uint8[n] b; | a[0]=1, b[1]=2 | 01010002
            uint8 n; uint8[n - 1] a; uint8 z; | n=0, z=5 | 0005 @INVALID_SIZE a@8
            uint8 n; uint8[n - 1] a; uint8 z; | z=5 | 0105
            uint8 n; uint8[n - 1] a; uint8 z; | n=0, a[0]=7, z=5 | 020705 @LENGTH_REPLACED n@0
            uint8 n; P[n] p; | p[1].x=4 | 020004
            uint8 n; Pad[n] p; uint8 z; | z=1 | LENGTH_REQUIRED n
            uint8 n; Pad[n] p; uint8 z; | n=2, z=1 | 02000001
            uint8 n; P[n] ""; uint8 m; P[m] ""; | n=1, [0].x=1, m=2, [0].x#2=5, [1].x=6 | 0101020506
            uint8 n; P[n] ""; uint8 m; P[m] ""; | [0].x=1, [0].x#2=5 | LENGTH_REQUIRED n
            uint8 n; var uint8 c = 10 / n; uint8[n] a; | a[1]=1 | 020001
            uint8 n; var uint8 c = 10 / n; uint8[n] a; | n=1 | EVALUATION_FAILED -
            uint8 n; uint8[n / 2] a; uint8[n] b; | a[0]=1, b[2]=1 | 0301000001
            uint8 z; uint8 n; uint8[n > 200 ? 1 / z : n] a; | z=0, a[0]=1 | 000101
            uint8 n; uint8[n / 60 / 2] a; | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[9 - 2 - n] a; | a[0]=1 | 0601
            uint8 n; var uint8 c = (n + n) * 0.4; uint8[c] a; | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[n + n - 9223372036854775807 - 9223372036854775807] a; | a[0]=1 | LENGTH_REQUIRED n
            string t; uint8 n; uint8[n + t] a; | t='x', a[0]=1 | LENGTH_INCONSISTENT n
            string t; uint8 n; uint8[t - n] a; | t='x', a[0]=1 | LENGTH_INCONSISTENT n
            uint8 z; uint8 n; var uint8 c = n * z + 0.5; uint8[c] a; | z=0, a[0]=1 | LENGTH_REQUIRED n
            uint8 n; var uint8 c = n % 3 + 0.5; uint8[c] a; | a[0]=1 | LENGTH_REQUIRED n
            int8 z; uint8 n; uint8[n << z] a; | z=-1, a[0]=1 | LENGTH_INCONSISTENT n
            int8 z; uint8 n; uint8[n >> z] a; | z=-1, a[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[n / -200 + 1] a; | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; var uint8 c = -(n * 0.5) + 1.5; uint8[c] a; | a[0]=1 | 0101
            uint8 k; uint8 n; Sw(k)[n] p; | k=1, p[1].y=4 | 01020004
            uint8 k; uint8 n; Sw(k)[n] p; | k=1, n=3, p[1].y=4 | 0103000400
            uint8 n; Deep[n] p; | n=0 | 00
            uint8 n; struct { uint8[0] y; }[n] p; | n=2 | 02
            uint8 n; struct { uint8[2] y; }[n] p; | p[1].y[0]=3 | 0200000300
            uint8 n; struct { string(n) t; }[n] p; | p[0].t='A' | 0141
            uint8 n; var int8 v = -1; uint8[n][v] a; uint8 z; | n=2, z=5 | 0205 @INVALID_SIZE a@8
            uint8 n; string(n) x; loop_size_bytes 1 { uint8 x; } | n=1, x='A', x[0]=3 | 014103
            uint8 n; string(n) x; loop_size_bytes 1 { uint8 x; } | x='A', x[0]=3 | LENGTH_REQUIRED n
            uint8[2] r; uint8 n; uint8[n > 0 ? n : r[r[5]]] a; | a[0]=1 | 00000101
            uint8 n; uint8[n > 0 ? n : this] a; | a[0]=1 | 0101
            uint8 i; uint8[2] r; uint8[r[i]] a; | a[0]=1 | LENGTH_REQUIRED i
            uint8 i; uint8[2] r; uint8[r[i]] a; | i=1, a[0]=1 | 01000101
            uint32 s; uint32 i; while (i < 70) { uint8 n; set s = s + n; set i = i + 1; } uint8[s] a; \
            | n[0]=1, a[0]=7 | LENGTH_REQUIRED s
            uint8 n; uint8[n / 2] a; uint8[n / 3] b; | a[0]=1, b[0]=2 | 030102
            uint8 n; uint8[n / 2] a; uint8[n / 3] b; | n=9, a[0]=1, b[0]=2 | 030102 @LENGTH_REPLACED n@0
            uint8 n; uint8[n / 2] a; uint8[n / 4] b; | a[0]=1, b[0]=2 | LENGTH_INCONSISTENT n
            uint8 n; uint8[n / 200] a; | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[n / 200] a; | n=200, a[0]=1 | c801
            uint8 n; uint8[(0 - n) / 2 + 2] a; | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[(0 - n) / 2 + 2] a; | n=3, a[0]=1 | 0301
            uint8 n; uint8[n / 0] a; | n=3, a[0]=1 | LENGTH_INCONSISTENT n
            uint8 n; uint8[+n] a; | a[0]=1 | 0101
            uint8 n; uint8[!n] a; | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[!n] a; | n=0, a[0]=1 | 0001
            uint8 n; var uint8 c = -(n * -0.5) + 1; uint8[c] a; | a[1]=1 | 020001
            uint8 n; var uint8 c = (n + 0.5) * 2; uint8[c] a; | a[2]=1 | 01000001
            uint8 n; var uint8 c = (n - 0.5) * 2; uint8[c] a; | a[0]=1 | 0101
            uint8 n; var uint8 c = n / 0.5; uint8[c] a; | a[1]=1 | 010001
            uint8 n; var uint8 c = n * 0.0; uint8[c] a; | a[1]=1 | LENGTH_INCONSISTENT n
            uint8 n; var uint8 c = (n ^ 0) + 0.0; uint8[c] a; | a[0]=1 | 0101
            uint8 n; var uint8{q=2} c = n; uint8[c] a; | a[1]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[n * 0] a; | a[0]=1 | LENGTH_INCONSISTENT n
            uint8 n; uint8[n * 0 + 1] a; | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[n << 64] a; | a[0]=1 | LENGTH_INCONSISTENT n
            uint8 n; uint8[n >> 7] a; | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[2 << n] a; | n=1, a[3]=1 | 0100000001
            uint8 n; uint8[n << 1 << 0] a; | n=1, a[1]=1 | 010001
            uint8 n; uint8[2 << n << 0] a; | a[3]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[1 - (n == 3)] a; | n=4, a[0]=1 | 0401
            uint8 n; uint8[1 - (n == 3)] a; | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[n * n] a; | n=2, a[3]=1 | 0200000001
            uint8 n; uint8[n + n * 1] a; | a[1]=1 | LENGTH_REQUIRED n
            uint8 n; uint8[9223372036854775807 - n + n] a; | a[1]=1 | LENGTH_INCONSISTENT n
            uint8 n; uint8[n + 9223372036854775807] a; | a[1]=1 | LENGTH_INCONSISTENT n
            uint8 n; uint8[10 / n] a; | n=2, a[4]=1 | 020000000001
            uint8 n; uint8 m; uint8[1 / m + n] a; | m=0, a[0]=1 | LENGTH_INCONSISTENT n
            uint8{ns=4} n; uint8[n / 4] a; | a[0]=1 | LENGTH_REQUIRED n
            uint4{ns=4:min=5:max=5} n; uint4 z; uint8[n / 4] a; | a[0]=1 | 5001
            uint4{ns=4:min=5:max=5} n; uint4 z; uint8[n / 4] a; | n=null, a[0]=1 | 4001
            bool8 n; uint8[n] a; | a[0]=1 | 0101
            bool8 n; uint8[n * 0.5 > 9 ? 1 : n] a; | a[0]=1 | LENGTH_REQUIRED n
            float32 n; var uint8 c = n * 2; uint8[c] a; | a[0]=1 | 3f00000001
            bitfield8 { uint4 r; uint4 c; } b; uint8[b.r * b.c] a; | a[3]=1 | LENGTH_REQUIRED b.r
            uint8 r; uint8[2][r] a; | | 00
            uint8 r; uint8[r][*] a; | a[1][0]=1 | 020001
            uint8 r; uint8[r][*] a; | r=2 | 02
            uint8 r; uint8[r][+] a; | a[1][0]=1 | 020001
            uint8 r; uint8[r][+] a; | r=0 | LENGTH_INCONSISTENT a
            uint8 r; uint8[r][+] a; | r=2 | EMPTY_ARRAY a
            uint8{max=3} r; uint8[r][+] a; | r=4 | VALUE_OUT_OF_RANGE r
            uint8 r; uint8[r][+] a; | r=400 | VALUE_DOES_NOT_FIT r
            uint8{max=3} r; string(r)[+] a; | r=4 | VALUE_OUT_OF_RANGE r
            uint8{max=3} r; string(r)[+] a; | r=2 | EMPTY_ARRAY a
            uint8 r; uint8[r][+] a; | | EMPTY_ARRAY a
            uint8 r; uint8[0][+] a; | r=2 | LENGTH_INCONSISTENT a
            uint8 z; uint8 r; struct { if (z) { uint8 y; } }[r][+] a; | r=0 | LENGTH_INCONSISTENT a
            uint8 m; uint8 n; string(n)[m] t; | m=0, n=7 | 0007
            uint8 m; uint8 n; string(n)[m] t; | t[1]='AB' | 020200004142
            uint8 z; uint8 n; struct { if (z == 1) { uint8 y; } }[n] p; | z=1, n=3, p[1].y=4 | 0103000400
            uint8 z; uint8 n; struct { if (z == 1) { uint8 y; } }[n] p; | z=1, p[1].y=4 | 01020004
            uint8 z; uint8 n; struct { if (z == 1) { uint8 y; } }[n] p; | n=3 | 0003
            uint8 z; uint8 n; struct { if (z == 1) { uint8 y; } }[n] p; | z=0 | LENGTH_REQUIRED n
            uint8 k; uint8 n; if (k) { uint8[n] a; } | n=300 | VALUE_DOES_NOT_FIT n
            uint8 k; uint8 n; if (k) { uint8[n] a; } | n=3 | 0003
            uint8 n; uint8[n] a; | a[0]=1, a[99999999999999999999]=1 | LIMIT_EXCEEDED a[99999999999999999999]
            uint8 n; uint8[n] a; | a[0]=1, a[]=2, a[x]=3, a[01]=4, a[0=5, a[/]=6 | 0101 \
            @UNUSED_KEY a[]@-, UNUSED_KEY a[x]@-, UNUSED_KEY a[01]@-, UNUSED_KEY a[0@-, UNUSED_KEY a[/]@-
            uint8 k; uint8 n; if (k == 1) { uint8[n] a; } | k=1, a[0]=9 | 010109
            uint8 k; var uint8 n = k + 1; if (n > 1) { uint8 b; } | k=1, b=3 | 0103
            uint8 n; if (n > 0) { uint8[n] a; } | a[0]=1 | LENGTH_REQUIRED n
            uint8 n; if (n > 0) { uint8[n] a; } | n=1, a[0]=1 | 0101
            uint8 n; if (n > 0) { uint8[n] a; } | n=2, a[0]=1 | BRANCH_CHANGED_BY_LENGTH n
            """)
    void findsTheLengthOfAnArray(String content, String values, String expected) {
        check("0", content, values, expected);
    }

    /**
     * A text can be padded, raw data cannot.
     *
     * @param content content of the main type
     * @param values the map
     * @param expected the bytes with the diagnostics, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 n; string(n) t; | t="AB" | 024142
            uint8 n; string(n) t; | n=4, t="AB" | 0441420000
            uint8 n; string(n) t; | n=1, t="AB" | 024142 @LENGTH_REPLACED n@0
            uint8 n; string(n) t; | | 00
            uint8 n; string(n){ns="AB"} t; | t=null | 024142
            uint8 n; string_nl(n) t; | n=3, t="AB" | 0341420a
            uint8 n; string(n * 2) t; | t="A" | LENGTH_INCONSISTENT n
            uint8 n; string(n * 2) t; | n=1, t="A" | 014100
            uint8 n; string(n) t; uint8[n] a; | t="AB", a[3]=1 | LENGTH_INCONSISTENT n
            uint8 n; string(n) t; uint8[n] a; | n=4, t="AB", a[3]=1 | 044142000000000001
            uint8 n; uint8[n] a; string(n) t; | t="AB", a[3]=1 | 040000000141420000
            uint8 n; raw(n) t; | t=<4142> | 024142
            uint8 n; raw(n) t; | n=3, t=<4142> | 024142 @LENGTH_REPLACED n@0
            uint8 n; raw(n) t; | n=3 | 00 @LENGTH_REPLACED n@0
            uint8 n; raw(n)[2] t; | t[0]=<4142>, t[1]=<43> | VALUE_DOES_NOT_FIT t[1]
            uint8 n; string(n - 1) t; uint8 z; | n=0, z=5 | 0005 @INVALID_SIZE t@8
            uint8 n; string(n - 1) t; uint8 z; | z=5 | 0105
            uint8 n; string(n)[2] t; | t[0]="A", t[1]="BCD" | 03410000424344
            """)
    void findsTheSizeOfAText(String content, String values, String expected) {
        check("0", content, values == null ? null : values.replace("\"", "'"), expected);
    }

    /**
     * The iterations of the map decide of the size of a loop.
     *
     * @param content content of the main type
     * @param values the map
     * @param expected the bytes with the diagnostics, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 n; loop_size_bytes (n) { uint8 x; } | x[0]=1, x[1]=2 | 020102
            uint8 n; loop_size_bytes (n) { uint8 x; } | n=1, x[0]=1, x[1]=2 | 020102 @LENGTH_REPLACED n@0
            uint8 n; loop_size_bytes (n) { uint8 x; } | n=3, x[0]=1, x[1]=2 | 020102 @LENGTH_REPLACED n@0
            uint8 n; loop_size_bytes (n) { uint8 x; } | | 00
            uint8 n; loop_size_bits (n * 8) { uint8 x; } | x[0]=1, x[1]=2 | 020102
            uint8 n; loop_size_bits (n) { uint4 x; } | x[2]=1 | 0c0010
            uint8 n; loop_size_bytes (n) { uint4 x; } | x[2]=1 | LENGTH_INCONSISTENT -
            uint8 n; loop_size_bytes (n - 1) { uint8 x; } uint8 z; | n=0, z=5 | 0005 @LOOP_SIZE_EXCEEDED@8
            uint8 n; loop_size_bytes (n - 1) { uint8 x; } uint8 z; | z=5 | 0105
            uint8 n; loop_size_bytes n { uint8 k; if (k == 0) { break; } } uint8 z; | k[0]=1, k[1]=0, z=5 | 02010005
            uint8 n; loop_size_bytes n { uint8 k; if (k == 0) { break; } } uint8 z; \
            | n=9, k[0]=1, z=5 | 010105 @LENGTH_REPLACED n@0
            uint8 n; loop_size_bytes n { uint8 k; if (k == 0) { break; } } uint8 z; \
            | n=9, k[0]=1, k[1]=0, z=5 | 09010005
            uint8 n; loop_size_bytes n { uint8 k; if (k == 0) { break; } } uint8 z; \
            | n=1, k[0]=1, k[1]=0, z=5 | 02010005 @LENGTH_REPLACED n@0
            uint8 n; loop_size_bytes n { uint16 k; break; } | n=1, k[0]=1 | 010001
            uint8 n; loop_size_bytes n { uint8 m; loop_size_bytes m { uint8 x; } } \
            | x[0][1]=1, m[1]=0, x[2][0]=2 | 06020001000102
            uint8 n; loop_size_bytes n { uint8 k; switch (k) { case 1 : uint8 y; default : } \
            switch_expr { case (k == 2) : uint8 w; default : } } | k[2]=1, y[2]=7 | 0400000107
            uint8 n; loop_size_bytes n { uint8 k; if (k == 2) { uint8 w; } else { uint8 v; } } | k[0]=2, w[0]=5 | 020205
            uint8 n; loop_size_bytes n { if (1) { uint8 y; } } | y[0]=1 | LENGTH_REQUIRED n
            uint8 n; loop_size_bytes n { if (1) { uint8 y; } } | n=1, y[0]=1 | 0101
            uint8 n; loop_size_bytes n { if (1) { uint16 y; } } | n=1, y[0]=1 | LENGTH_INCONSISTENT -
            uint8 n; loop_size_bytes n { uint8 a; uint8[0] b; P p; } | p[1].x=3 | 0400000003
            uint8 n; loop_size_bytes n { spare s; } | | LENGTH_REQUIRED n
            uint8 n; loop_size_bytes n { spare s; } | n=2 | 020000
            uint8 n; loop_size_bytes n { uint8 x; } uint8 m; loop_size_bytes m { uint8 x; } \
            | n=0, m=1, x[0]=7 | 000107
            uint8 n; loop_size_bytes n { uint8 x; } uint8 m; loop_size_bytes m { uint8 x; } | x[0]=7 | LENGTH_REQUIRED n
            """)
    void findsTheSizeOfALoop(String content, String values, String expected) {
        check("0", content, values, expected);
    }

    /**
     * A reader must stop an open content where it was written.
     *
     * @param trailer size of the trailer
     * @param content content of the main type
     * @param values the map
     * @param expected the bytes with the diagnostics, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            0 | uint8[*] a; uint8 b; | a[0]=1, b=2 | LENGTH_INCONSISTENT a
            1 | uint8[*] a; uint8 b; | a[0]=1, b=2 | 0102
            0 | uint8[+] a; | | EMPTY_ARRAY a
            0 | uint8[+] ""; uint8[*] ""; | [0]=7 | UNSUPPORTED_CONSTRUCT -
            0 | uint8 z; uint8[*] ""; uint8[*] ""; | z=7 | 07
            1 | uint8 z; loop_size_bytes 1 { uint8 x; } uint8[*] x; uint8 y; | x[0]=7 | UNSUPPORTED_CONSTRUCT x
            0 | uint8[+] a; | a[0]=7 | 07
            1 | uint8 r; uint8[r][+] a; uint8 b; | r=0, b=7 | 0007
            0 | uint8 b; spare[+] a; | b=7 | 0700
            0 | uint8 b; spare[*] a; | b=7 | 07
            0 | uint8 b; uint8 r; spare[r][+] a; | b=7, r=2 | 07020000
            1 | uint8 r; uint8[0][+] a; uint8 b; | r=5, b=7 | 0507
            1 | uint8 z; uint8 r; struct { if (z) { uint8 y; } }[r][+] a; uint8 b; | r=0, b=7 | 000007
            2 | uint8[+] a; uint8 b; | a[0]=7, b=8 | 0708
            2 | uint8[+] a; uint8 b; | a[1]=7, b=8 | LENGTH_INCONSISTENT a
            0 | uint8[*] a; uint8[*] b; | b[0]=1 | LENGTH_INCONSISTENT a
            0 | uint4[*] a; | a[3]=3 | 0003
            0 | uint4[*] a; | a[2]=3 | LENGTH_INCONSISTENT a
            0 | raw(*) a; uint8 b; | a=<01>, b=2 | LENGTH_INCONSISTENT a
            1 | raw(*) a; uint8 b; | a=<01>, b=2 | 0102
            3 | raw(*) a; uint8 b; | b=2 | 02
            0 | raw(*)[2] a; | a[0]=<0102> | 0102
            1 | uint8 n; uint8[n] a; uint8[*] b; uint8 c; | a[0]=1, b[1]=2, c=3 | 0101000203
            0 | uint8 k; raw(0)[+] a; | k=1, a[0]=<> | LENGTH_INCONSISTENT a
            0 | uint8 k; raw(0)[*] a; | k=1, a[1]=<> | LENGTH_INCONSISTENT a
            0 | uint8 k; raw(0)[*] a; | k=1 | 01
            0 | uint8 n; raw(n)[*] a; | | 00
            0 | uint8 n; raw(n)[*] a; | a[0]=<07>, a[1]=<08> | 010708
            0 | uint8 n; raw(n)[*] a; | n=0, a[0]=<> | LENGTH_INCONSISTENT a
            1 | uint8 n; raw(n)[+] a; uint8 b; | a[0]=<>, b=5 | 0005
            1 | uint8 n; raw(n)[+] a; uint8 b; | a[0]=<>, a[1]=<>, b=5 | LENGTH_INCONSISTENT a
            0 | uint8 x; struct { if (x) { uint8 y; } set x = 1; }[*] a; | x=0, a[1].y=7 | LENGTH_INCONSISTENT a
            0 | uint8 x; struct { if (x) { uint8 y; } set x = 1; }[*] a; | x=1, a[1].y=7 | 010007
            """)
    void checksTheOpenContents(String trailer, String content, String values, String expected) {
        check(trailer, content, values, expected);
    }

    /**
     * A field that could give a size, but that no content measures here, gets the value of the map or its default. What
     * a reader calculates from it must have a result too (FR-ENC-014).
     *
     * @param content content of the main type
     * @param values the map, which does not give the field most of the time
     * @param expected the bytes, or the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8{ns=200} n; var uint8 w = n * 2; uint8 z; if (z) { uint8[n] a; } | | EVALUATION_FAILED -
            uint8{ns=200} n; var uint8 w = n * 2; uint8 z; if (z) { uint8[n] a; } | n=null | EVALUATION_FAILED -
            uint8{ns=200} n; var uint8 w = n * 2; uint8 z; if (z) { uint8[n] a; } | n=4 | 0400
            uint8{ns=200} n; var uint8 w = n * 2; uint8 z; if (z) { uint8[n] a; } | z=1, a[0]=7 | 010107
            uint8 n; var uint8 w = 1 / n; uint8 z; if (z) { uint8[n] a; } | | EVALUATION_FAILED -
            uint8 n; uint8 x; set x = 1 / n; uint8 z; if (z) { uint8[n] a; } | | EVALUATION_FAILED -
            uint8 n; var uint8 v = n + 255; var uint8 w = v + 1; uint8 z; if (z) { uint8[n] a; } | | EVALUATION_FAILED -
            uint8 n; var uint8 v = n + 1; var uint8 w = v; uint8 z; if (z) { uint8[n] a; } | | 0000
            """)
    void calculatesFromTheDefaults(String content, String values, String expected) {
        check("0", content, values, expected);
    }

    /**
     * Comparing the names stays in proportion to the description, even if types without a name hold each other many
     * times (QR-SEC-002, TH-01). The keys then tell nothing: the map must give the sizes.
     */
    @Test
    void comparesTheNamesOfNestedTypes() {
        StringBuilder text = new StringBuilder("struct T0 { uint8 x; } ");
        for (int level = 1; level <= 15; level++) {
            text.append("struct T").append(level).append(" { uint8 z; if (z) { ")
                    .append(("T" + (level - 1) + " \"\"; ").repeat(20)).append("} } ");
        }
        WsgdCodec codec = assertTimeout(Duration.ofSeconds(20), () -> Message.codec(
                text + "struct Body { uint8 n; uint8[n] a; T15 \"\"; }"));
        assertEquals("LENGTH_REQUIRED n", result(codec, "a[0]=1"));
        assertEquals("010100", result(codec, "n=1, a[0]=1"));
    }

    /** The time to load stays in proportion to the description, with many names before many branches (TH-01). */
    @Test
    void readsManyNamesAndManyBranches() {
        StringBuilder text = new StringBuilder("struct Body { uint8 n; ");
        for (int rank = 0; rank < 20_000; rank++) {
            text.append("var uint8 v").append(rank).append(" = 0; ");
        }
        text.append("if (n) { uint8 b; } ".repeat(20_000)).append("uint8[n] a; }");
        WsgdCodec codec = assertTimeout(Duration.ofSeconds(20), () -> Message.codec(text.toString()));
        assertEquals("00", result(codec, "n=0"));
    }

    /** Types that hold each other in a long chain are searched without any recursion (TH-01). */
    @Test
    void followsALongChainOfTypes() {
        StringBuilder text = new StringBuilder("struct T0 { uint8 x; } ");
        for (int level = 1; level <= 5_000; level++) {
            text.append("struct T").append(level).append(" { T").append(level - 1).append(" t; } ");
        }
        WsgdCodec codec = Message.codec(text + "struct Body { uint8 n; T3[n] a; T5000[0] b; }");
        assertEquals("020005", result(codec, "a[1].t.t.t.x=5"));
    }
}
