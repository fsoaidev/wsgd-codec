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
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;

/**
 * Decodes any message with any description: nothing outside the message has an effect, and the only exception allowed
 * is the documented one (QR-REL-001, QR-SEC-001, QR-SEC-002, QR-SEC-003, FR-DEC-022).
 *
 * <p>The descriptions are made of whole definitions and statements, so that most of them load. Each message is
 * decoded twice, in the middle of two buffers whose other bytes differ. A read outside the message would give two
 * different results, or a value that the message does not hold.
 */
class DecodingFuzz {

    /** Number of guard bytes on each side of the message. */
    private static final int GUARD = 32;

    /** Values of the setting of the main type. */
    private static final String[] MAIN_TYPES = {
            "Any(kind)", "Any(kind)", "Any(size)", "Any(last)", "Any(1)", "Other(kind)", "Body", "Header", "Bits",
            "Later"
    };

    /** Other settings. */
    private static final String[] SETTINGS = {
            "", "", "MSG_TOTAL_LENGTH size\n", "MSG_TOTAL_LENGTH size + 4\n", "MSG_TOTAL_LENGTH size - kind\n",
            "MSG_TOTAL_LENGTH size + 9223372036854775807\n", "MSG_TOTAL_LENGTH last\n", "MSG_HEADER_LENGTH 3\n",
            "MSG_TOTAL_LENGTH 5\n"
    };

    /** Definitions that the statements use. Each structure can hold the next ones, or itself. */
    private static final String DEFINITIONS = """
            const uint8 Limits::one = 1;
            enum8 Kind { none 0 one 1 two 2 minus -1 }
            enum16 Wide expand Kind { many 0x100 }
            enum3 Small { off 0 on 5 }
            struct Empty { }
            struct Point { int8 x; int8 y; }
            struct Node { Kind kind; Node next; }
            bitfield16 Bits { uint4{q=2:max=6} a; Small b; bool1 c; uint2 ""; uint5{ns=31} d; }
            alias Two uint16{q=2:ns=0xffff};
            alias Three Two{o=0.5}{min=1:max=9};
            struct Double { Empty a; Empty b; }
            struct Four { Double a; Double b; }
            """;

    /** Types of fields. */
    private static final String[] TYPES = {
            "uint8", "int8", "schar", "uchar", "char", "bool8", "bool1", "bool16", "bool32", "uint1", "uint3", "int5",
            "uint7", "uint12", "int16", "uint16", "uint24", "uint32", "uint40", "int48", "int64", "float32", "float64",
            "string", "string_nl", "string(3)", "string_nl(4)", "string(0)", "raw(2)", "raw(0)", "raw(70000)",
            "raw(9223372036854775807)", "string(9223372036854775807)", "spare", "padding_bits", "Kind", "Wide",
            "Small", "Point", "Node", "Empty", "Bits", "Two", "Three", "Four", "uint8{ns=1}", "int8{q=0.5:o=-4}",
            "int64{q=9223372036854775807}", "uint8{min=1:max=2}{min=9}", "float32{ns=0:max=1}",
            "uint16{byte_order=little_endian}", "Point{byte_order=little_endian}", "uint12{byte_order=big_endian}",
            "subproto(1)", "struct { uint8 z; }", "bitfield8 { uint5 h; }", "bitfield32 { uint32 h; }",
            "uint8{tei=this}", "raw(*)", "Other(kind)"
    };

    /** Dimensions of fields. */
    private static final String[] DIMENSIONS = {
            "", "", "", "", "", "", "[0]", "[1]", "[2]", "[2][3]", "[70000]", "[9223372036854775807]", "[*]", "[kind]"
    };

    /** Names of fields. */
    private static final String[] NAMES = {"a", "b", "x", "kind", "\"\""};

    /** Statements that are not fields. */
    private static final String[] COMMANDS = {
            "byte_order little_endian;", "byte_order big_endian;", "byte_order as_host;", "error \"e\";",
            "fatal \"f\";", "var uint8 v = 1;", "if (1) { uint8 a; }", "move_position_bytes 1;", "Header header;"
    };

    /** Values of the cases of a switch. */
    private static final String[] CASES = {
            "case 0 :", "case 1 :", "case 0x80 :", "case -1 :", "case Kind::two :", "case Wide::many :",
            "case Limits::one :", "case \"a\" :", "default :"
    };

