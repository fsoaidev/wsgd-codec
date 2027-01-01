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
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.DecodeException;
import io.github.fsoaidev.wsgdcodec.api.DescriptionException;
import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.WsgdException;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Variables, conditions and switches inside a content, in both directions (FR-DEC-013, FR-DEC-015, FR-DEC-026,
 * FR-DEC-027, FR-ENC-013, FR-ENC-014, FR-MAP-005, FR-MAP-007, AMB-12, AMB-15, AMB-16, AMB-41, AMB-47 to AMB-52,
 * ADR 0030).
 */
class ConditionTest {

    /** Definitions that the contents can use. */
    private static final String TYPES = """
            byte_order big_endian;
            enum8 Kind { none 0 rain 2 snow 3 }
            struct Point { uint8 x; uint8 y; }
            struct Pair { uint8 n; if (n > 1) { uint8 more; } }
            switch By_kind { case Kind::rain : uint8 depth; case 3 : Point where; default : uint16 other; }
            switch By_word { case "ab" : uint8 yes; case "" : uint8 empty; }
            switch_expr By_rule { case (n < 10) : uint8 low; case (n < 20) : uint16 middle; }
            alias Turned By_kind(3){byte_order=little_endian};
            """;

    /**
     * Each content takes the right branch when decoding, and gives the same bytes back.
     *
     * @param content content of the main type
     * @param message its bytes
     * @param expected its values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 n; if (n == 1) { uint8 a; } else { uint16 b; } | 01 02 | n=1, a=2
            uint8 n; if (n == 1) { uint8 a; } else { uint16 b; } | 02 01 00 | n=2, b=256
            uint8 n; if (n == 1) { uint8 a; } uint8 z; | 01 05 06 | n=1, a=5, z=6
            uint8 n; if (n == 1) { uint8 a; } uint8 z; | 02 06 | n=2, z=6
            uint8 n; if (n < 1) { uint8 a; } else if (n < 3) { uint8 b; } else { uint8 c; } | 00 07 | n=0, a=7
            uint8 n; if (n < 1) { uint8 a; } else if (n < 3) { uint8 b; } else { uint8 c; } | 02 07 | n=2, b=7
            uint8 n; if (n < 1) { uint8 a; } else if (n < 3) { uint8 b; } else { uint8 c; } | 03 07 | n=3, c=7
            uint8 n; if (n) { if (n == 2) { uint8 a; } else { uint8 b; } } | 02 09 | n=2, a=9
            uint8 n; if (n) { if (n == 2) { uint8 a; } else { uint8 b; } } | 00 | n=0
            uint8 n; if (n) { uint8 m; } else { uint16 m; } | 00 01 02 | n=0, m=258
            uint8 n; if (n) { uint8 m; } uint8 m; | 01 02 03 | n=1, m=2, m#2=3
            Kind k; if (k == Kind::rain) { uint8 depth; } | 02 07 | k='rain', depth=7
            bool8 b; if (b) { uint8 x; } | 01 05 | b=true, x=5
            string s; if (s == "ab") { uint8 x; } | 61 62 00 05 | s='ab', x=5
            string(3) s; if (s == "ab") { uint8 x; } | 61 62 00 05 | s='ab', x=5
            char c; if (c == 0x61) { uint8 x; } | 61 05 | c=97, x=5
            float32 f; if (f > 1) { uint8 x; } | 3f c0 00 00 05 | f=1.5d, x=5
            int8{q=0.5} t; if (t < -1) { uint8 x; } | fd 05 | t=-1.5d, x=5
            uint8{ns=255} n; if (n == 255) { uint8 x; } | ff 05 | n=null, x=5
            uint8{ns=255:q=2} n; if (n == 255) { uint8 x; } | ff 05 | n=null, x=5
            bitfield8 { uint4 lo; uint4 hi; } b; if (hi > lo) { uint8 x; } | 21 05 | b.lo=1, b.hi=2, x=5
            bitfield8 { uint4 ""; } b; if (b == 1) { uint8 x; } | 01 05 | b=1, x=5
            Point p; if (p.y == 2) { uint8 z; } | 01 02 03 | p.x=1, p.y=2, z=3
            Point p; Point q; if (y == 4) { uint8 z; } | 01 02 03 04 05 | p.x=1, p.y=2, q.x=3, q.y=4, z=5
            Point p; Point q; if (p.y == 2) { uint8 z; } | 01 02 03 04 05 | p.x=1, p.y=2, q.x=3, q.y=4, z=5
            struct { Pair p; } a; Pair p; if (a.p.n == 1) { uint8 z; } | 01 00 05 | a.p.n=1, p.n=0, z=5
            uint8[3] v; if (v[1] == 5) { uint8 z; } | 04 05 06 07 | v[0]=4, v[1]=5, v[2]=6, z=7
            uint8[2] v; uint8 i; if (v[i] == 5) { uint8 z; } | 04 05 01 07 | v[0]=4, v[1]=5, i=1, z=7
            Point[2] p; if (p[1].x == 3) { uint8 z; } | 01 02 03 04 05 | p[0].x=1, p[0].y=2, p[1].x=3, p[1].y=4, z=5
            uint8 a; uint8 a; if (a == 2) { uint8 z; } | 01 02 03 | a=1, a#2=2, z=3
            Pair[2] p; | 01 02 09 | p[0].n=1, p[1].n=2, p[1].more=9
            Kind k; By_kind(k) c; | 02 07 | k='rain', c.depth=7
            Kind k; By_kind(k) c; | 03 01 02 | k='snow', c.where.x=1, c.where.y=2
            Kind k; By_kind(k) ""; | 00 01 02 | k='none', other=258
            uint8 n; By_kind(n * 2 + 1) c; | 01 01 02 | n=1, c.where.x=1, c.where.y=2
            Turned c; | 01 02 | c.where.x=1, c.where.y=2
            string s; By_word(s) w; | 61 62 00 05 | s='ab', w.yes=5
            string s; By_word(s) w; | 00 05 | s='', w.empty=5
            uint8 n; By_rule r; | 09 01 | n=9, r.low=1
            uint8 n; By_rule r; | 0a 01 02 | n=10, r.middle=258
            uint8 n; switch (n) { case 1 : uint8 a; case 2 : case 3 : int16 b; default : char c; } | 01 05 | n=1, a=5
            uint8 n; switch (n) { case 1 : uint8 a; case 2 : case 3 : int16 b; default : char c; } | 02 | n=2
            int8 n; switch(n) { case 1 : uint8 a; case 2 : case 3 : int16 b; default : char c; }|03 01 00|n=3, b=256
            uint8 n; switch (n) { case 1 : uint8 a; case 2 : case 3 : int16 b; default : char c; } | 04 61 | n=4, c=97
            uint8 n; switch_expr { case (n > 5) : uint8 a; default : uint8 c; } | 05 07 | n=5, c=7
            uint8 n; if (n) { byte_order little_endian; } uint16 v; | 01 01 00 | n=1, v=1
            uint8 n; if (n) { byte_order little_endian; } uint16 v; | 00 01 00 | n=0, v=256
            """)
    void takesTheSameBranch(String content, String message, String expected) {
        assertRoundTrip(content, message, expected);
    }

    /**
     * Variables are in the map with their first value, and take no byte. What {@code set} changes is seen by the
     * expressions alone, and can be any value (AMB-47).
     *
     * @param content content of the main type
     * @param message its bytes
     * @param expected its values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 n; var uint16 twice = n * 2; uint8 z; | c8 01 | n=200, twice=400, z=1
            uint8 n; var float64 half = n / 2.0; | 03 | n=3, half=1.5d
            uint8 n; var float32 tenth = n / 10.0; | 01 | n=1, tenth=0.1d
            uint8 n; var Kind k = n; | 02 | n=2, k='rain'
            uint8 n; var Kind k = Kind::snow; if (k == n) { uint8 a; } | 03 04 | n=3, k='snow', a=4
            uint8 n; var bool8 big = n > 9; if (big) { uint8 a; } | 0a 04 | n=10, big=true, a=4
            uint8 n; var string s = "x"; if (s + "y" == "xy") { uint8 a; } | 01 04 | n=1, s='x', a=4
            uint8 n; var string(2) s = "xy"; | 01 | n=1, s='xy'
            uint8 n; var char c = 0xff - 256; | 01 | n=1, c=-1
            uint8 n; var uint32{q=3} x = 23; if (x == 69) { uint8 a; } | 01 04 | n=1, x=69, a=4
            uint8 n; var int8{q=0.5:o=1} x = 3; | 01 | n=1, x=2.5d
            uint8 n; var uint8{ns=7} x = 7; if (x == 7) { uint8 a; } | 01 04 | n=1, x=null, a=4
            uint8 n; var uint8[2] v = n + 1; if (v[0] + v[1] == 4) { uint8 a; } | 01 04 | n=1, v[0]=2, v[1]=2, a=4
            uint8 n; var uint8 v = 1; set v = v + n; set v = v * 2; uint8 a; | 03 04 | n=3, v=1, a=4
            uint8 n; var uint8[2] v = 0; set v[n] = 5; | 01 | n=1, v[0]=0, v[1]=0
            uint8 n; var Kind k = 0; set k = 2; if (k == 2) { uint8 a; } | 01 04 | n=1, k='none', a=4
            uint8 n; var bool8 b = 0; set b = n; if (b) { uint8 a; } | 01 04 | n=1, b=false, a=4
            uint8 n; var uint8{q=3} x = 1; set x = x + 1; if (x == 4) { uint8 a; } | 01 04 | n=1, x=3, a=4
            uint8 n; var uint8{q=0.5} x = 1; set x = 2; if (x == 2) { uint8 a; } | 01 04 | n=1, x=0.5d, a=4
            uint8 n; set n = n + 1; if (n == 2) { uint8 a; } | 01 04 | n=1, a=4
            Kind k; set k = 3; if (k == Kind::snow) { uint8 a; } | 02 04 | k='rain', a=4
            Point p; set p.x = 9; if (p.x == 9) { uint8 a; } | 01 02 04 | p.x=1, p.y=2, a=4
            uint8 n; set n = 9; uint8 n; if (n == 2) { uint8 a; } | 01 02 04 | n=1, n#2=2, a=4
            struct { uint8 n; var uint8 d = n * 2; } a; if (d == 6) { uint8 z; } | 03 04 | a.n=3, a.d=6, z=4
            bitfield8 { uint4 lo; var uint8 t = lo * 2; set t = t + 1; uint4 hi; } b; | 21 | b.lo=1, b.t=2, b.hi=2
            uint8 n; set n = 256; if (n == 256) { uint8 a; } | 03 04 | n=3, a=4
            uint8 n; var uint8{q=2} v = 1; set v = 1.5; if (v == 1.5) { uint8 a; } | 03 04 | n=3, v=2, a=4
            uint8 n; var uint8 v = 1; set v = "a"; if (v == "a") { uint8 a; } | 03 04 | n=3, v=1, a=4
            uint8[2] v; if (v == 5) { uint8 a; } | 04 05 06 | v[0]=4, v[1]=5, a=6
            uint8[2][2] v; if (v == 4 && v[1][0] == 2) { uint8 a; } | 01 02 03 04 05 \
            | v[0][0]=1, v[1][0]=2, v[0][1]=3, v[1][1]=4, a=5
            struct { var uint8 v = 1; } a; struct { var uint8 v = 2; } b; uint8 n; | 05 | a.v=1, b.v=2, n=5
            uint8 n; if (n) { var uint8 v = 1; } else { var uint8 v = 2; } | 00 | n=0, v=2
            """)
    void calculatesVariables(String content, String message, String expected) {
        assertRoundTrip(content, message, expected);
    }

    /** A variable is calculated again when encoding: its value in the map has no effect, and gives no diagnostic. */
    @Test
    void ignoresTheVariablesOfTheMap() {
        WsgdCodec codec = codec("uint8 n; var uint8 v = n + 1; if (v == 2) { uint8 a; }");
        for (String variable : List.of("", ", v=2", ", v=99", ", v=null", ", v='text'")) {
            assertEquals("0107 | ", Message.encode(codec, "n=1, a=7" + variable));
        }
    }

