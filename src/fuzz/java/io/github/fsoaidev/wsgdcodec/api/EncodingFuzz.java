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

import static io.github.fsoaidev.wsgdcodec.api.Descriptions.check;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Encodes any map with any description: nothing is written outside the space given, a message that is written can be
 * read, and the only exception allowed is the documented one (QR-REL-001, QR-SEC-001, QR-SEC-003, FR-ENC-011,
 * FR-ENC-014, FR-ENC-019).
 *
 * <p>The map starts from a decoded message, otherwise its keys would almost never suit. Then the fuzzer changes some
 * values and some keys. Each map is encoded twice, between guard bytes, in two buffers that hold other bytes: the
 * message must be the same, so that nothing of the buffer goes out with it.
 */
class EncodingFuzz {

    /** Number of guard bytes on each side of the space given. */
    private static final int GUARD = 32;

    /** Largest space given. */
    private static final int LARGEST_SPACE = 256;

    /** Keys that a map does not hold yet. */
    private static final String[] KEYS = {
            "", "@id", "@other",
            "a", "b", "x", "kind", "size", "last", "header.kind", "header.size", "a.x", "a.kind", "a[0]", "a[1]",
            "a[2000000000]", "a#2", "[0]", "[0]#2", "z\n\u202E"
    };

    /** Values of any type. */
    private static final Object[] VALUES = {
            0L, 1L, 2L, -1L, 5L, 127, (short) 255, (byte) -128, 65_535, 1L << 40, Long.MAX_VALUE, Long.MIN_VALUE,
            BigInteger.ONE.shiftLeft(64), BigInteger.TWO.pow(5000), 0.0, -0.0, 0.5, -2.5f, 1e300, Double.NaN,
            Double.NEGATIVE_INFINITY, Double.MIN_VALUE, true, false, "", "a", "one", "two", "many", "none", "ab\n",
            "\0", "\u20AC\uD800", "x".repeat(300), new byte[0], new byte[1], new byte[] {1, 2}, 'c', new int[1]
    };

    /**
     * Encodes a map.
     *
     * @param data bytes chosen by the fuzzer
     */
    @FuzzTest(maxDuration = "1h")
    void encodes(FuzzedDataProvider data) {
        CodecOptions options = Descriptions.options(data);
        MessageDirection direction = data.pickValue(MessageDirection.values());
        int space = LARGEST_SPACE - (data.consumeBoolean() ? data.consumeInt(0, LARGEST_SPACE) : 0);
        byte[] message = Arrays.copyOf(data.consumeBytes(64), 64);
        List<Runnable> changes = new ArrayList<>();
        Map<String, Object> values = new LinkedHashMap<>();
        for (int count = data.consumeInt(0, 4); count > 0; count--) {
            int rank = data.consumeInt(0, 40);
            String key = data.pickValue(KEYS);
            Object value = data.pickValue(VALUES);
            int kind = data.consumeInt(0, 5);
            changes.add(() -> change(values, rank, key, kind, value));
        }
        WsgdCodec codec = Descriptions.load(data, options).orElse(null);
        if (codec == null) {
            return;
        }
        try {
            values.putAll(codec.decode(ByteBuffer.wrap(message), direction).values());
        } catch (DecodeException _) {
            // The map starts empty.
        }
        changes.forEach(Runnable::run);
        String first = encode(codec, values, direction, space, (byte) 0, false);
        String second = encode(codec, values, direction, space, (byte) 0xFF, true);
        if (!first.equals(second)) {
            throw new AssertionError("the previous content of the buffer has an effect: " + first + " / " + second);
        }
    }

    /**
     * Changes a map.
     *
     * @param values the map
     * @param rank rank of the entry to change, if there is one
     * @param key a key to add otherwise
     * @param kind what to do
     * @param value a value to put
     */
    private static void change(Map<String, Object> values, int rank, String key, int kind, Object value) {
        List<String> known = List.copyOf(values.keySet());
        String chosen = kind == 0 || known.isEmpty() ? key : known.get(rank % known.size());
        if (kind == 1) {
            values.remove(chosen);
        } else {
            values.put(chosen, kind == 2 ? null : value);
        }
    }

    /**
     * Encodes a map between guard bytes, checks the contract of the buffer, then reads the message.
     *
     * @param codec the codec
     * @param values the map
     * @param direction side that sends the message
     * @param space number of bytes given
     * @param filling value of every byte before the operation
     * @param isDirect true for a buffer outside the heap
     * @return what the operation gives, as a text
     */
    private static String encode(
            WsgdCodec codec, Map<String, Object> values, MessageDirection direction, int space, byte filling,
            boolean isDirect) {
        byte[] content = new byte[space + 2 * GUARD];
        Arrays.fill(content, filling);
        ByteBuffer buffer = isDirect ? ByteBuffer.allocateDirect(content.length) : ByteBuffer.allocate(content.length);
        int end = GUARD + space;
        buffer.put(content).limit(end).position(GUARD);
        Map<String, Object> given = new LinkedHashMap<>(values);
        StringBuilder shown = new StringBuilder();
        int untouched = end;
        try {
            EncodeResult result = codec.encode(values, buffer, direction);
            untouched = GUARD + result.writtenBytes();
            check(buffer.position() == untouched && untouched <= end, "the position is wrong");
            byte[] written = new byte[result.writtenBytes()];
            buffer.get(GUARD, written);
            shown.append(Arrays.toString(written)).append(result.diagnostics());
            if (written.length > 0) {
                // A failure here goes out: a reader must understand every message that is written.
                codec.decode(ByteBuffer.wrap(written), direction);
            }
        } catch (EncodeException e) {
            shown.append(e).append(e.diagnostics());
            check(buffer.position() == GUARD, "a failure moves the position");
            check(e.toString().chars().noneMatch(Character::isISOControl), "control character in a text");
            // The places of the length and of the identifier are searched first: this can meet what the library does
            // not handle further in the message.
            boolean isBeforeWriting = e.code() == ErrorCode.UNSUPPORTED_CONSTRUCT
                    || e.code() == ErrorCode.LIMIT_EXCEEDED;
            check(isBeforeWriting || e.bitOffset().orElse(0) <= (long) space * Byte.SIZE,
                    "the offset leaves the space");
        }
        check(buffer.limit() == end, "the limit changes");
        check(values.equals(given) && List.copyOf(values.keySet()).equals(List.copyOf(given.keySet())),
                "the map changes");
        byte[] after = new byte[content.length];
        buffer.clear().get(after);
        for (int index = 0; index < after.length; index++) {
            check(after[index] == filling || index >= GUARD && index < untouched,
                    "a byte outside the message changes");
        }
        return shown.toString();
    }
}