    /** Limits low enough to be reached often. */
    private static final CodecOptions OPTIONS = CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, 20_000)
            .withLimit(Limit.LOOP_ITERATIONS, 5_000).withLimit(Limit.MAP_ENTRIES, 2_000)
            .withLimit(Limit.KEPT_DIAGNOSTICS, 50);

    /**
     * Decodes a message.
     *
     * @param data bytes chosen by the fuzzer
     */
    @FuzzTest(maxDuration = "1h")
    void decodes(FuzzedDataProvider data) {
        CodecOptions options = data.consumeInt(0, 15) == 0 ? CodecOptions.defaults() : OPTIONS;
        MessageDirection direction = data.pickValue(MessageDirection.values());
        // Without data left, a choice gives its lowest value. Short inputs must give long messages, completed with
        // zeros: otherwise most of them would end in the header.
        int size = 64 - data.consumeInt(0, 64);
        byte[] message = Arrays.copyOf(data.consumeBytes(size), size);
        String text = description(data);
        WsgdCodec codec;
        try {
            codec = WsgdCodec.load(_ -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), "a.wsgd",
                    options);
        } catch (DescriptionException _) {
            // Some pieces do not suit each other. The loading has its own fuzzing.
            return;
        }
        String first = decode(codec, message, direction, (byte) 0, false);
        String second = decode(codec, message, direction, (byte) 0xFF, true);
        if (!first.equals(second)) {
            throw new AssertionError("bytes outside the message have an effect: " + first + " / " + second);
        }
    }

    /**
     * Decodes a message placed between guard bytes, and checks the contract of the buffer.
     *
     * @param codec the codec
     * @param message the message
     * @param direction side that sent the message
     * @param guard value of the guard bytes
     * @param isDirect true for a buffer outside the heap
     * @return what the operation gives, as a text
     */
    private static String decode(
            WsgdCodec codec, byte[] message, MessageDirection direction, byte guard, boolean isDirect) {
        byte[] content = new byte[message.length + 2 * GUARD];
        Arrays.fill(content, guard);
        System.arraycopy(message, 0, content, GUARD, message.length);
        ByteBuffer buffer = isDirect ? ByteBuffer.allocateDirect(content.length) : ByteBuffer.allocate(content.length);
        int end = GUARD + message.length;
        buffer.put(content).limit(end).position(GUARD);
        StringBuilder shown = new StringBuilder();
        try {
            DecodeResult result = codec.decode(buffer, direction);
            for (Map.Entry<String, Object> one : result.values().entrySet()) {
                Object value = one.getValue();
                shown.append(one.getKey()).append('=')
                        .append(value instanceof byte[] bytes ? Arrays.toString(bytes) : value).append(',');
            }
            shown.append(result.diagnostics()).append(buffer.position());
            check(buffer.position() >= GUARD && buffer.position() <= end, "the position leaves the message");
        } catch (DecodeException e) {
            shown.append(e.code()).append(e.getMessage()).append(e.key()).append(e.bitOffset()).append(e.location())
                    .append(e.diagnostics());
            check(buffer.position() == GUARD, "a failure moves the position");
            check(e.getMessage().chars().noneMatch(Character::isISOControl), "control character in a message");
            check(e.bitOffset().orElse(0) <= (long) message.length * Byte.SIZE, "the offset leaves the message");
        }
        check(buffer.limit() == end, "the limit changes");
        byte[] after = new byte[content.length];
        buffer.clear().get(after);
        check(Arrays.equals(content, after), "the content changes");
        return shown.toString();
    }

    /**
     * Fails if a rule is broken.
     *
     * @param isTrue the rule
     * @param text what is wrong otherwise
     */
    private static void check(boolean isTrue, String text) {
        if (!isTrue) {
            throw new AssertionError(text);
        }
    }

    /**
     * Makes a description.
     *
     * @param data bytes chosen by the fuzzer
     * @return the text of a protocol file
     */
    private static String description(FuzzedDataProvider data) {
        StringBuilder text = new StringBuilder("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\n");
        if (data.consumeInt(0, 7) == 0) {
            text.append("MSG_FROM_MAIN_TYPE ").append(data.pickValue(MAIN_TYPES))
                    .append("\nMSG_TO_MAIN_TYPE ").append(data.pickValue(MAIN_TYPES)).append('\n');
        } else {
            text.append("MSG_MAIN_TYPE ").append(data.pickValue(MAIN_TYPES)).append('\n');
        }
        text.append(data.pickValue(SETTINGS)).append("PROTO_TYPE_DEFINITIONS\n").append(DEFINITIONS)
                .append("struct Header { ").append(data.pickValue(new String[] {"", "byte_order little_endian; "}))
                .append(data.pickValue(new String[] {"uint8", "int8", "Kind", "Wide", "char", "bool8", "uint8{q=2}"}))
                .append(" kind; ")
                .append(data.pickValue(new String[] {"uint8", "int16", "uint8{q=0.5}", "int64", "uint8{ns=3:q=2}"}))
                .append(" size; ")
                .append(data.pickValue(new String[] {"string", "raw(1)", "float32", "uint4", "spare", "uint8[2]"}))
                .append(" last; }\nswitch Other { ");
        cases(data, text);
        text.append("}\nswitch_expr Later { case (kind == 1) : uint8 a; }\nstruct Body { ");
        statements(data, text);
        text.append("}\nswitch Any { ");
        cases(data, text);
        return text.append("}\n").toString();
    }

    /**
     * Adds the cases of a switch.
     *
     * @param data bytes chosen by the fuzzer
     * @param text receives them
     */
    private static void cases(FuzzedDataProvider data, StringBuilder text) {
        for (int count = data.consumeInt(1, 4); count > 0; count--) {
            text.append(data.pickValue(CASES)).append(' ');
            statements(data, text);
        }
    }

    /**
     * Adds statements.
     *
     * @param data bytes chosen by the fuzzer
     * @param text receives them
     */
    private static void statements(FuzzedDataProvider data, StringBuilder text) {
        for (int count = 6 - data.consumeInt(0, 6); count > 0; count--) {
            if (data.consumeInt(0, 7) == 0) {
                text.append(data.pickValue(COMMANDS)).append(' ');
            } else {
                text.append(data.pickValue(TYPES)).append(data.pickValue(DIMENSIONS)).append(' ')
                        .append(data.pickValue(NAMES)).append("; ");
            }
        }
    }
}