    /** The branches come from the values written: defaults, no-statement values and rounded values. */
    @Test
    void usesTheValuesWritten() {
        assertEquals("0005 | ", Message.encode(codec("uint8 n; if (n == 0) { uint8 a; }"), "a=5"));
        assertEquals("ff05 | ", Message.encode(codec("uint8{ns=255} n; if (n == 255) { uint8 a; }"), "a=5"));
        // 2.2 is written as raw 4, which a reader sees as 2.0.
        assertEquals("0405 | ", Message.encode(codec("uint8{q=0.5} n; if (n == 2) { uint8 a; }"), "n=2.2d, a=5"));
        assertEquals("00 | UNUSED_KEY a@-", Message.encode(codec("uint8 n; if (n) { uint8 a; }"), "a=5"));
        assertEquals("0005 | ", Message.encode(codec("string s; if (s == \"\") { uint8 a; }"), "a=5"));
        assertEquals("000005 | ", Message.encode(codec("string(2) s; if (s == \"\") { uint8 a; }"), "a=5"));
        assertEquals("0005 | ", Message.encode(codec("char c; if (c == 0) { uint8 a; }"), "a=5"));
        assertEquals("0005 | ", Message.encode(codec("Kind k; if (k == Kind::none) { uint8 a; }"), "a=5"));
        assertEquals("ff05 | ", Message.encode(codec("int8 n; if (n < 0) { uint8 a; }"), "n=-1, a=5"));
        assertEquals("0f05 | ", Message.encode(
                codec("bitfield8 { uint4 lo; uint4 hi; } b; if (lo == 15 && hi == 0) { uint8 a; }"), "b.lo=15, a=5"));
    }

