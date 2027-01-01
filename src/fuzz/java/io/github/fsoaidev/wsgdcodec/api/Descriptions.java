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
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Makes descriptions for the fuzzing of messages. They are made of whole definitions and statements, so that most of
 * them load.
 */
final class Descriptions {

    /** Values of the setting of the main type. */
    private static final String[] MAIN_TYPES = {
            "Any(kind)", "Any(kind)", "Any(size)", "Any(last)", "Any(1)", "Other(kind)", "Body", "Header", "Bits",
            "Later", "Any(kind + 1)", "Any(size * 2 - kind)", "Other(global.count)"
    };

    /** Other settings. */
    private static final String[] SETTINGS = {
            "", "", "MSG_TOTAL_LENGTH size\n", "MSG_TOTAL_LENGTH size + 4\n", "MSG_TOTAL_LENGTH size - kind\n",
            "MSG_TOTAL_LENGTH size + 9223372036854775807\n", "MSG_TOTAL_LENGTH last\n", "MSG_HEADER_LENGTH 3\n",
            "MSG_TOTAL_LENGTH 5\n", "GLOBAL_DATA_TYPE Shared\n", "MSG_TRAILER_LENGTH 2\n",
            "MSG_TOTAL_LENGTH (size & 15) + 4\nMSG_TRAILER_LENGTH 1\n", "MSG_TOTAL_LENGTH size * 0.5\n",
            "MSG_TOTAL_LENGTH kind > 1 ? size : 9\n"
    };

    /** Definitions that the statements use. Each structure can hold the next ones, or itself. */
    private static final String DEFINITIONS = """
            const uint8 Limits::one = 1;
            const int16 Limits::many = (Limits::one << 8) - 3 * 2 ** 2;
            const float64 Limits::half = 1.0 / 2;
            enum8 Kind { none 0 one 1 two 2 minus -1 }
            enum16 Wide expand Kind { many 0x100 }
            enum8 More expand Wide { fog - ice - }
            enum3 Small { off 0 on 5 }
            struct Empty { }
            struct Shared { var uint8 count = 1; }
            struct Point { int8 x; int8 y; }
            struct Node { Kind kind; Node next; }
            bitfield16 Bits { uint4{q=2:max=6} a; Small b; bool1 c; uint2 ""; uint5{ns=31} d; }
            alias Two uint16{q=2:ns=0xffff};
            alias Three Two{o=0.5}{min=1:max=9};
            alias Points Point[2];
            alias Pairs Two[2];
            alias Grid Three[2][2];
            alias Row uint8[size];
            alias Rest raw(*);
            alias Raised uint8{tei=this + 1};
            struct Double { Empty a; Empty b; }
            struct Four { Double a; Double b; }
            """;

    /** Types of fields. */
    private static final String[] TYPES = {
            "uint8", "int8", "schar", "uchar", "char", "bool8", "bool1", "bool16", "bool32", "uint1", "uint3", "int5",
            "uint7", "uint12", "int16", "uint16", "uint24", "uint32", "uint40", "int48", "int64", "float32", "float64",
            "string", "string_nl", "string(3)", "string_nl(4)", "string(0)", "raw(2)", "raw(0)", "raw(70000)",
            "raw(9223372036854775807)", "string(9223372036854775807)", "spare", "padding_bits", "Kind", "Wide",
            "Small", "Point", "Node", "Empty", "Bits", "Two", "Three", "Four", "uint8{ns=1}",
            "int16{ns=Limits::many:q=Limits::half}", "uint8{min=Limits::one:max=Limits::many / 7}",
            "int8{q=0.5:o=-4}", "int64{q=9223372036854775807}", "uint8{min=1:max=2}{min=9}", "float32{ns=0:max=1}",
            "uint16{byte_order=little_endian}", "Point{byte_order=little_endian}", "uint12{byte_order=big_endian}",
            "subproto(1)", "struct { uint8 z; }", "bitfield8 { uint5 h; }", "bitfield32 { uint32 h; }",
            "string{ns=\"ab\"}", "string(3){ns='a'}", "string_nl{ns=\"\"}", "bool8{ns=1:min=1}", "float32{ns=0.1}",
            "uint8{max=2}{min=9}{max=20}", "Three{min=4}", "Bits{q=2}", "raw(1){ns=1}", "uint8{ns=300}", "More", "Grid",
            "Kind{max=1}", "Wide{ns=1:min=2}", "Three{max=2}", "Points", "Pairs",
            "uint8{tei=this}", "uint8{tei=this * 2 + 1}", "int8{tef=this * 0.5}",
            "uint8{tei=this - kind}",
            "uint4{tei=this * this}", "float32{tef=this / 3}",
            "uint16{ns=3:tei=this << 2:max=90}", "Raised", "raw(*)",
            "Other(kind)", "string(size)", "string(kind - 1)", "string_nl(kind)",
            "raw(size)", "raw(kind - 2)", "subproto(size)", "insproto(*)", "Row", "Rest", "string(kind * 0.5)",
            "raw(1 << size)"
    };

