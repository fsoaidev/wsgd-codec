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
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.DecodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Reaches what the decoder refuses: constructs of later versions, wrong positions, and the limits (FR-DSC-006,
 * FR-DEC-002, FR-CFG-002, QR-SEC-002, QR-SEC-003).
 */
class RefusedMessageTest {

    /** Definitions that the contents under test can use. */
    private static final String TYPES = """
            byte_order big_endian;
            struct Empty { }
            switch Leave { case 1 : break; }
            function void nothing () { return; }
            """;

    /**
     * A construct of a later version is announced at load, and stops the decoding that reaches it.
     *
     * @param content content that follows a first byte
     * @param place key, if there is one, and offset of the failure
     * @param name start of the text, which names the construct
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            break; | @8 | a 'break'
            while (a == 9) { } break; | @8 | a 'break'
            while (a) { Leave(1) b; } | b[0]@8 | a 'break'
            if (a) { continue; } | @8 | a 'break'
            while (a) { struct { break; } b; } | b[0]@8 | a 'break'
            decoder decoder_utf8; | @8 | 'decoder'
            save_position here; | @8 | a position
            goto_position here; save_position here; | @8 | a position
            move_position_bytes 1; | @8 | a position
            move_position_bits 1; | @8 | a position
            var uint8 v = to_integer("1"); | v@8 | a function
            if (print("x") == "x") { } | @8 | a function
            if (a == system::bits) { } | @8 | the calculation of this constant
            call nothing (); | @8 | 'call'
            uint8[a] b; | b@8 | a size
            uint8[*] b; | b@8 | a size
            uint8[+] b; | b@8 | a size
            uint8[2][a] b; | b[0]@8 | a size
            raw(*) b; | b@8 | a size
            raw(a) b; | b@8 | a size
            string(a) b; | b@8 | a size
            uint8{tei=this} b; | b@8 | a transformation
            uint8{tef=this} b; | b@8 | a transformation
            uint8{ns=to_integer("1")} b; | b@16 | a value
            string{decoder=decoder_utf8}(2) b; | b@8 | a decoder
            bitfield8 { uint4{tei=this} c; } b; | b@16 | a transformation
            uint8{q=to_integer("1")} b; | b@16 | a value
            uint8{o=to_integer("1")} b; | b@16 | a value
            uint8{min=to_integer("1")} b; | b@16 | a value
            uint8{max=to_integer("1")} b; | b@16 | a value
            """)
    void refusesConstructsOfLaterVersions(String content, String place, String name) {
        WsgdCodec codec = Message.codec(TYPES + "struct Body { uint8 a; " + content + " }");
        assertTrue(codec.loadDiagnostics().kept().stream().anyMatch(one ->
                one.code() == DiagnosticCode.UNSUPPORTED_CONSTRUCT && (one.text().contains("not supported yet")
                        || one.text().contains("cannot be calculated"))));
        String text = assertRefused(codec, ErrorCode.UNSUPPORTED_CONSTRUCT, place).getMessage();
        assertTrue(text.startsWith(name) && text.endsWith(" is not supported yet"), text);
        // The same construct has no effect in a type that the message does not use.
        assertEquals("a=1", Message.decode(Message.codec(TYPES
                + "struct Unused { uint8 a; " + content + " } struct Body { uint8 a; spare[3] rest; }"),
                "01 02 03 04"));
    }

    /**
     * Little endian on several bytes needs a whole number of them, and raw data starts on a whole one (AMB-04).
     *
     * @param content content of the main type
     * @param code the code
     * @param place key and offset of the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            byte_order little_endian; uint12 a; | UNSUPPORTED_BYTE_ORDER | a@0
            byte_order little_endian; uint4 a; uint5 b; | UNSUPPORTED_BYTE_ORDER | b@4
            uint4 a; uint5{byte_order=little_endian} b; | UNSUPPORTED_BYTE_ORDER | b@4
            uint4 a; byte_order little_endian; uint15 b; | UNSUPPORTED_BYTE_ORDER | b@4
            uint4 a; raw(1) b; | UNSUPPORTED_CONSTRUCT | b@4
            """)
    void refusesWrongPositions(String content, ErrorCode code, String place) {
        assertRefused(Message.body("big", content), code, place);
    }

    /** A size is compared with the message before anything is allocated. */
    @Test
    void refusesHugeSizesAtOnce() {
        for (String type : new String[] {"raw", "string"}) {
            assertRefused(Message.body("big", type + "(9000000000000000000) a;"), ErrorCode.TRUNCATED_MESSAGE, "a@0");
        }
    }