    /**
     * What a switch or a variable must report is reported in the direction that needs it.
     *
     * @param content content of the main type
     * @param message its bytes
     * @param decoding diagnostics of the decoding
     * @param encoding diagnostics of the encoding
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 n; switch (n) { case 1 : uint8 a; } | 02 | NO_MATCHING_CASE@8 | NO_MATCHING_CASE@8
            uint8 n; switch_expr { case (n == 1) : uint8 a; } | 02 | NO_MATCHING_CASE@8 | NO_MATCHING_CASE@8
            string s; By_word(s) w; | 62 00 | NO_MATCHING_CASE w@16 | NO_MATCHING_CASE w@16
            uint8 n; if (n) { error "e"; } | 01 | REPORTED_BY_DESCRIPTION@8 | REPORTED_BY_DESCRIPTION@8
            uint8 n; var uint8{max=5} v = n; | 09 | VALUE_OUT_OF_RANGE v@8 | ``
            uint8 n; var Kind k = n; | 09 | UNKNOWN_ENUM_VALUE k@8 | ``
            uint8 n; var Kind k = 0; set k = 9; | 01 | `` | ``
            """)
    void reports(String content, String message, String decoding, String encoding) {
        WsgdCodec codec = codec(content);
        var result = codec.decode(Message.bytes(message));
        assertEquals(decoding, Message.show(result.diagnostics()));
        assertEquals(message.replace(" ", "") + " | " + encoding, Message.encode(codec, result.values()));
    }

    /**
     * What cannot be calculated stops the message, with the place in the description, in both directions.
     *
     * @param content content of the main type
     * @param message its bytes
     * @param values the same as a map
     * @param code the code
     * @param column column of the failure, from the start of the content
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8 n; if (1 / n) { } | 00 | n=0 | EVALUATION_FAILED | 18
            uint8 n; var uint8 v = n * 2; | c8 | n=200 | EVALUATION_FAILED | 24
            uint8 n; var uint8 v = n / 2.0; | 03 | n=3 | EVALUATION_FAILED | 24
            uint8 n; var string v = n; | 03 | n=3 | EVALUATION_FAILED | 25
            uint8 n; var string(1) v = "ab"; | 03 | n=3 | EVALUATION_FAILED | 28
            uint8 n; if (n) { uint8 a; } if (a) { } | 00 | n=0 | EVALUATION_FAILED | 34
            uint8 n; if (n) { uint8 a; } set a = 1; | 00 | n=0 | EVALUATION_FAILED | 34
            uint8[2] v; if (v[2]) { } | 01 02 | v[0]=1, v[1]=2 | EVALUATION_FAILED | 17
            uint8[2] v; if (v[0 - 1]) { } | 01 02 | v[0]=1, v[1]=2 | EVALUATION_FAILED | 19
            uint8[2] v; if (v[0.5]) { } | 01 02 | v[0]=1, v[1]=2 | EVALUATION_FAILED | 19
            Point p; if (p) { } | 01 02 | p.x=1, p.y=2 | EVALUATION_FAILED | 14
            raw(1) r; if (r) { } | 01 | r=<01> | EVALUATION_FAILED | 15
            uint8 n; switch (n) { case "a" : uint8 a; } | 01 | n=1 | EVALUATION_FAILED | 28
            uint8 n; var uint8{tei=this * 0.5} v = 1; | 01 | n=1 | EVALUATION_FAILED | 24
            uint8 n; if (n == this) { } | 01 | n=1 | EVALUATION_FAILED | 19
            uint8 n; if (n == this_msg) { } | 01 | n=1 | UNSUPPORTED_CONSTRUCT | 19
            uint8 n; if (n == nil) { } | 01 | n=1 | UNSUPPORTED_CONSTRUCT | 19
            """)
    void refusesWhatHasNoValue(String content, String message, String values, ErrorCode code, int column) {
        WsgdCodec codec = codec(content);
        for (WsgdException error : List.of(
                assertThrows(DecodeException.class, () -> codec.decode(Message.bytes(message))),
                assertThrows(EncodeException.class, () -> Message.encode(codec, values)))) {
            assertEquals(code, error.code(), error.getMessage());
            assertEquals(column + "struct Body { ".length(), error.location().orElseThrow().column());
        }
    }

    /** An index that comes from the message is not shown (QR-SEC-006). */
    @Test
    void hidesTheIndex() {
        String text = assertThrows(DecodeException.class, () -> codec("uint8[2] v; uint8 i; if (v[i]) { }")
                .decode(Message.bytes("01 02 c8"))).getMessage();
        assertEquals("'v' has no value at this point of the message", text);
    }