    /** Types where several raw values give the same value (ADR 0034): encoding can refuse a decoded map. */
    private static final String[] AMBIGUOUS_TYPES = {
            "uint8{tei=this > 5 ? this - 5 : 0}", "uint8{tei=10 / this}", "uint8{tei=this / 2}", "uint8{tei=7}",
            "int16{tef=this > 1 ? this * 0.5 : 0.5}", "uint8{tei=this > kind}"
    };

    /** Dimensions of fields. */
    private static final String[] DIMENSIONS = {
            "", "", "", "", "", "", "[0]", "[1]", "[2]", "[2][3]", "[2][1][2]", "[70000]",
            "[9223372036854775807]", "[*]", "[kind]", "[size]", "[+]", "[2][*]", "[kind][+]", "[kind - 1]",
            "[size][kind]", "[size * 0.5]", "[1 << kind]", "[a]"
    };

    /** Names of fields. */
    private static final String[] NAMES = {"a", "b", "x", "kind", "\"\"", "if", "global"};

    /** Statements that are not fields. */
    private static final String[] COMMANDS = {
            "byte_order little_endian;", "byte_order big_endian;", "byte_order as_host;", "error \"e\";",
            "fatal \"f\";", "var uint8 v = 1;", "if (1) { uint8 a; }", "move_position_bytes 1;", "Header header;",
            "Header header;", "var uint8 w = kind * 2;", "if (kind > 1) { uint8 a; } else { int16 b; }",
            "set kind = 3;", "switch (kind) { case 1 : uint8 a; default : Point p; }", "if (size > 3) { uint8 c; }",
            "switch_expr { case (kind < 1) : uint8 b; case (kind + size == 7) : }", "Later l;", "Other(kind + 1) o;",
            "var int64 s = size - 2;", "while (kind > 0) { uint8 kind; }",
            "do { uint8 a; if (a == 3) { break; } } while (a);", "loop_size_bytes size { Point p; }",
            "loop_size_bits kind * 8 { uint8 a; if (a) { continue; } int16 b; }", "while (1) { }",
            "uint4 u; string t; uint4 v;",
            "loop_size_bytes 3 { uint8 x; loop_size_bytes x { char c; } }", "do { string q; } while (q != \"\");",
            "var Two t = kind; if (t > 2) { char d; }",
            "uint8{tei=this - 1} m; uint8[m] e;", "var uint8{tei=this + 1} y = kind; uint8[y] e;",
            "uint8{ns=2} n; var int8 m = n; set m = 1 ? n : 0; var int16 o = m;",
            "var bool8 f = kind; if (f > 1) { int8 g; }",
            "loop_size_bytes kind - 2 { uint8 a; }",
            "switch (kind) { case 1 : uint8 a; default : int8 b; case 2 : char c; }"
    };

    /** Values of the cases of a switch. */
    private static final String[] CASES = {
            "case 0 :", "case 1 :", "case 0x80 :", "case 010 :", "case -1 :", "case Kind::two :", "case Wide::many :",
            "case Limits::one :", "case Limits::many :", "case \"a\" :", "default :"
    };

    /** What decides of the byte order of the content, after the identifier. */
    private static final String[] ORDERS = {
            "", "", "byte_order little_endian; ", "if (kind > 1) { byte_order little_endian; } "
    };

    /** What precedes the identifier in the header, without moving it. */
    private static final String[] PLAIN_STARTS = {"", "byte_order little_endian; "};

    /** What precedes the identifier in the header. */
    private static final String[] HEADER_STARTS = {
            "", "", "byte_order little_endian; ", "uint8 pre; if (pre > 1) { uint8 pad; } ",
            "uint8 pre; loop_size_bytes pre { uint8 pad; } "
    };