    /**
     * Each limit stops a short message that would do too much work.
     *
     * @param limit the limit
     * @param definitions definitions with the main type
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            MESSAGE_NESTING | struct Body { Body again; }
            LOOP_ITERATIONS | struct Body { Empty[1000001] a; }
            LOOP_ITERATIONS | struct Body { Empty[1000][1001] a; }
            LOOP_ITERATIONS | struct Body { uint8[9000000000000000000] a; }
            MAP_ENTRIES | struct Row { raw(0) a; raw(0) b; raw(0) c; } struct Body { Row[400000] a; }
            """)
    void appliesTheLimits(Limit limit, String definitions) {
        assertLimit(limit, Message.codec(TYPES + definitions));
    }

    /** Each dimension of an array counts as a structure, since it uses the stack too. */
    @Test
    void limitsTheDimensions() {
        assertLimit(Limit.MESSAGE_NESTING, Message.codec(TYPES + "struct Body { uint8" + "[1]".repeat(64) + " a; }"));
        assertEquals("a" + "[0]".repeat(63) + "=1", Message.decode(
                Message.codec(TYPES + "struct Body { uint8" + "[1]".repeat(63) + " a; }"), "01"));
    }

    /** The content chosen by a switch is a level too. */
    @Test
    void limitsTheContentOfASwitch() {
        String text = "MSG_HEADER_TYPE Point\nMSG_ID_FIELD_NAME x\nMSG_MAIN_TYPE Any(x)\nPROTO_TYPE_DEFINITIONS"
                + " struct Point { uint8 x; } switch Any { case 1 : Point p; }";
        CodecOptions options = CodecOptions.defaults();
        assertEquals("@id=1, p.x=1",
                Message.decode(Message.load(text, options.withLimit(Limit.MESSAGE_NESTING, 2)), "01"));
        // The identifier is an entry of the map too (FR-MAP-009).
        assertEquals("@id=1, p.x=1",
                Message.decode(Message.load(text, options.withLimit(Limit.MAP_ENTRIES, 2)), "01"));
        assertLimit(Limit.MAP_ENTRIES, Message.load(text, options.withLimit(Limit.MAP_ENTRIES, 1)));
        assertLimit(Limit.MESSAGE_NESTING, Message.load(text, options.withLimit(Limit.MESSAGE_NESTING, 1)));
    }

    /** Structures without data, each made of two others, would take years. */
    @Test
    void limitsStructuresWithoutData() {
        StringBuilder definitions = new StringBuilder(TYPES).append("struct Level0 { }");
        for (int i = 1; i <= 60; i++) {
            definitions.append("struct Level%d { Level%d a; Level%d b; }%n".formatted(i, i - 1, i - 1));
        }
        assertLimit(Limit.EVALUATION_STEPS, Message.codec(definitions + "struct Body { Level60 a; }"));
    }

