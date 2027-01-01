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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.DecodeException;
import io.github.fsoaidev.wsgdcodec.api.DecodeResult;
import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Cost of the messages that hold many fields (QR-PER-001).
 */
class LargeMessageTest {

    /** Number of fields of the small message. */
    private static final int FEW = 1_000;

    /** Ways in which a map without enough lengths can be refused. */
    private static final Set<ErrorCode> REFUSALS =
            Set.of(ErrorCode.LENGTH_REQUIRED, ErrorCode.LENGTH_INCONSISTENT, ErrorCode.LIMIT_EXCEEDED);

    /** Number of times that the large message holds them. */
    private static final int TIMES = 100;

    /**
     * A message of 100,000 fields takes 100 times the steps of a message of 1,000, and goes both ways. The time is
     * only compared with that of a hidden loop over all the fields for each field, which would take 10,000 times
     * longer: a finer bound would depend on the memory and the load of the machine.
     *
     * @param content content of the main type, with a place for the number of its fields of one byte
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "uint8[%d] v;",
        "loop_size_bytes %d { uint8 v; }",
        "var uint32 i = 0; while (i < %d) { uint8 v; if (v > 50) { set i = i + 1; } else { set i = 1 + i; } }"
    })
    void growsInProportion(String content) {
        long steps = stepsNeeded(content.formatted(FEW));
        CodecOptions options = CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, steps * TIMES);
        WsgdCodec small = codec(content.formatted(FEW), CodecOptions.defaults());
        WsgdCodec large = codec(content.formatted(FEW * TIMES), options);
        byte[] few = message(FEW);
        byte[] many = message(FEW * TIMES);
        goBothWays(large, many);
        long shortest = Long.MAX_VALUE;
        for (int round = 0; round < 20; round++) {
            shortest = Math.min(shortest, time(small, few));
        }
        long longest = Math.min(time(large, many), time(large, many));
        assertTrue(longest / shortest < 10L * TIMES, () -> "the large message takes much more than its share");
    }

    /**
     * A message of 100,000 elements takes 100 times the steps of a message of 1,000 elements, when their number is
     * calculated or when they go up to the end.
     *
     * @param content content of the main type, with a place for the number of elements
     */
    @ParameterizedTest
    @ValueSource(strings = {"var uint32 n = %d; uint8[n] v;", "uint8[*] v; var uint32 n = %d;",
        "string(1)[+] v; var uint32 n = %d;", "var uint32 n = %d; string(1 - 0 * n)[n] v;"})
    void readsSizesInProportion(String content) {
        CodecOptions options = CodecOptions.defaults()
                .withLimit(Limit.EVALUATION_STEPS, stepsNeeded(content.formatted(FEW)) * TIMES);
        WsgdCodec large = codec(content.formatted(FEW * TIMES), options);
        assertEquals(FEW * TIMES + 1, large.decode(ByteBuffer.wrap(message(FEW * TIMES))).values().size());
    }

    /**
     * The lengths are found in proportion to the message: 100,000 elements of one array, or 100,000 arrays with their
     * own length (QR-PER-001, TH-31). The map holds no length.
     *
     * @param content content of the main type
     * @param key key of an element, with a place for its rank
     * @param bytes number of bytes of the message for each element
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint32 n; uint8[n] v;                                             | v[%d]    | 1
            uint32 n; loop_size_bytes n { uint8 v; }                          | v[%d]    | 1
            uint32 n; loop_size_bytes n { uint8 m; uint8[m] v; }              | v[%d][0] | 2
            uint32 n; loop_size_bytes n { uint8 m; string(m) v; }             | v[%d]    | 2
            uint32 n; loop_size_bytes n { uint8 m; loop_size_bytes m { uint8 v; } } | v[%d][0] | 2
            uint32 n; loop_size_bytes n { uint8 m; var uint8 c = m; uint8[c] v; if (m > 0) { uint8 w; } } | v[%d][0] | 3
            """)
    void findsLengthsInProportion(String content, String key, int bytes) {
        long few = encodedIn(content, key, FEW, bytes);
        long many = encodedIn(content, key, FEW * TIMES, bytes);
        assertTrue(many / few < 10L * TIMES, () -> "the large message takes much more than its share");
    }

    /**
     * Encodes a message twenty times if it is small, otherwise twice.
     *
     * @param content content of the main type
     * @param key key of an element, with a place for its rank
     * @param count number of elements
     * @param bytes number of bytes of the message for each element
     * @return the shortest time in nanoseconds
     */
    private static long encodedIn(String content, String key, int count, int bytes) {
        Map<String, Object> values = new HashMap<>();
        for (int rank = 0; rank < count; rank++) {
            values.put(key.formatted(rank), content.contains("string") ? "a" : (Object) 1);
        }
        WsgdCodec codec = codec(content, CodecOptions.defaults());
        ByteBuffer buffer = ByteBuffer.allocate(4 + count * bytes);
        long shortest = Long.MAX_VALUE;
        for (int round = count == FEW ? 20 : 2; round > 0; round--) {
            long start = System.nanoTime();
            codec.encode(values, buffer.clear());
            shortest = Math.min(shortest, System.nanoTime() - start);
            assertEquals(0, buffer.remaining());
        }
        assertEquals(count, codec.decode(buffer.flip()).values().keySet().stream()
                .filter(one -> one.startsWith("v")).count());
        return Math.max(1, shortest);
    }