    /**
     * A name that nothing can define before its use is refused at load (FR-DSC-004).
     *
     * @param definitions the definitions, where a mark precedes the place of the error
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "struct Body { if (»later) { } uint8 later; }",
        "struct Body { uint8 a; if (»a.later) { } Point later; }",
        "struct Other { uint8 lost; } struct Body { if (»lost) { } }",
        "struct Body { var uint8 v = »v + 1; }",
        "struct Body { set »v = 1; var uint8 v = 1; }",
        "struct Body { var uint8 v = 1; set v = »w; uint8 w; }",
        "struct Body { switch (»later) { } uint8 later; }",
        "struct Body { By_kind(»later) k; uint8 later; }",
        "struct Body { switch_expr { case (»later) : } uint8 later; }",
        "struct Body { uint8[»later] v; uint8 later; }",
        "struct Body { if (1) { uint8 a; } else if (»later) { } uint8 later; }",
        "struct Body { bitfield8 { var uint8 v = »later; uint8 later; } b; }",
        "struct Body { struct { if (»later) { } } s; uint8 later; }",
        "struct Body { Inner i; uint8 later; } struct Unused { uint8 q; }",
        "struct Body { while (»later) { } uint8 later; }",
        "struct Body { while (1) { if (»later) { } } uint8 later; }",
        "struct Body { move_position_bits »later; uint8 later; }",
        "struct Body { uint8{tei=this + »later} a; uint8 later; }"
    })
    void refusesUnreachableNames(String definitions) {
        String inner = "struct Inner { if (»later) { } }";
        String marked = definitions.contains("Inner i") ? inner + " struct Later; " + definitions : definitions;
        String all = TYPES + marked;
        DescriptionException error =
                assertThrows(DescriptionException.class, () -> Message.codec(all.replace("»", "")));
        assertEquals(ErrorCode.UNDEFINED_NAME, error.code(), error.getMessage());
        assertEquals(marked.indexOf('»') + 1, error.location().orElseThrow().column());
    }

    /**
     * A name that some path can define is accepted, even if this one does not.
     *
     * @param definitions the definitions
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "struct Body { uint8 n; if (n) { uint8 a; } else if (0 && a) { } }",
        "struct Body { uint8 n; if (n) { uint8 a; } if (n && a) { } }",
        "struct Use { if (0 && later) { } } struct Body { Use a; uint8 later; Use b; }",
        "struct Deep { if (0 && later) { } } struct Use { Deep d; } struct Body { Use a; uint8 later; Use b; }",
        "struct Self { uint8 n; if (0 && later) { } if (n) { Self s; } uint8 later; } struct Body { Self s; }",
        "struct Body { uint8 n; if (0) { while (later) { uint8 later; } } }",
        "struct Body { uint8 n; if (0) { do { if (later) { } uint8 later; } while (later); } }",
        "struct Body { if (0 && kind) { } uint8 n; }",
        "struct Unused { if (later) { } uint8 later; } struct Body { uint8 n; }",
        "function int8 f (in int8 p) { return p; } struct Body { uint8 n; }",
        "struct Body { uint8 n; if (0 && pinfo.fd.num) { } }"
    })
    void acceptsNamesThatAPathDefines(String definitions) {
        assertEquals(0L, Message.codec(TYPES + definitions).decode(Message.bytes("00 00 00 00")).values().values()
                .iterator().next());
    }

    /**
     * A variable that takes a name already used in the same sequence of statements is reported (AMB-48).
     *
     * @param content content of the main type
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "uint8 v; var uint8 »v = 1;", "var uint8 v = 1; var uint8 »v = 2;", "Point v; var uint8 »v = 1;",
        "struct { } v; var uint8 »v = 1;", "bitfield8 { } v; var uint8 »v = 1;",
        "bitfield8 { uint4 v; var uint8 »v = 1; } b;", "uint8 n; if (n) { uint8 v; var uint8 »v = 1; }"
    })
    void reportsRepeatedVariables(String content) {
        String marked = "struct Body { " + content + " }";
        var kept = Message.codec(TYPES + marked.replace("»", "")).loadDiagnostics().kept();
        assertEquals(List.of(DiagnosticCode.DISCOURAGED_NAME), kept.stream().map(Diagnostic::code).toList());
        assertEquals("the documentation of WSGD forbids a variable that takes the name 'v', already used",
                kept.getFirst().text());
        assertEquals(marked.indexOf('»') + 1, kept.getFirst().location().orElseThrow().column());
    }

    /** Such a variable takes the place of the first value, as a second field does (AMB-48). */
    @Test
    void usesTheLastOfTwoNames() {
        WsgdCodec codec = codec("uint8 n; var uint8 n = n + 1; if (n == 2) { uint8 a; }");
        assertEquals("n=1, n#2=2, a=4", Message.decode(codec, "01 04"));
        assertEquals("0104 | ", Message.encode(codec, "n=1, a=4"));
    }