    /** Limits low enough to be reached often. */
    private static final CodecOptions OPTIONS = CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, 20_000)
            .withLimit(Limit.LOOP_ITERATIONS, 5_000).withLimit(Limit.MAP_ENTRIES, 2_000)
            .withLimit(Limit.KEPT_DIAGNOSTICS, 50);

    /** Not used: this class has only static methods. */
    private Descriptions() {
    }

    /**
     * Chooses the options.
     *
     * @param data bytes chosen by the fuzzer
     * @return low limits most of the time, otherwise the default ones
     */
    static CodecOptions options(FuzzedDataProvider data) {
        return data.consumeInt(0, 15) == 0 ? CodecOptions.defaults() : OPTIONS;
    }

    /**
     * Loads a new description.
     *
     * @param data bytes chosen by the fuzzer
     * @param options the options
     * @return the codec, or empty if some pieces do not suit each other: the loading has its own fuzzing
     */
    static Optional<WsgdCodec> load(FuzzedDataProvider data, CodecOptions options) {
        return load(data, options, HEADER_STARTS);
    }

    /**
     * Loads a new description, whose identifier is in the first two bytes.
     *
     * @param data bytes chosen by the fuzzer
     * @param options the options
     * @return the codec, or empty if some pieces do not suit each other
     */
    static Optional<WsgdCodec> loadPlain(FuzzedDataProvider data, CodecOptions options) {
        return load(data, options, PLAIN_STARTS);
    }

    /**
     * Loads a new description.
     *
     * @param data bytes chosen by the fuzzer
     * @param options the options
     * @param starts what can precede the fields of the header
     * @return the codec, or empty if some pieces do not suit each other
     */
    private static Optional<WsgdCodec> load(FuzzedDataProvider data, CodecOptions options, String[] starts) {
        String text = description(data, starts);
        try {
            return Optional.of(WsgdCodec.load(
                    _ -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), "a.wsgd", options));
        } catch (DescriptionException _) {
            return Optional.empty();
        }
    }

    /**
     * Fails if a rule is broken.
     *
     * @param isTrue the rule
     * @param text what is wrong otherwise
     */
    static void check(boolean isTrue, String text) {
        if (!isTrue) {
            throw new AssertionError(text);
        }
    }

    /**
     * Makes a description.
     *
     * @param data bytes chosen by the fuzzer
     * @param starts what can precede the fields of the header
     * @return the text of a protocol file
     */
    private static String description(FuzzedDataProvider data, String[] starts) {
        boolean isPlain = starts == PLAIN_STARTS;
        StringBuilder text = new StringBuilder("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\n");
        if (data.consumeInt(0, 7) == 0) {
            text.append("MSG_FROM_MAIN_TYPE ").append(data.pickValue(MAIN_TYPES))
                    .append("\nMSG_TO_MAIN_TYPE ").append(data.pickValue(MAIN_TYPES)).append('\n');
        } else {
            text.append("MSG_MAIN_TYPE ").append(data.pickValue(MAIN_TYPES)).append('\n');
        }
        text.append(data.pickValue(SETTINGS)).append("PROTO_TYPE_DEFINITIONS\n").append(DEFINITIONS)
                .append("struct Header { ").append(data.pickValue(starts))
                .append(data.pickValue(new String[] {"uint8", "int8", "Kind", "Wide", "char", "bool8", "uint8{q=2}",
                    "uint8{tei=this - 1}"}))
                .append(" kind; ")
                .append(data.pickValue(ORDERS))
                .append(data.pickValue(new String[] {"uint8", "int16", "uint8{q=0.5}", "int64", "uint8{ns=3:q=2}",
                    "uint8{tei=this + 1}"}))
                .append(" size; ")
                .append(data.pickValue(new String[] {"string", "raw(1)", "float32", "uint4", "spare", "uint8[2]"}))
                .append(" last; }\nswitch Other { ");
        cases(data, text, isPlain);
        text.append("}\nswitch_expr Later { case (kind == 1) : uint8 a; }\nstruct Body { ");
        statements(data, text, isPlain);
        text.append("}\nswitch Any { ");
        cases(data, text, isPlain);
        return text.append("}\n").toString();
    }

    /**
     * Adds the cases of a switch.
     *
     * @param data bytes chosen by the fuzzer
     * @param text receives them
     * @param isPlain true if the values must make a round trip
     */
    private static void cases(FuzzedDataProvider data, StringBuilder text, boolean isPlain) {
        for (int count = data.consumeInt(1, 4); count > 0; count--) {
            text.append(data.pickValue(CASES)).append(' ');
            statements(data, text, isPlain);
        }
    }

    /**
     * Adds statements.
     *
     * @param data bytes chosen by the fuzzer
     * @param text receives them
     * @param isPlain true if the values must make a round trip
     */
    private static void statements(FuzzedDataProvider data, StringBuilder text, boolean isPlain) {
        for (int count = 6 - data.consumeInt(0, 6); count > 0; count--) {
            if (data.consumeInt(0, 7) == 0) {
                text.append(data.pickValue(COMMANDS)).append(' ');
            } else {
                text.append(data.pickValue(!isPlain && data.consumeInt(0, 15) == 0 ? AMBIGUOUS_TYPES : TYPES))
                        .append(data.pickValue(DIMENSIONS)).append(' ')
                        .append(data.pickValue(NAMES)).append("; ");
            }
        }
    }
}
