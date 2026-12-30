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

import io.github.fsoaidev.wsgdcodec.api.DecodeResult;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import io.github.fsoaidev.wsgdcodec.testing.PropertyRunner;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/**
 * Decodes then encodes generated messages of generated descriptions, and gets the same bytes (FR-ENC-004, FR-ENC-020,
 * FR-MAP-009).
 *
 * <p>The generator writes the messages itself, without the library: each kind of field comes with bytes that meet the
 * conditions of the construct matrix.
 */
class RoundTripPropertyTest {

    /** Definitions that the fields use. */
    private static final String TYPES = """
            enum8 Kind { one 1 two 2 }
            enum8 Signed { minus -1 one 1 }
            bitfield8 Bits { uint3 low; bool1 flag; uint4{q=0.5} high; }
            bitfield16 Wide { uint8 low; uint8{ns=255} high; }
            struct Row { uint8 x; char y; }
            """;

    /** Kinds of fields, each one followed by its bytes. They all take whole bytes. */
    private static final List<Kind> KINDS = List.of(
            new Kind("uint8 %s;", random -> any(random, 1)),
            new Kind("int16 %s;", random -> any(random, 2)),
            new Kind("uint24 %s;", random -> any(random, 3)),
            new Kind("uint48 %s;", random -> any(random, 6)),
            new Kind("int64 %s;", random -> any(random, 8)),
            new Kind("uint16{byte_order=little_endian} %s;", random -> any(random, 2)),
            new Kind("int16{q=0.1} %s;", random -> any(random, 2)),
            new Kind("uint32{q=0.1:o=-40.5} %s;", random -> any(random, 4)),
            new Kind("uint16{q=0.1:ns=65535} %s;", random -> random.nextBoolean() ? "ffff" : any(random, 2)),
            new Kind("uint8{q=-3:o=7} %s;", random -> any(random, 1)),
            new Kind("uint8{ns=0:min=1} %s;", random -> any(random, 1)),
            new Kind("float32{byte_order=big_endian} %s;",
                    random -> hex(8, Float.floatToIntBits((float) random.nextGaussian()))),
            new Kind("float64{q=2:byte_order=big_endian} %s;",
                    random -> hex(16, Double.doubleToLongBits(random.nextGaussian()))),
            new Kind("bool8 %s;", random -> hex(2, random.nextInt(2))),
            new Kind("char %s;", random -> any(random, 1)),
            new Kind("uint4 a%1$s; string %1$s; uint4 b%1$s;", random -> hex(1, random.nextInt(16))
                    + letters(random, random.nextInt(4)) + "00" + hex(1, random.nextInt(16))),
            new Kind("uint3 a%1$s; string_nl(2) %1$s; uint5 b%1$s;", _ -> "e8280c"),
            new Kind("uint4 a%1$s; uint24{byte_order=little_endian} %1$s; uint4 b%1$s;", random -> any(random, 4)),
            new Kind("string %s;", random -> letters(random, random.nextInt(6)) + "00"),
            new Kind("string_nl %s;", random -> letters(random, random.nextInt(6)) + "0a"),
            new Kind("string(4) %s;", random -> pad(letters(random, random.nextInt(5)))),
            new Kind("raw(3) %s;", random -> any(random, 3)),
            new Kind("spare %s;", _ -> "00"),
            new Kind("uint4 %s; padding_bits rest;", random -> hex(1, random.nextInt(16)) + "0"),
            new Kind("Kind %s;", random -> hex(2, 1 + random.nextInt(2))),
            new Kind("Signed %s;", random -> random.nextBoolean() ? "ff" : "01"),
            new Kind("Bits %s;", random -> any(random, 1)),
            new Kind("Wide %s;", random -> any(random, 2)),
            new Kind("uint8[3] %s;", random -> any(random, 3)),
            new Kind("Row[2] %s;", random -> any(random, 4)));

    /**
     * Kind of field.
     *
     * @param text its declaration, with a place for its name
     * @param bytes gives its bytes in hexadecimal
     */
    private record Kind(String text, Function<RandomGenerator, String> bytes) {
    }

    /**
     * Description with a message.
     *
     * @param settings settings of the length
     * @param order byte order outside the types
     * @param change command that ends the header, or an empty text (ADR 0006)
     * @param content content after the header
     * @param message the message in hexadecimal
     */
    private record Sample(String settings, String order, String change, String content, String message) {
    }

    /**
     * Gives any bytes.
     *
     * @param random source of the bytes
     * @param size their number
     * @return the bytes in hexadecimal
     */
    private static String any(RandomGenerator random, int size) {
        byte[] bytes = new byte[size];
        random.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /**
     * Writes a number in hexadecimal.
     *
     * @param digits number of digits
     * @param value the number
     * @return the digits
     */
    private static String hex(int digits, long value) {
        return HexFormat.of().toHexDigits(value, digits);
    }

    /**
     * Gives letters that no text ends with.
     *
     * @param random source of the letters
     * @param size their number
     * @return their bytes in hexadecimal
     */
    private static String letters(RandomGenerator random, int size) {
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < size; index++) {
            text.append(hex(2, random.nextInt(' ', '~')));
        }
        return text.toString();
    }

    /**
     * Completes a field of 4 bytes.
     *
     * @param bytes its first bytes in hexadecimal
     * @return the field
     */
    private static String pad(String bytes) {
        return bytes + "0".repeat(8 - bytes.length());
    }