    /** Global data start again with each message, can change within it, and are not in the map (FR-DEC-016). */
    @Test
    void keepsGlobalDataForOneMessage() {
        WsgdCodec codec = Message.load("""
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_MAIN_TYPE Any(global.shift + kind)
                GLOBAL_DATA_TYPE Shared
                PROTO_TYPE_DEFINITIONS byte_order big_endian;
                struct Shared { var uint8 count = 1; var uint8 shift = global.count + 1; var uint8[2] list = 7; }
                struct Header { uint8 kind; }
                switch Any { case 3 : Header h; set global.count = global.count + h.kind;
                if (global.count == 2 && global.list[1] == 7) { uint8 count; } if (count == 5) { uint8 last; } }
                """, CodecOptions.defaults());
        for (int time = 0; time < 2; time++) {
            assertEquals("@id=1, h.kind=1, count=5, last=6", Message.decode(codec, "01 05 06"));
        }
        // Global data are not fields: a single one chooses, with their first value (ADR 0032).
        assertEquals("010506 | ", Message.encode(codec, "@id=1, count=5, last=6"));
    }

    /** Global data work when encoding too, inside a content. A value that is not handled stops only its readers. */
    @Test
    void usesGlobalDataWhenEncoding() {
        String settings = """
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_MAIN_TYPE Body
                GLOBAL_DATA_TYPE Shared
                PROTO_TYPE_DEFINITIONS byte_order big_endian;
                struct Shared { var uint8 count = 1; var uint8 lost = nil; } struct Header { uint8 kind; }
                """;
        WsgdCodec codec = Message.load(settings
                + "struct Body { uint8 n; set global.count = n; if (global.count == 2) { uint8 a; } }",
                CodecOptions.defaults());
        assertEquals("0205 | ", Message.encode(codec, "n=2, a=5"));
        assertEquals("01 | ", Message.encode(codec, "n=1"));
        // The failure gives the place of the variable: 1 * 300 exceeds 255.
        WsgdCodec faulty = Message.load(settings.replace("lost = nil", "lost = global.count * 300")
                + "struct Body { uint8 n; }", CodecOptions.defaults());
        for (WsgdException error : List.of(assertThrows(DecodeException.class, () -> Message.decode(faulty, "01")),
                assertThrows(EncodeException.class, () -> Message.encode(faulty, "n=1")))) {
            assertEquals(ErrorCode.EVALUATION_FAILED, error.code());
            assertEquals("struct Shared { var uint8 count = 1; var uint8 lost = ".length() + 1,
                    error.location().orElseThrow().column());
        }
        WsgdCodec reader = Message.load(settings + "struct Body { uint8 n; if (n && global.lost) { } }",
                CodecOptions.defaults());
        assertEquals("n=0", Message.decode(reader, "00"));
        assertEquals(ErrorCode.UNSUPPORTED_CONSTRUCT,
                assertThrows(DecodeException.class, () -> Message.decode(reader, "01")).code());
        WsgdCodec writer = Message.load(settings
                + "struct Body { uint8 n; set global.lost = n; if (global.lost) { uint8 a; } }",
                CodecOptions.defaults());
        assertEquals("n=1, a=2", Message.decode(writer, "01 02"));
    }

