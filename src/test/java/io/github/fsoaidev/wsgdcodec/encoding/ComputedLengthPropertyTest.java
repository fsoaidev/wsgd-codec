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
import io.github.fsoaidev.wsgdcodec.testing.PropertyRunner;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/**
 * Encodes maps that hold no length, and finds the message from which they come (FR-ENC-005, FR-ENC-016, FR-ENC-023,
 * FR-ENC-024, ADR 0018).
 *
 * <p>The generator writes the messages itself, without the library: for each form of a size, it knows the length that
 * gives it.
 */
class ComputedLengthPropertyTest {

    /** Forms of a size that only one length can give. */
    private static final List<Form> FORMS = List.of(
            new Form("", "n%1$d", 0, 1, 0),
            new Form("", "n%1$d - 3", 0, 1, 3),
            new Form("", "200 - n%1$d", 200, -1, 0),
            new Form("", "-n%1$d + 99", 99, -1, 0),
            new Form("", "2 + n%1$d - 9", 0, 1, 7),
            new Form("", "(n%1$d - 4) * 1", 0, 1, 4),
            new Form("", "n%1$d > 1000 ? 7 : n%1$d - 1", 0, 1, 1),
            new Form("var uint16 c%1$d = n%1$d + 1; set c%1$d = c%1$d - 6;", "c%1$d", 0, 1, 5),
            new Form("var int32 c%1$d = 50 - n%1$d; var int8 d%1$d = c%1$d * 1;", "d%1$d + 2", 52, -1, 0),
            new Form("set n%1$d = n%1$d - 8;", "n%1$d", 0, 1, 8),
            new Form("", "n%1$d / 1", 0, 1, 0),
            new Form("", "n%1$d + n%1$d - n%1$d - 5", 0, 1, 5));

    /** Contents, with a place for the size, and another one for the rank. */
    private static final List<String> CONTENTS = List.of(
            "uint8[%1$s] v%2$d;", "raw(%1$s) v%2$d;", "string(%1$s) v%2$d;",
            "loop_size_bytes %1$s { uint8 v%2$d; }", "loop_size_bits (%1$s) * 8 { uint8 v%2$d; }",
            "P[%1$s] v%2$d;", "loop_size_bytes %1$s { uint8 v%2$d; if (v%2$d == 300) { break; } uint8[0] w%2$d; }");

    /**
     * Form of a size.
     *
     * @param commands commands between the length and the content
     * @param size the size, with a place for the rank
     * @param start size of a length of 0, if the length is subtracted
     * @param sign -1 if the length is subtracted, otherwise 1
     * @param added what the length has more than the size, if it is not subtracted
     */
    private record Form(String commands, String size, int start, int sign, int added) {

        /**
         * Finds the length.
         *
         * @param count the size
         * @return the length that gives it
         */
        int length(int count) {
            return sign < 0 ? start - count : count + added;
        }
    }

    /**
     * Description with a message.
     *
     * @param content content of the main type
     * @param message bytes of the message, in hexadecimal
     */
    private record Sample(String content, String message) {
    }

    /**
     * Makes a sample.
     *
     * @param random source of the choices
     * @return the sample
     */
    private static Sample sample(RandomGenerator random) {
        StringBuilder content = new StringBuilder();
        StringBuilder message = new StringBuilder();
        for (int rank = random.nextInt(1, 6); rank > 0; rank--) {
            Form form = FORMS.get(random.nextInt(FORMS.size()));
            int count = random.nextInt(5);
            content.append("uint8 n").append(rank).append("; ").append(form.commands().formatted(rank));
            message.append("%02x".formatted(form.length(count)));
            content.append(CONTENTS.get(random.nextInt(CONTENTS.size())).formatted(form.size().formatted(rank), rank));
            for (; count > 0; count--) {
                // Letters, which suit a text too.
                message.append("%02x".formatted(random.nextInt('a', 'z' + 1)));
            }
        }
        return new Sample(content.toString(), message.toString());
    }

    /** Without any length, nor any variable, a map gives the same bytes. */
    @Test
    void findsEveryLength() {
        PropertyRunner.forAll(ComputedLengthPropertyTest::sample, sample -> {
            WsgdCodec codec = Message.codec("struct P { uint8 x; } struct Body { " + sample.content() + " }");
            Map<String, Object> values = new TreeMap<>(codec.decode(Message.bytes(sample.message())).values());
            assertEquals(sample.message() + " | ", Message.encode(codec, values));
            values.keySet().removeIf(key -> !key.startsWith("v"));
            assertEquals(sample.message() + " | ", Message.encode(codec, values));
        });
    }
}
