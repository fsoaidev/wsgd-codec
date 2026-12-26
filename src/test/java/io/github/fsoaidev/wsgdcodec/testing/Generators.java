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

/**
 * Basic generators, from which the tests build larger values.
 */
public final class Generators {

    /** One value in this number is a boundary, where faults are more frequent. */
    private static final int BOUNDARY_RATE = 8;

    /** Not used: this class has only static methods. */
    private Generators() {
    }

    /**
     * Integers between two bounds. The bounds themselves come up more often.
     *
     * @param minimum lowest value
     * @param maximum highest value
     * @return the generator
     * @throws IllegalArgumentException if the minimum is greater than the maximum
     */
    public static Generator<Long> longs(long minimum, long maximum) {
        if (minimum > maximum) {
            throw new IllegalArgumentException("minimum " + minimum + " is greater than maximum " + maximum);
        }
        return random -> {
            if (random.nextInt(BOUNDARY_RATE) == 0) {
                return random.nextBoolean() ? minimum : maximum;
            }
            if (maximum == Long.MAX_VALUE) {
                // The upper bound of nextLong is excluded, and cannot be written here.
                long value = random.nextLong();
                while (value < minimum) {
                    value = random.nextLong();
                }
                return value;
            }
            return random.nextLong(minimum, maximum + 1);
        };
    }

    /**
     * Arrays of any bytes.
     *
     * @param maximumLength longest array
     * @return the generator, which gives a new array each time
     * @throws IllegalArgumentException if the length is negative
     */
    public static Generator<byte[]> bytes(int maximumLength) {
        Generator<Long> lengths = longs(0, maximumLength);
        return random -> {
            byte[] bytes = new byte[Math.toIntExact(lengths.generate(random))];
            random.nextBytes(bytes);
            return bytes;
        };
    }
}
