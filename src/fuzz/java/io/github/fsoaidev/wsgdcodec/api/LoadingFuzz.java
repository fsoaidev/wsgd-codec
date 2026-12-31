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
package io.github.fsoaidev.wsgdcodec.api;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.spi.DescriptionSource;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Loads a protocol file and a format file: the only exception allowed is the documented one (QR-REL-001).
 *
 * <p>The files are made of pieces of the language, mixed with any text. Letters alone would almost never pass
 * the parser, and the checks behind it would not be tested. The pieces share a few names, so that definitions
 * and uses often meet.
 */
class LoadingFuzz {

    /** Settings that go with {@link #DEFINITIONS}. */
    private static final String SETTINGS = """
            MSG_HEADER_TYPE H
            MSG_ID_FIELD_NAME k
            MSG_MAIN_TYPE M
            """;

    /** Definitions that complete the settings. */
    private static final String DEFINITIONS = "struct H { uint8 k; } struct M { H h; }\n";

    /** Pieces of a format file. */
    private static final String[] FORMAT_PIECES = {
            "A", "B", "H", "k", "a", "nil", "this", "global.a", "pinfo.a", "A::a", "system::os", "shark::a",
            "string::npos", "1", "0", "-1", "255", "0x", "9223372036854775807", "1e999", ".5", "\"a\"", "\"\"",
            "*", "+", "-", "**", "<<", "==", "!", "~", "&&", "?", ":", "=", ",", ".", "::", "(", ")", "[", "]",
            "{", "}", ";", "\"", "#", "\n", "uint8", "int64", "uint12", "float32", "bool1", "string", "raw",
            "spare", "padding_bits", "any", "frame", "void", "{ns=1}", "{q=0}", "{q=2:o=1}", "{min=1:max=2}",
            "{tei=this}", "{d=hex}", "{byte_order=little_endian}", "{byte_order=as_host}", "{decoder=A}",
            "{decoder=nil}", "(k)", "(*)", "[k]", "[*]", "[+]", "struct A {", "struct B {", "struct {",
            "struct A;", "bitfield8 A {", "bitfield8 {", "bitfield16 B;", "enum8 A {", "enum8 B as A;",
            "enum4 A as H;", "enum8 B expand A {", "enum8 A;", "a -", "b 1", "switch A {", "switch(k) {",
            "switch_expr B {", "switch_expr {", "switch A;", "case 1 :", "case \"a\" :", "case A::a :",
            "case (k) :", "default :", "alias A B;", "alias B uint8", "alias A", "const uint8 A::a = 1;",
            "const uint8 A::b =", "function void A (in uint8 a) {", "function uint8 B (out any a = 1) {",
            "return;", "return", "call A(1);", "A(1)", "string.length(", "uint8 a;", "A a;", "B b;", "H h;",
            "hide", "var uint8 a = 1;", "var A a =", "set a =", "if (k) {", "} else {", "} else if (k) {",
            "while (k) {", "do {", "} while (k);", "loop_size_bytes k {", "loop_size_bits 1 {", "break;",
            "continue;", "decoder A;", "decoder decoder_aes;", "save_position a;", "goto_position a;",
            "move_position_bits 1;", "check_eof_distance_bytes 1;", "byte_order little_endian;",
            "byte_order as_host;", "print \"a\";", "error \"a\";", "output ++;", "DEBUG", "getenv(\"a\")",
            "include a.fdesc;", "include b;", "include ..\\b;", "include a\\..\\..\\b;", "include \\\\b\\c;",
            "include C:\\b;", "print struct;", "print switch;", "1st 1", "0x1", "1e5", "case 1st :", "case A::1st :",
            "A::1st", "alias B A;", "alias A[2]", "bool8 a;", "\"a\n b\"", "global.a.b"
    };