    /**
     * Adds fields, variables, conditions and switches. What a branch that is not taken holds is not in the message.
     *
     * @param random source of the choices
     * @param content receives the statements
     * @param message receives their bytes in hexadecimal
     * @param depth number of branches that can be nested
     */
    private static void content(RandomGenerator random, StringBuilder content, StringBuilder message, int depth) {
        for (int index = random.nextInt(6); index > 0; index--) {
            int form = random.nextInt(depth > 0 ? 11 : 6);
            // The length of the text makes the name unique.
            String name = "c" + content.length() + "_" + depth;
            int control = random.nextInt(4);
            StringBuilder unused = new StringBuilder();
            switch (form) {
                case 5 -> {
                    content.append("uint8 %1$s; var int16 v%1$s = %1$s * 300 - 5; set v%1$s = v%1$s / 2; "
                            .formatted(name));
                    message.append(hex(2, control));
                }
                case 6 -> {
                    content.append("uint8 %1$s; var uint8 v%1$s = %1$s %% 2; if (v%1$s) { ".formatted(name));
                    message.append(hex(2, control));
                    content(random, content, control % 2 == 1 ? message : unused, depth - 1);
                    content.append("} else { ");
                    content(random, content, control % 2 == 0 ? message : unused, depth - 1);
                    content.append("} ");
                }
                case 7 -> {
                    content.append("uint8 %1$s; switch (%1$s) { case 1 : ".formatted(name));
                    message.append(hex(2, control));
                    content(random, content, control == 1 ? message : unused, depth - 1);
                    content.append("case 2 : ");
                    content(random, content, control == 2 ? message : unused, depth - 1);
                    content.append("default : ");
                    content(random, content, control == 0 || control == 3 ? message : unused, depth - 1);
                    content.append("} ");
                }
                case 8 -> {
                    content.append("uint8 %1$s; switch_expr { case (%1$s >= 2) : ".formatted(name));
                    message.append(hex(2, control));
                    content(random, content, control >= 2 ? message : unused, depth - 1);
                    content.append("default : ");
                    content(random, content, control < 2 ? message : unused, depth - 1);
                    content.append("} ");
                }
                case 9 -> {
                    content.append("uint8 %1$s; var uint8 v%1$s = 0; while (v%1$s < %1$s) { set v%1$s = v%1$s + 1; "
                            .formatted(name));
                    message.append(hex(2, control));
                    repeated(random, content, message, control);
                }
                case 10 -> {
                    // Its last field ends the loop, whose size is given first.
                    StringBuilder bytes = new StringBuilder();
                    content.append("uint8 %1$s; %2$s ".formatted(name, random.nextBoolean()
                            ? "loop_size_bytes " + name + " {" : "loop_size_bits " + name + " * 8 {"));
                    repeated(random, content, bytes, control);
                    message.append(hex(2, bytes.length() / 2)).append(bytes);
                }
                default -> {
                    Kind kind = KINDS.get(random.nextInt(KINDS.size()));
                    content.append(kind.text().formatted("f" + random.nextInt(4))).append(' ');
                    message.append(kind.bytes().apply(random));
                }
            }
        }
    }

    /**
     * Adds the content of a loop: fields whose size is not always the same, and a condition that can skip the last one.
     *
     * @param random source of the choices
     * @param content receives the statements, and the end of the loop
     * @param message receives the bytes of the iterations in hexadecimal
     * @param count number of iterations
     */
    private static void repeated(RandomGenerator random, StringBuilder content, StringBuilder message, int count) {
        Kind first = KINDS.get(random.nextInt(KINDS.size()));
        Kind last = KINDS.get(random.nextInt(KINDS.size()));
        String control = "k" + content.length();
        content.append(first.text().formatted("f" + random.nextInt(4)))
                .append(" uint8 %1$s; if (%1$s > 1) { continue; } ".formatted(control))
                .append(last.text().formatted("f" + random.nextInt(4))).append(" } ");
        for (int index = 0; index < count; index++) {
            int value = random.nextInt(4);
            message.append(first.bytes().apply(random)).append(hex(2, value));
            if (value < 2) {
                message.append(last.bytes().apply(random));
            }
        }
    }

    /**
     * Builds a description, and a message that suits it. The name of a field can come back.
     *
     * @param random source of the choices
     * @return the sample
     */
    private static Sample sample(RandomGenerator random) {
        StringBuilder content = new StringBuilder();
        StringBuilder message = new StringBuilder();
        content(random, content, message, 2);
        boolean isLittle = random.nextBoolean();
        int added = random.nextInt(-4, 3);
        int size = 3 + message.length() / 2 - added;
        String field = hex(4, isLittle ? Short.reverseBytes((short) size) & 0xffff : size);
        return new Sample("MSG_TOTAL_LENGTH size " + (added < 0 ? "- " + -added : "+ " + added),
                isLittle ? "little_endian" : "big_endian",
                List.of("", "byte_order little_endian; ", "byte_order big_endian; ").get(random.nextInt(3)),
                content.toString(), any(random, 1) + field + message);
    }

    /** The bytes come back, whether the map holds the length and the field of the identifier or not. */
    @Test
    void givesTheSameBytes() {
        PropertyRunner.forAll(RoundTripPropertyTest::sample, sample -> {
            WsgdCodec codec = Message.load("MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\n" + sample.settings()
                    + "\nMSG_MAIN_TYPE Any(kind)\nPROTO_TYPE_DEFINITIONS byte_order " + sample.order() + ";\n" + TYPES
                    + "struct Header { uint8 kind; uint16 size; " + sample.change()
                    + "} switch Any { default : Header header; "
                    + sample.content() + "}", CodecOptions.defaults());
            DecodeResult decoded = codec.decode(Message.bytes(sample.message()));
            assertEquals("", Message.show(decoded.diagnostics()));
            assertEquals(sample.message() + " | ", Message.encode(codec, decoded.values()));
            Map<String, Object> values = new HashMap<>(decoded.values());
            values.remove("header.size");
            values.remove("header.kind");
            assertEquals(sample.message() + " | ", Message.encode(codec, values));
        });
    }
}