    /**
     * A crafted map that makes the search of the lengths expensive meets a limit, or costs no more than its message
     * (TH-31, QR-SEC-002).
     *
     * @param content content of the main type
     * @param key key of an element, with a place for its rank
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            uint32 n; uint32 i; while (i < 30000) { uint8[n / 1000] v; set i = i + 1; }               | v[%d][0]
            uint32 n; uint32 m; uint32 i; while (i < 30000) { uint8[n * m] v; set i = i + 1; }        | v[%d][0]
            uint32 n; uint32 m; uint32 i; while (i < 30000) { uint8[n * m] v; set i = i + 1; } uint8[n] w; | v[%d][0]
            uint32 n; loop_size_bytes n { uint32 m; uint8[m * n] v; uint8 x; }                       | x[%d]
            uint32 n; uint32 i; while (i < 30000) { uint8[n] v; set n = n + 0; set i = i + 1; }       | v[%d][0]
            uint32 n; uint32 i; while (i < 30000) { string(n) t; set n = n + n - n; set i = i + 1; }  | t[%d]
            """)
    void boundsTheSearch(String content, String key) {
        Map<String, Object> values = new HashMap<>();
        for (int rank = 0; rank < 30_000; rank++) {
            values.put(key.formatted(rank), content.contains("string") ? "a" : (Object) 1);
        }
        long start = System.nanoTime();
        WsgdCodec codec = codec(content, CodecOptions.defaults());
        try {
            codec.encode(values, ByteBuffer.allocate(1_000_000));
        } catch (EncodeException e) {
            assertTrue(REFUSALS.contains(e.code()), e::toString);
        }
        // Far above the time needed, and far below the one of a search through all the measures for each of them.
        assertTrue(System.nanoTime() - start < 15_000_000_000L, "the search takes too long");
    }

    /**
     * Finds the smallest limit with which the message is decoded.
     *
     * @param content content of the main type
     * @return the number of steps
     */
    private static long stepsNeeded(String content) {
        long low = 0;
        long high = 100L * FEW;
        while (high - low > 1) {
            long middle = (low + high) / 2;
            WsgdCodec codec = codec(content, CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, middle));
            try {
                codec.decode(ByteBuffer.wrap(message(FEW)));
                high = middle;
            } catch (DecodeException e) {
                assertEquals(Limit.EVALUATION_STEPS, e.limit().orElseThrow());
                low = middle;
            }
        }
        WsgdCodec refused = codec(content, CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, low));
        assertThrows(DecodeException.class, () -> refused.decode(ByteBuffer.wrap(message(FEW))));
        return high;
    }

    /**
     * Loads a description.
     *
     * @param content content of the main type
     * @param options the options
     * @return the codec
     */
    private static WsgdCodec codec(String content, CodecOptions options) {
        return Message.codec("struct Body { " + content + " }", options);
    }

    /**
     * Makes a message.
     *
     * @param size its number of bytes
     * @return the message
     */
    private static byte[] message(int size) {
        byte[] bytes = new byte[size];
        for (int i = 0; i < size; i++) {
            bytes[i] = (byte) (i % 100);
        }
        return bytes;
    }

    /**
     * Decodes a message, and encodes its values.
     *
     * @param codec the codec
     * @param message the message
     */
    private static void goBothWays(WsgdCodec codec, byte[] message) {
        DecodeResult result = codec.decode(ByteBuffer.wrap(message));
        ByteBuffer again = ByteBuffer.allocate(message.length);
        codec.encode(result.values(), again);
        assertArrayEquals(message, again.array());
    }

    /**
     * Measures both directions.
     *
     * @param codec the codec
     * @param message the message
     * @return the time in nanoseconds
     */
    private static long time(WsgdCodec codec, byte[] message) {
        long start = System.nanoTime();
        goBothWays(codec, message);
        return Math.max(1, System.nanoTime() - start);
    }
}
