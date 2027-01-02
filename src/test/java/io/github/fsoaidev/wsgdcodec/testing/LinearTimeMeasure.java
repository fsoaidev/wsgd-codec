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
package io.github.fsoaidev.wsgdcodec.testing;

import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Compares the time of the library with that of the Java map that holds the fields (QR-PER-001).
 *
 * <p>The ordinary build does not run it: the result depends on the load of the machine. To run it alone on a quiet
 * machine: {@code ./mvnw test -Dtest=LinearTimeMeasure}.
 */
class LinearTimeMeasure {

    /** Numbers of fields compared. The first one is the reference. */
    private static final int[] SIZES = {1_000, 10_000, 100_000};

    /** Number of measures of each size. The first third only warms the machine up. */
    private static final int[] MEASURES = {3_000, 600, 90};

    /** Largest growth of the ratio between the library and the map. */
    private static final double LARGEST_GROWTH = 2;

    /** Receives the size of what each measure makes, so that no work is left out. */
    private long made;

    /**
     * Between 1,000 and 100,000 fields, the time of the library divided by that of the map at most doubles.
     *
     * @param name what is measured
     * @param content content of the main type
     * @param bytes number of bytes for four fields, or 1 for one byte for each field
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            array      | uint8[%d] v;                                                              | 1
            loop       | loop_size_bytes %d { uint8 v; }                                           | 1
            structures | struct { uint8 a; uint8 b; uint16 c; uint8 d; }[%d / 4] p;                | 5
            branches   | loop_size_bytes %d { uint8 v; if (v > 50) { byte_order big_endian; } }     | 1
            computed   | uint32 n; uint8[n] v;                                                     | 1
            open       | uint8[*] v;                                                               | 1
            lengths    | struct { uint8 m; uint8[m] v; }[*] p;                                     | 1
            """)
    void growsAsTheMap(String name, String content, int bytes) {
        double[][] ratios = new double[2][SIZES.length];
        for (int size = 0; size < SIZES.length; size++) {
            // Sizes of arrays are plain numbers.
            String sized = content.replace("%d / 4", Integer.toString(SIZES[size] / 4)).formatted(SIZES[size]);
            byte[] message = new byte[bytes == 1 ? SIZES[size] : SIZES[size] / 4 * bytes];
            for (int i = 0; i < message.length; i++) {
                // For the lengths, each array has one element.
                message[i] = (byte) (name.equals("lengths") ? 1 : i % 100);
            }
            if (name.equals("computed")) {
                message = ByteBuffer.allocate(Integer.BYTES + SIZES[size]).order(ByteOrder.LITTLE_ENDIAN)
                        .putInt(SIZES[size]).put(message).array();
            }
            measure(sized, message, size, ratios);
        }
        System.out.printf("%-10s  decoding %.2f  %.2f  %.2f   encoding %.2f  %.2f  %.2f%n", name,
                ratios[0][0], ratios[0][1], ratios[0][2], ratios[1][0], ratios[1][1], ratios[1][2]);
        assertTrue(made > 0);
        for (double[] direction : ratios) {
            for (int size = 1; size < SIZES.length; size++) {
                assertTrue(direction[size] <= LARGEST_GROWTH * direction[0], Arrays.toString(direction));
            }
        }
    }

    /**
     * Measures one size.
     *
     * @param content content of the main type
     * @param message the message
     * @param size rank of the size
     * @param ratios receives the ratios, for decoding then for encoding
     */
    private void measure(String content, byte[] message, int size, double[][] ratios) {
        WsgdCodec codec = Message.codec("struct Body { " + content + " }", CodecOptions.defaults()
                .withLimit(Limit.EVALUATION_STEPS, Long.MAX_VALUE));
        ByteBuffer target = ByteBuffer.allocate(message.length);
        Map<String, Object> values = codec.decode(ByteBuffer.wrap(message)).values();
        List<Map.Entry<String, Object>> entries = new ArrayList<>(values.entrySet());
        // The encoder computes them.
        Map<String, Object> given = new LinkedHashMap<>(values);
        given.keySet().removeIf(key -> key.equals("n") || key.endsWith(".m"));
        long[][] times = new long[3][MEASURES[size]];
        // One after the other, so that a slower moment touches all three.
        for (int round = 0; round < MEASURES[size]; round++) {
            times[0][round] = time(() -> codec.decode(ByteBuffer.wrap(message)).values().size());
            times[1][round] = time(() -> {
                codec.encode(given, target.clear());
                return target.position();
            });
            times[2][round] = time(() -> {
                Map<String, Object> copy = new LinkedHashMap<>();
                entries.forEach(entry -> copy.put(entry.getKey(), entry.getValue()));
                return copy.size();
            });
        }
        double map = median(times[2]);
        System.out.printf("%7d fields: decoding %.3f ms, encoding %.3f ms, map %.3f ms%n", values.size(),
                median(times[0]) / 1e6, median(times[1]) / 1e6, map / 1e6);
        ratios[0][size] = median(times[0]) / map;
        ratios[1][size] = median(times[1]) / map;
    }

    /**
     * Measures some work.
     *
     * @param work the work, which gives the size of what it makes
     * @return the time in nanoseconds
     */
    private long time(IntSupplier work) {
        long start = System.nanoTime();
        made += work.getAsInt();
        return System.nanoTime() - start;
    }

    /**
     * Finds the median, without the first third.
     *
     * @param times the measures, in their order
     * @return the median
     */
    private static double median(long[] times) {
        long[] kept = Arrays.copyOfRange(times, times.length / 3, times.length);
        Arrays.sort(kept);
        return kept[kept.length / 2];
    }
}