    /** Pieces of a protocol file. */
    private static final String[] PROTOCOL_PIECES = {
            "PROTONAME a\n", "PROTOABBREV a\n", "MSG_HEADER_TYPE H\n", "MSG_HEADER_TYPE A\n",
            "MSG_ID_FIELD_NAME k\n", "MSG_ID_FIELD_NAME a\n", "MSG_MAIN_TYPE M\n", "MSG_MAIN_TYPE A(k)\n",
            "MSG_FROM_MAIN_TYPE A(k)\n", "MSG_TO_MAIN_TYPE B\n", "MSG_TOTAL_LENGTH k + 1\n",
            "MSG_TOTAL_LENGTH global.a\n", "MSG_HEADER_LENGTH 1\n", "MSG_TRAILER_LENGTH 1\n",
            "GLOBAL_DATA_TYPE A\n", "GLOBAL_DATA_TYPE B\n", "MANAGE_WIRESHARK_PINFO yes\n", "SUBFIELD a uint8\n",
            "STATISTICS \"a\" [ \"b\" k ]\n", "PARENT_SUBFIELD a\n", "PROTO_TYPE_DEFINITIONS\n",
            "include a.fdesc;\n", "DEBUG\n", "#", "\"", "\n"
    };

    /**
     * Loads a protocol file and a format file.
     *
     * @param data bytes chosen by the fuzzer
     */
    @FuzzTest(maxDuration = "1h")
    void loads(FuzzedDataProvider data) {
        String protocol = SETTINGS + "PROTO_TYPE_DEFINITIONS\ninclude a.fdesc;";
        if (data.consumeInt(0, 7) == 0) {
            protocol = (data.consumeBoolean() ? SETTINGS : "") + text(data, PROTOCOL_PIECES, 20);
        }
        String format = (data.consumeInt(0, 63) == 0 ? aliases(data) : DEFINITIONS)
                + text(data, FORMAT_PIECES, Integer.MAX_VALUE);
        try {
            WsgdCodec.load(source(protocol, format), "a.wsgd", CodecOptions.defaults()).protocol();
        } catch (DescriptionException e) {
            // Documented: the text is wrong. Its message must stay on one line (QR-SEC-008).
            if (e.getMessage().chars().anyMatch(Character::isISOControl)) {
                throw new AssertionError("control character in a message", e);
            }
        }
    }

    /**
     * Writes a long chain of aliases, that the main type uses (TH-01, CWE-674).
     *
     * @param data bytes chosen by the fuzzer
     * @return the definitions that complete the settings
     */
    private static String aliases(FuzzedDataProvider data) {
        int count = data.consumeInt(1, 10_000);
        boolean isReversed = data.consumeBoolean();
        String end = data.pickValue(new String[] {"H", "uint8", "H[2]", "Q" + (count - 1), "Nowhere"});
        StringBuilder text = new StringBuilder(isReversed ? "" : "struct H { uint8 k; }\n");
        for (int line = 0; line < count; line++) {
            int rank = isReversed ? count - 1 - line : line;
            text.append("alias Q").append(rank).append(' ').append(rank == 0 ? end : "Q" + (rank - 1)).append(";\n");
        }
        return text + (isReversed ? "struct H { uint8 k; }\n" : "") + "struct M { H h; Q" + (count - 1) + " q; }\n";
    }

    /**
     * Makes a text.
     *
     * @param data bytes chosen by the fuzzer
     * @param pieces pieces of the language
     * @param maximum highest number of pieces
     * @return the text
     */
    private static String text(FuzzedDataProvider data, String[] pieces, int maximum) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < maximum && data.remainingBytes() > 0; i++) {
            int choice = data.consumeInt(0, pieces.length);
            text.append(choice == pieces.length ? data.consumeString(8) : pieces[choice]).append(' ');
        }
        return text.toString();
    }

    /**
     * Gives a source that holds two files.
     *
     * @param protocol text of the protocol file
     * @param format text of the format file
     * @return the source
     */
    private static DescriptionSource source(String protocol, String format) {
        return name -> switch (name) {
            case "a.wsgd" -> new ByteArrayInputStream(protocol.getBytes(StandardCharsets.UTF_8));
            case "a.fdesc" -> new ByteArrayInputStream(format.getBytes(StandardCharsets.UTF_8));
            default -> {
                // The library separates the folders with '/' only (AMB-18).
                if (name.indexOf('\\') >= 0) {
                    throw new AssertionError("a backslash reaches the source");
                }
                throw new IOException("no such file");
            }
        };
    }
}
