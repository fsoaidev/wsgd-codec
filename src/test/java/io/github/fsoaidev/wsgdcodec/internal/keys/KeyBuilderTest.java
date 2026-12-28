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
package io.github.fsoaidev.wsgdcodec.internal.keys;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.testing.PropertyRunner;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link KeyBuilder} (FR-MAP-001, FR-MAP-002, FR-MAP-003, ADR 0015).
 */
class KeyBuilderTest {

    /** Keys already given. */
    private final Map<String, Object> values = new HashMap<>();

    /** Builder under test. */
    private final KeyBuilder keys = new KeyBuilder();

    /** Names are separated by dots, and elements are numbered. */
    @Test
    void joinsNamesAndIndexes() {
        int root = keys.enterField("header");
        int header = keys.enterField("size");
        assertEquals("header.size", keys.newKey(values.keySet()));
        keys.leave(header);
        int element = keys.enterElement(0);
        keys.enterElement(12);
        keys.enterField("id");
        assertEquals("header[0][12].id", keys.path());
        keys.leave(element);
        assertEquals("header", keys.path());
        keys.leave(root);
        assertEquals("", keys.path());
        keys.enterElement(3_000_000_000L);
        keys.enterField("x");
        assertEquals("[3000000000].x", keys.path());
    }

    /** A path met again has a number, whatever the paths between. */
    @Test
    void numbersRepeatedPaths() {
        assertEquals("mode", add("mode"));
        assertEquals("mode#2", add("mode"));
        assertEquals("other", add("other"));
        assertEquals("other#2", add("other"));
        assertEquals("mode#3", add("mode"));
        assertEquals("mode", keysOf("mode").path());
    }

    /** The number follows the name that is repeated, so that the values of one structure stay together. */
    @Test
    void numbersTheRepeatedStructure() {
        assertEquals("point.x", add("point", "x"));
        assertEquals("point#2.x", add("point", "x"));
        int third = keys.enterField("point");
        assertEquals("point#3.x", add("x"));
        assertEquals("point#3.x#2", add("x"));
        assertEquals("point#3.y", add("y"));
        keys.leave(third);
        // The names of another structure are counted apart.
        assertEquals("other.x", add("other", "x"));
    }

    /** The names of each element are counted apart: an index is enough to tell them. */
    @Test
    void countsNamesInEachElement() {
        keys.enterField("point");
        for (String expected : List.of("point[0].x", "point[1].x")) {
            int element = keys.enterElement(values.size());
            assertEquals(expected, add("x"));
            keys.leave(element);
        }
    }

    /** A structure without any value is counted too: the number is the rank in the message. */
    @Test
    void countsStructuresWithoutValue() {
        keys.leave(keys.enterField("point"));
        assertEquals("point#2.x", add("point", "x"));
    }

    /** Without a name to number, the number is at the end of the key. */
    @Test
    void numbersTheEndOfUnnamedArrays() {
        for (String expected : List.of("[0].x", "[0].x#2", "[0].x#3")) {
            int element = keys.enterElement(0);
            assertEquals(expected, add("x"));
            keys.leave(element);
        }
    }

    /** A number already taken by a name is left out. */
    @Test
    void skipsNumbersAlreadyTaken() {
        int first = keys.enterElement(0);
        add("x");
        assertEquals("[0].x#2", add("x"));
        keys.leave(first);
        keys.enterElement(0);
        assertEquals("[0].x#3", add("x"));
    }

    /** No value ever takes the key of another. */
    @Test
    void neverGivesAKeyTwice() {
        PropertyRunner.forAll(RandomGenerator::nextLong, seed -> {
            SplittableRandom random = new SplittableRandom(seed);
            KeyBuilder builder = new KeyBuilder();
            Map<String, Object> map = new HashMap<>();
            Set<String> given = new HashSet<>();
            for (int i = 0; i < 40; i++) {
                int mark = random.nextBoolean()
                        ? builder.enterField(random.nextBoolean() ? "a" : "b")
                        : builder.enterElement(random.nextInt(2));
                String key = builder.newKey(map.keySet());
                assertTrue(given.add(key), key);
                map.put(key, null);
                if (random.nextBoolean()) {
                    builder.leave(random.nextBoolean() ? mark : 0);
                }
            }
        });
    }

    /**
     * Adds a field at the current place.
     *
     * @param name its name
     * @return its key
     */
    private String add(String name) {
        int mark = keys.enterField(name);
        String key = keys.newKey(values.keySet());
        // A field can hold null: its key is taken all the same.
        values.put(key, null);
        keys.leave(mark);
        return key;
    }

    /**
     * Adds a structure of one field at the current place.
     *
     * @param structure its name
     * @param name name of its field
     * @return the key of this field
     */
    private String add(String structure, String name) {
        int mark = keys.enterField(structure);
        String key = add(name);
        keys.leave(mark);
        return key;
    }

    /**
     * Creates a builder placed on a field.
     *
     * @param name name of the field
     * @return the builder
     */
    private static KeyBuilder keysOf(String name) {
        KeyBuilder builder = new KeyBuilder();
        builder.enterField(name);
        return builder;
    }
}
