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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests of {@link Generators}.
 */
class GeneratorsTest {

    /**
     * Integers stay between the bounds, and reach both.
     *
     * @param minimum lowest value
     * @param maximum highest value
     */
    @ParameterizedTest
    @CsvSource({
        "0, 0", "-3, 4", "0, 9223372036854775807",
        "-9223372036854775808, -1", "-9223372036854775808, 9223372036854775807"
    })
    void longsStayWithinBounds(long minimum, long maximum) {
        Set<Long> seen = new HashSet<>();
        PropertyRunner.forAll(Generators.longs(minimum, maximum), value -> {
            assertTrue(value >= minimum && value <= maximum);
            seen.add(value);
        });
        assertTrue(seen.contains(minimum));
        assertTrue(seen.contains(maximum));
    }

    /** Values between the bounds come up too. */
    @Test
    void longsGiveInnerValues() {
        Set<Long> seen = new HashSet<>();
        PropertyRunner.forAll(Generators.longs(1, 5), seen::add);
        assertEquals(Set.of(1L, 2L, 3L, 4L, 5L), seen);
    }

    /** Arrays have every length from 0 to the maximum. */
    @Test
    void bytesHaveEveryLength() {
        Set<Integer> lengths = new HashSet<>();
        Set<Byte> contents = new HashSet<>();
        PropertyRunner.forAll(Generators.bytes(4), value -> {
            lengths.add(value.length);
            for (byte content : value) {
                contents.add(content);
            }
        });
        assertEquals(Set.of(0, 1, 2, 3, 4), lengths);
        assertTrue(contents.size() > 200, "only " + contents.size() + " different bytes");
    }

    /** Impossible bounds are refused. */
    @Test
    void refusesImpossibleBounds() {
        assertThrows(IllegalArgumentException.class, () -> Generators.longs(1, 0));
        assertThrows(IllegalArgumentException.class, () -> Generators.bytes(-1));
    }
}