    /**
     * A content that depends on the total length needs this length in the map, and checks it (ADR 0030).
     *
     * @param values the map
     * @param expected the bytes, or the code and the key
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            h.kind=1, h.size=4, a=5, b=6        | 01040506
            h.kind=1, h.size=3, a=5             | 010305
            h.kind=1, a=5, b=6                  | LENGTH_REQUIRED h.size
            h.kind=1, h.size=null, a=5          | LENGTH_REQUIRED h.size
            h.kind=1, h.size=9, a=5, b=6        | BRANCH_CHANGED_BY_LENGTH h.size
            h.kind=1, h.size=2, a=5, b=6        | BRANCH_CHANGED_BY_LENGTH h.size
            h.kind=1, h.size=300, a=5           | VALUE_DOES_NOT_FIT h.size
            h.kind=1, h.size='a', a=5           | WRONG_VALUE_TYPE h.size
            """)
    void checksTheLengthThatAConditionUses(String values, String expected) {
        for (String use : List.of("if (h.size > 3)", "var uint8 left = h.size - 1; if (left > 2)",
                "var uint8 v = 0; set v = h.size; var uint8 w = v; if (w > 3)",
                "switch_expr { case (size <= 3) : default :")) {
            WsgdCodec codec = sized(
                    "Header h; uint8 a; " + use + (use.endsWith(":") ? " uint8 b; }" : " { uint8 b; }"));
            assertEquals(expected, encodeOrFail(codec, values), use);
        }
    }

    /** Without any content that depends on it, the length is still calculated, even if a variable uses it. */
    @Test
    void calculatesTheLengthThatOnlyAVariableUses() {
        WsgdCodec codec = sized("Header h; uint8 a; var uint8 left = h.size - 1; set left = left + 1;"
                + " var uint8 other = left;");
        assertEquals("010305", encodeOrFail(codec, "h.kind=1, a=5"));
        assertEquals("010305 | LENGTH_REPLACED h.size@8", Message.encode(codec, "h.kind=1, h.size=9, a=5"));
        assertEquals("h.kind=1, h.size=3, a=5, left=2, other=3", Message.decode(codec, "01 03 05"));
    }

    /**
     * The identifier is the field itself, even if the choice is calculated from it. It is a single field (ADR 0032).
     *
     * @param main value of the setting
     * @param values the map
     * @param expected the bytes, or the code and the key
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            Any(kind & 0x0f)       | @id=17, a.sub=2, one=3      | 110203
            Any(kind & 0x0f)       | @id=34, b.kind=34, b.sub=2, two=3 | 22020003
            Any(kind & 0x0f)       | b.kind=34, two=3            | IDENTIFIER_REQUIRED @id
            Any(kind & 0x0f)       | @id=18, b.kind=2            | IDENTIFIER_REQUIRED b.kind
            Any(kind & 0x0f)       | @id=5                       | NO_MATCHING_CASE @id
            Any(kind + kind)       | @id=1, b.sub=2, two=3       | 01020003
            Any(kind * 8 + sub)    | @id=0, b.sub=2, two=3       | UNSUPPORTED_CONSTRUCT -
            One                    | @id=1, a.sub=2, one=3       | 010203
            One                    | @id=7, b.sub=2, two=3       | 07020003
            Two                    | @id=1, a.sub=2, one=3       | UNSUPPORTED_CONSTRUCT -
            """)
    void choosesTheMessage(String main, String values, String expected) {
        WsgdCodec codec = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE " + main + """

                PROTO_TYPE_DEFINITIONS byte_order big_endian;
                struct Header { uint8 kind; uint8 sub; }
                switch Any { case 1 : Header a; uint8 one; case 2 : Header b; uint16 two; }
                switch_expr One { case (kind == 1 && kind < 5) : Header a; uint8 one; default : Header b; uint16 two; }
                switch_expr Two { case (kind == 1 && sub == 2) : Header a; uint8 one; default : Header b; uint16 two; }
                """, CodecOptions.defaults());
        assertEquals(expected, encodeOrFail(codec, values));
        // Two fields choose together: neither of them names the message.
        assertEquals(!expected.startsWith("UNSUPPORTED"), Message.decode(codec, "01 02 00 03").startsWith("@id=1, "));
    }

    /**
     * The identifier is found by its name, wherever the conditions of the header put it (ADR 0030).
     *
     * @param header content of the header
     * @param values the map
     * @param expected the bytes, or the code and the key
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            if (n) { uint8 pad; } uint8 kind;       | @id=1, one=3                                | 000103
            if (n) { uint8 pad; } uint8 kind;       | @id=1, h.n=1, h.pad=9, h.kind=1, one=3      | 01090103
            if (n) { uint8 pad; } uint8 kind;       | @id=2, head.n=1, head.pad=9, two=3          | 0109020003
            if (n) { uint8 pad; } uint8 kind;       | @id=2, head.kind=1, two=3       | IDENTIFIER_REQUIRED head.kind
            if (n) { uint8 pad; } uint8 kind;       | h.n=1, h.kind=1, one=3          | IDENTIFIER_REQUIRED @id
            if (n) { uint8 pad; } uint8 kind;       | @id=7                           | NO_MATCHING_CASE @id
            if (n) { string s; } uint8 kind;        | @id=1, h.n=1, h.s='A', one=3                | 0141000103
            switch (n) { case 1 : uint8 pad; case 2 : } uint8 kind; | @id=1, h.n=2, one=3         | 020103
            if (n == 9) { } else { uint8 kind; }    | @id=1, one=3                                | 000103
            if (n == 5) { uint8 kind; }             | @id=1, h.n=5, one=3                         | 050103
            if (n == 5) { uint8 kind; }             | @id=1, one=3                    | IDENTIFIER_REQUIRED @id
            if (n) { uint8 pad; } uint8 kind; uint8 kind; | @id=1, h.kind=9, one=3           | 00090103
            switch (n) { default : } uint8 kind; uint8 kind; | @id=1, h.kind=9, one=3        | 00090103
            uint8 kind; uint8 kind;                 | @id=1, h.kind=9, one=3                 | 00090103
            """)
    void findsTheIdentifierAfterACondition(String header, String values, String expected) {
        WsgdCodec codec = Message.load("""
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_MAIN_TYPE Any(kind)
                PROTO_TYPE_DEFINITIONS byte_order big_endian;
                struct Header { uint8 n;\s""" + header
                + " } switch Any { case 1 : Header h; uint8 one; case 2 : Header head; uint16 two; }",
                CodecOptions.defaults());
        assertEquals(expected, encodeOrFail(codec, values));
        if (Character.isDigit(expected.charAt(0))) {
            assertEquals(expected, Message.encode(codec, codec.decode(Message.bytes(expected)).values())
                    .replace(" | ", ""));
        }
    }

    /** A message that a reader would take for another one is refused, here since two orders of bytes are used. */
    @Test
    void refusesAMessageThatDesignatesAnother() {
        WsgdCodec codec = Message.load("""
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_MAIN_TYPE Any(kind)
                PROTO_TYPE_DEFINITIONS byte_order big_endian;
                struct Header { uint16 n; if (n == 1) { uint8 pad; } uint8 kind; }
                switch Any { case 1 : byte_order little_endian; Header h; case 2 : Header h; }
                """, CodecOptions.defaults());
        // The header alone is read with n = 256, so without a pad: the identifier is the byte that follows n.
        assertEquals("IDENTIFIER_REQUIRED @id", encodeOrFail(codec, "@id=1, h.n=1, h.pad=2"));
        assertEquals("01000101", encodeOrFail(codec, "@id=1, h.n=1, h.pad=1"));
    }

