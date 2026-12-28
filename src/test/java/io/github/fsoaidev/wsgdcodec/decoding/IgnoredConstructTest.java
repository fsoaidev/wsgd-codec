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
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticLevel;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.util.Collections;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Checks that the constructs without effect do not change the values, for each row that the matrix marks Skip
 * (FR-DSC-005, FR-DSC-008).
 */
class IgnoredConstructTest {

    /** A message that every content accepts. */
    private static final String MESSAGE = "01 02 03 04";

    /**
     * Loads a description.
     *
     * @param setting a setting, or an empty text
     * @param definition a definition, or an empty text
     * @param content content of the main type
     * @return the codec
     */
    private static WsgdCodec codec(String setting, String definition, String content) {
        return Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Body\n" + setting
                + "\nPROTO_TYPE_DEFINITIONS\nbyte_order big_endian;\n" + definition
                + "\nstruct Header { uint8 kind; }\nstruct Body { " + content + " }", CodecOptions.defaults());
    }

    /**
     * A setting has no effect on the values.
     *
     * @param setting the setting
     * @param level level of its diagnostic
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            PARENT_SUBFIELD udp.port | INFO
            PARENT_SUBFIELD_VALUES 40100 40101 | INFO
            PARENT_SUBFIELD_RANGE 1 2 | INFO
            PARENT_HEURISTIC udp | INFO
            HEURISTIC_FUNCTION looks_like_ours | INFO
            ADD_FOR_DECODE_AS_TABLE udp.port | INFO
            MSG_TITLE kind | INFO
            MSG_SUMMARY_SUBSIDIARY_FIELD_NAMES kind | INFO
            PACKET_CONTAINS_ONLY_COMPLETE_MSG yes | INFO
            PACKET_CONTAINS_ONLY_1_MSG no | INFO
            MANAGE_WIRESHARK_PINFO yes | WARNING
            SUBFIELD route uint16 | INFO
            SUBFIELD both uint32 from high low | INFO
            STATISTICS "Kinds" [ "By kind" kind ] | INFO
            """)
    void ignoresSettings(String setting, DiagnosticLevel level) {
        String content = "Header header; uint8 a;";
        compare(codec("", "", content), codec(setting, "", content), 1, level);
    }

    /**
     * A part of the content has no effect on the values.
     *
     * @param with content with the construct
     * @param without the same content without it
     * @param count number of diagnostics at load
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            uint8{d=hex} a; uint8{q=2:hex} b; | uint8 a; uint8{q=2} b; | 2
            uint8{de=print("%d}", this)} a; | uint8 a; | 1
            struct print ("%d", a) { int8 a; } s; | struct { int8 a; } s; | 1
            hide uint8 a; hide bitfield8 { hide uint8 z; } b; | uint8 a; bitfield8 { uint8 z; } b; | 3
            uint8 a; print "a line"; print a; print all; debug_print (alias); print pinfo.*; int8 b; \
            | uint8 a; int8 b; | 5
            uint8 a; output ++; output --; chat "low"; note a; warning ("%d", a); int8 b; | uint8 a; int8 b; | 5
            uint8 a; check_eof_distance_bytes 2; check_eof_distance_bits a * 8; int8 b; | uint8 a; int8 b; | 2
            subproto(2){dissector=eth} a; | raw(2) a; | 1
            """)
    void ignoresContent(String with, String without, int count) {
        compare(codec("", "", without), codec("", "", with), count, DiagnosticLevel.INFO);
    }

    /**
     * A word that stands alone has no effect on the values.
     *
     * @param with a definition with the construct
     * @param without the same without it
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            DEBUG | ``
            struct Pair print ("%d", a) { int8 a; } | struct Pair { int8 a; }
            """)
    void ignoresDefinitions(String with, String without) {
        compare(codec("", without, "uint8 a;"), codec("", with, "uint8 a;"), 1, DiagnosticLevel.INFO);
    }

    /**
     * Compares what two descriptions give for one message.
     *
     * @param without description without the construct
     * @param with description with it
     * @param count number of diagnostics that the construct adds at load
     * @param level their level
     */
    private static void compare(WsgdCodec without, WsgdCodec with, int count, DiagnosticLevel level) {
        assertEquals(Collections.emptyList(), without.loadDiagnostics().kept());
        assertEquals(Collections.nCopies(count, level),
                with.loadDiagnostics().kept().stream().map(Diagnostic::level).toList());
        assertEquals(Message.show(without.decode(Message.bytes(MESSAGE))),
                Message.show(with.decode(Message.bytes(MESSAGE))));
    }
}
