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
package io.github.fsoaidev.wsgdcodec.api.option;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link CodecOptions} (FR-CFG-001, FR-CFG-002, FR-CFG-003, FR-CFG-005).
 */
class CodecOptionsTest {

    /** The default options are the documented ones. */
    @Test
    void hasDocumentedDefaults() {
        CodecOptions options = CodecOptions.defaults();
        assertEquals(StandardCharsets.ISO_8859_1, options.stringCharset());
        assertEquals(StandardCharsets.ISO_8859_1, options.descriptionCharset());
        assertEquals(Set.of(), options.allowedEnvironmentNames());
    }

    /**
     * Each limit has its default value, and can be set without changing the others.
     *
     * @param limit limit to set
     */
    @ParameterizedTest
    @EnumSource
    void setsEachLimitAlone(Limit limit) {
        CodecOptions changed = CodecOptions.defaults().withLimit(limit, 1);
        for (Limit other : Limit.values()) {
            assertEquals(other.defaultValue(), CodecOptions.defaults().limit(other));
            assertEquals(other == limit ? 1 : other.defaultValue(), changed.limit(other));
        }
    }

    /**
     * A limit must be positive.
     *
     * @param value value to refuse
     */
    @ParameterizedTest
    @ValueSource(longs = {0, -1, Long.MIN_VALUE})
    void refusesLimitsThatAreNotPositive(long value) {
        CodecOptions options = CodecOptions.defaults();
        assertThrows(IllegalArgumentException.class, () -> options.withLimit(Limit.TEXT_LENGTH, value));
    }

    /** Each change gives a copy that keeps the earlier changes. */
    @Test
    void accumulatesChangesInCopies() {
        CodecOptions first = CodecOptions.defaults().withLimit(Limit.MAP_ENTRIES, 7);
        CodecOptions last = first
                .withStringCharset(StandardCharsets.UTF_16BE)
                .withDescriptionCharset(StandardCharsets.US_ASCII)
                .withAllowedEnvironmentNames(Set.of("HOME"))
                .withLimit(Limit.TEXT_NESTING, 8);
        assertEquals(StandardCharsets.UTF_16BE, last.stringCharset());
        assertEquals(StandardCharsets.US_ASCII, last.descriptionCharset());
        assertEquals(Set.of("HOME"), last.allowedEnvironmentNames());
        assertEquals(7, last.limit(Limit.MAP_ENTRIES));
        assertEquals(8, last.limit(Limit.TEXT_NESTING));

        assertEquals(StandardCharsets.ISO_8859_1, first.stringCharset());
        assertEquals(StandardCharsets.ISO_8859_1, first.descriptionCharset());
        assertEquals(Set.of(), first.allowedEnvironmentNames());
        assertEquals(Limit.TEXT_NESTING.defaultValue(), first.limit(Limit.TEXT_NESTING));
    }

    /** The set of names is copied, and cannot be changed through the options. */
    @Test
    void protectsTheAllowedNames() {
        Set<String> names = new HashSet<>(Set.of("HOME"));
        CodecOptions options = CodecOptions.defaults().withAllowedEnvironmentNames(names);
        names.add("SECRET");
        assertEquals(Set.of("HOME"), options.allowedEnvironmentNames());
        Set<String> exposed = options.allowedEnvironmentNames();
        assertThrows(UnsupportedOperationException.class, () -> exposed.add("SECRET"));
    }

    /** No option accepts {@code null}. */
    @Test
    void refusesNull() {
        CodecOptions options = CodecOptions.defaults();
        assertThrows(NullPointerException.class, () -> options.withStringCharset(null));
        assertThrows(NullPointerException.class, () -> options.withDescriptionCharset(null));
        assertThrows(NullPointerException.class, () -> options.withLimit(null, 1));
        assertThrows(NullPointerException.class, () -> options.withAllowedEnvironmentNames(null));
        assertThrows(NullPointerException.class, () -> options.limit(null));
    }
}