    /** Fields that only look like those of the header are not enough: their condition is another one. */
    @Test
    void refusesACopyOfTheHeaderWithItsOwnCondition() {
        String fields = "uint8 n; if (n) { uint8 pad; } uint8 kind;";
        WsgdCodec codec = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Any(kind)\n"
                + "PROTO_TYPE_DEFINITIONS struct Header { " + fields + " } switch Any { case 1 : " + fields + " }",
                CodecOptions.defaults());
        assertEquals("@id=1, n=0, kind=1", Message.decode(codec, "00 01"));
        assertEquals("UNSUPPORTED_CONSTRUCT -", encodeOrFail(codec, "@id=1, kind=1"));
    }

    /** The total length can come after a condition: its place is known once the message is written (ADR 0033). */
    @Test
    void writesALengthAfterACondition() {
        WsgdCodec codec = Message.load("""
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME n
                MSG_MAIN_TYPE Header
                MSG_TOTAL_LENGTH size
                PROTO_TYPE_DEFINITIONS struct Header { uint8 n; if (n) { uint8 pad; } uint8 size; }
                """, CodecOptions.defaults());
        assertEquals("n=1, pad=9, size=3", Message.decode(codec, "01 09 03"));
        assertEquals("010903", encodeOrFail(codec, "n=1, pad=9, size=3"));
        assertEquals("010903", encodeOrFail(codec, "n=1, pad=9"));
        assertEquals("0002", encodeOrFail(codec, "n=0"));
    }

    /**
     * An identifier that the map alone cannot tell is refused when encoding, and read when decoding (ADR 0030).
     *
     * @param header content of the header
     * @param message a message
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint8 n; if (n) { uint8 kind; } uint8 kind;         | 00 01
            uint8 n; switch (n) { case 1 : uint8 kind; default : } uint8 kind; | 00 01
            uint8 n; if (n) { uint8 kind; } else { uint8 kind; } | 00 01
            uint8 n; if (n) { var uint8 kind = 1; } uint8 kind; | 00 01
            uint8 kind; uint8 n; if (n) { uint8 kind; }         | 00 01 01
            uint8 n; var uint8 kind = n;                        | 01
            uint8 kind; set kind = 1;                           | 09
            uint8 kind; struct { var uint8 kind = 1; } s;       | 09
            """)
    void refusesAnAmbiguousIdentifier(String header, String message) {
        WsgdCodec codec = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Any(kind)\n"
                + "PROTO_TYPE_DEFINITIONS byte_order big_endian; struct Header { " + header
                + " } switch Any { case 1 : Header h; }", CodecOptions.defaults());
        var values = codec.decode(Message.bytes(message)).values();
        assertTrue(values.keySet().stream().allMatch(
                key -> key.startsWith("h.") || key.equals("@id")), values.toString());
        assertEquals(ErrorCode.UNSUPPORTED_CONSTRUCT,
                assertThrows(EncodeException.class, () -> Message.encode(codec, values)).code());
    }

    /** What follows the identifier in the header can depend on it. */
    @Test
    void acceptsAConditionAfterTheIdentifier() {
        WsgdCodec codec = Message.load("""
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_MAIN_TYPE Any(kind)
                MSG_TOTAL_LENGTH size
                PROTO_TYPE_DEFINITIONS byte_order big_endian;
                struct Header { uint8 kind; uint8 size; if (kind == 2) { string word; } }
                switch Any { case 1 : Header h; uint8 a; default : Header h; uint8 b; }
                """, CodecOptions.defaults());
        assertEquals("010305 | ", Message.encode(codec, "@id=1, a=5"));
        assertEquals("0205410007 | ", Message.encode(codec, "@id=2, h.word='A', b=7"));
        assertEquals("@id=2, h.kind=2, h.size=5, h.word='A', b=7", Message.decode(codec, "02 05 41 00 07"));
    }

    /** A message that a reader could not start is refused: its header needs more than the content holds. */
    @Test
    void refusesAContentWithoutTheWholeHeader() {
        WsgdCodec codec = Message.load("""
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_MAIN_TYPE Body
                PROTO_TYPE_DEFINITIONS byte_order big_endian;
                struct Header { bitfield8 { uint4 lo; uint4 kind; } b; if (kind == 1 && lo == 2) { uint32 more; } }
                struct Body { uint8 a; }
                """, CodecOptions.defaults());
        assertEquals("00 | ", Message.encode(codec, "a=0"));
        assertEquals("LENGTH_INCONSISTENT -", encodeOrFail(codec, "a=18"));
    }

    /** Branches and switches count for the nesting, since they use the stack (QR-SEC-002). */
    @Test
    void limitsTheNestingOfBranches() {
        CodecOptions options = CodecOptions.defaults().withLimit(Limit.MESSAGE_NESTING, 4);
        String three = "uint8 n; if (1) { if (1) { switch (n) { default : uint8 a; } } }";
        assertEquals("n=1, a=2",
                Message.decode(Message.codec(TYPES + "struct Body { " + three + " }", options), "01 02"));
        WsgdCodec deeper = Message.codec(TYPES + "struct Body { if (1) { " + three + " } }", options);
        for (WsgdException error : List.of(
                assertThrows(DecodeException.class, () -> Message.decode(deeper, "01 02")),
                assertThrows(EncodeException.class, () -> Message.encode(deeper, "n=1, a=2")))) {
            assertEquals(Optional.of(Limit.MESSAGE_NESTING), error.limit());
        }
    }

    /** A value is found at once, however many precede it: the work stays in proportion. */
    @Test
    void findsNamesWithoutASearch() {
        int count = 1_000;
        String checks = "if (first == 1) { uint8 a; } ".repeat(count);
        WsgdCodec codec = Message.codec(TYPES + "struct Body { uint8 first; " + checks + "}",
                CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, 10L * count));
        String message = "01" + "02".repeat(count);
        assertEquals(count + 1, codec.decode(Message.bytes(message)).values().size());
    }

    /** The cases of a switch are sorted once: a long switch in a long message stays fast. */
    @Test
    void sortsTheCasesOnce() {
        StringBuilder cases = new StringBuilder();
        IntStream.range(0, 250).forEach(value -> cases.append("case ").append(value).append(" : uint8 a; "));
        WsgdCodec codec = Message.codec(TYPES + "struct Item { uint8 n; switch (n) { " + cases + "} }"
                + " struct Body { Item[20] i; }");
        assertEquals(40, codec.decode(Message.bytes("f905".repeat(20))).values().size());
    }

    /**
     * Decodes a message, checks its values without any diagnostic, then encodes them.
     *
     * @param content content of the main type
     * @param message the bytes
     * @param expected the values
     */
    private static void assertRoundTrip(String content, String message, String expected) {
        WsgdCodec codec = codec(content);
        assertEquals(0, codec.loadDiagnostics().warningCount());
        var result = codec.decode(Message.bytes(message));
        assertEquals(expected + " | ", Message.show(result));
        assertEquals(message.replace(" ", "") + " | ", Message.encode(codec, result.values()));
    }

    /**
     * Loads a description.
     *
     * @param content content of the main type
     * @return the codec
     */
    private static WsgdCodec codec(String content) {
        return Message.codec(TYPES + "struct Body { " + content + " }");
    }

    /**
     * Loads a description that states a total length.
     *
     * @param content content of the main type
     * @return the codec
     */
    private static WsgdCodec sized(String content) {
        return Message.load("""
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_MAIN_TYPE Body
                MSG_TOTAL_LENGTH size
                PROTO_TYPE_DEFINITIONS byte_order big_endian;
                struct Header { uint8 kind; uint8 size; }
                """ + "struct Body { " + content + " }", CodecOptions.defaults());
    }

    /**
     * Encodes a message.
     *
     * @param codec the codec
     * @param values the map
     * @return the bytes, or the code and the key of the failure
     */
    private static String encodeOrFail(WsgdCodec codec, String values) {
        try {
            return Message.encode(codec, values).split(" ")[0];
        } catch (EncodeException e) {
            return e.code() + " " + e.key().orElse("-");
        }
    }
}
