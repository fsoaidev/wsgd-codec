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
package io.github.fsoaidev.wsgdcodec.internal.failure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.testing.Generator;
import io.github.fsoaidev.wsgdcodec.testing.PropertyRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests of {@link SafeText} (QR-SEC-008).
 */
class SafeTextTest {

    /** Names of up to 260 UTF-16 units, half of them taken among the first 256 characters. */
    private static final Generator<String> NAMES = random -> {
        StringBuilder name = new StringBuilder();
        for (int remaining = random.nextInt(260); remaining > 0; remaining--) {
            name.append((char) random.nextInt(random.nextBoolean() ? 0x100 : 0x10000));
        }
        return name.toString();
    };

    /** Ordinary names stay as they are, accents and rare characters included. */
    @Test
    void keepsOrdinaryNames() {
        assertEquals("", SafeText.of(""));
        assertEquals("header.size[0]#2 \u00e9 \uD83D\uDE00", SafeText.of("header.size[0]#2 \u00e9 \uD83D\uDE00"));
    }

    /**
     * Characters that could forge a line, or hide text, are escaped.
     *
     * @param code number of the character, in hexadecimal
     */
    @ParameterizedTest
    @CsvSource({"0", "9", "A", "D", "1B", "7F", "85", "AD", "2028", "2029", "202E", "200B", "FEFF", "D800", "DC00"})
    void escapesUnsafeCharacters(String code) {
        String unsafe = Character.toString(Integer.parseInt(code, 16));
        assertEquals("a\\u{" + code + "}b", SafeText.of("a" + unsafe + "b"));
    }

    /** The backslash is escaped, so that a name cannot imitate an escape. */
    @Test
    void escapesTheBackslash() {
        assertEquals("\\\\n", SafeText.of("\\n"));
    }

    /** 200 characters pass, and one more is cut. */
    @Test
    void cutsLongNames() {
        assertEquals("x".repeat(200), SafeText.of("x".repeat(200)));
        assertEquals("x".repeat(197) + "...", SafeText.of("x".repeat(201)));
    }

    /** An escape that does not fit is left out as a whole. */
    @Test
    void neverCutsAnEscape() {
        assertEquals("x".repeat(196) + "...", SafeText.of("x".repeat(196) + "\n" + "x"));
        assertEquals("x".repeat(192) + "\\u{A}...", SafeText.of("x".repeat(192) + "\n" + "x".repeat(9)));
        assertEquals("x".repeat(195) + "\\u{A}", SafeText.of("x".repeat(195) + "\n"));
    }

    /** Whatever the name, the result is short, on one line, and well formed. */
    @Test
    void isAlwaysSafe() {
        PropertyRunner.forAll(NAMES, name -> {
            String safe = SafeText.of(name);
            assertTrue(safe.length() <= SafeText.MAXIMUM_LENGTH);
            assertFalse(safe.codePoints().anyMatch(Character::isISOControl));
            assertFalse(safe.codePoints().anyMatch(one -> Character.getType(one) == Character.SURROGATE));
            assertEquals(1, safe.lines().count() + (safe.isEmpty() ? 1 : 0));
        });
    }
}