    /** A very long name counts as work each time that it is copied, in a key as in a diagnostic. */
    @Test
    void limitsLongNames() {
        String name = "n".repeat(100_000);
        assertLimit(Limit.EVALUATION_STEPS, Message.codec(TYPES
                + "struct Long { Empty " + name + "; } struct Body { Long[1001] a; }"));
        CodecOptions options = CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, 10_003);
        String definitions = "struct Body { spare " + "n".repeat(50_000) + "; }";
        // One step for the statement, 5001 for the name, and 5001 for the diagnostic.
        assertEquals("", Message.decode(Message.codec(definitions, options), "01"));
        assertLimit(Limit.EVALUATION_STEPS,
                Message.codec(definitions, options.withLimit(Limit.EVALUATION_STEPS, 10_002)));
    }

    /** Each range compared is work, and so is each value of the header that a setting looks at. */
    @Test
    void limitsRangesAndSearches() {
        assertLimit(Limit.EVALUATION_STEPS, Message.codec(TYPES + "struct Row { uint1" + "{max=0}".repeat(20) + " x; }"
                + " struct Body { Row[32] a; }", CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, 600)));
        String settings = "MSG_HEADER_TYPE Body\nMSG_ID_FIELD_NAME a\nMSG_MAIN_TYPE Body\nMSG_TOTAL_LENGTH a[0]"
                + " + a[0] - a[0]".repeat(5) + "\nPROTO_TYPE_DEFINITIONS struct Body { uint8[4] a; }";
        // In the header, 2 steps for the statement and its name, 4 for the values kept, 4 for them without their
        // index, and one for each of the 11 names of the length.
        DecodeException error = assertThrows(DecodeException.class, () -> Message.load(settings,
                CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, 20)).decode(Message.bytes("04 02 03 04")));
        assertEquals(Optional.of(Limit.EVALUATION_STEPS), error.limit());
        assertEquals("a[0]=4, a[1]=2, a[2]=3, a[3]=4", Message.decode(Message.load(settings,
                CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, 21)), "04 02 03 04"));
    }

    /** The limits of the options are used, to the unit. */
    @Test
    void appliesTheLimitsOfTheOptions() {
        String definitions = "struct Point { uint8 x; } struct Body { Point p; Point q; uint8[2] a; }";
        String values = "p.x=1, q.x=2, a[0]=3, a[1]=4";
        // Statements: p, x, q, x and a. Each one counts for one step, and its name for another.
        CodecOptions enough = CodecOptions.defaults().withLimit(Limit.MESSAGE_NESTING, 2)
                .withLimit(Limit.MAP_ENTRIES, 4).withLimit(Limit.LOOP_ITERATIONS, 2)
                .withLimit(Limit.EVALUATION_STEPS, 10);
        assertEquals(values, Message.decode(Message.codec(definitions, enough), "01 02 03 04"));
        for (Limit limit : new Limit[] {
            Limit.MESSAGE_NESTING, Limit.MAP_ENTRIES, Limit.LOOP_ITERATIONS, Limit.EVALUATION_STEPS}) {
            assertLimit(limit, Message.codec(definitions, enough.withLimit(limit, enough.limit(limit) - 1)));
        }
    }

    /**
     * Checks that a message stops at a limit.
     *
     * @param limit the limit
     * @param codec the codec
     */
    private static void assertLimit(Limit limit, WsgdCodec codec) {
        DecodeException error = assertThrows(DecodeException.class, () -> codec.decode(Message.bytes("01 02 03 04")));
        assertEquals(ErrorCode.LIMIT_EXCEEDED, error.code());
        assertEquals(Optional.of(limit), error.limit());
        assertTrue(error.location().isPresent());
        assertTrue(error.bitOffset().isPresent());
    }

    /**
     * Checks that a message is refused.
     *
     * @param codec the codec
     * @param code code of the failure
     * @param place key, if there is one, and offset of the failure; empty if there is no offset
     * @return the failure
     */
    private static DecodeException assertRefused(WsgdCodec codec, ErrorCode code, String place) {
        DecodeException error = assertThrows(DecodeException.class, () -> codec.decode(Message.bytes("01 02 03 04")));
        assertEquals(code, error.code());
        assertTrue(error.location().isPresent());
        assertEquals(place, error.key().orElse("")
                + (error.bitOffset().isPresent() ? "@" + error.bitOffset().getAsLong() : ""));
        return error;
    }
}
