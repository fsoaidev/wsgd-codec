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

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable options. Each {@code with} method returns a changed copy, and leaves this object as it is.
 */
public final class CodecOptions {

    /** Options used when the caller gives none. */
    private static final CodecOptions DEFAULTS =
            new CodecOptions(StandardCharsets.ISO_8859_1, StandardCharsets.ISO_8859_1, Map.of(), Set.of());

    /** Charset of the strings in messages. */
    private final Charset stringCharset;

    /** Charset of the description files. */
    private final Charset descriptionCharset;

    /** Limits that differ from their default value. */
    private final Map<Limit, Long> limits;

    /** Names that the function {@code getenv} may read. */
    private final Set<String> allowedEnvironmentNames;

    /**
     * Creates options from values that nothing else can change.
     *
     * @param stringCharset charset of the strings in messages
     * @param descriptionCharset charset of the description files
     * @param limits limits that differ from their default value
     * @param allowedEnvironmentNames names that {@code getenv} may read
     */
    private CodecOptions(
            Charset stringCharset,
            Charset descriptionCharset,
            Map<Limit, Long> limits,
            Set<String> allowedEnvironmentNames) {
        this.stringCharset = stringCharset;
        this.descriptionCharset = descriptionCharset;
        this.limits = limits;
        this.allowedEnvironmentNames = allowedEnvironmentNames;
    }

    /**
     * Default options: ISO-8859-1 strings and descriptions, default limits, no environment name allowed.
     *
     * @return the options, never {@code null}
     */
    public static CodecOptions defaults() {
        return DEFAULTS;
    }

    /**
     * Sets the charset of the strings in messages.
     *
     * @param charset the charset
     * @return a changed copy, never {@code null}
     * @throws NullPointerException if the charset is {@code null}
     */
    public CodecOptions withStringCharset(Charset charset) {
        Objects.requireNonNull(charset, "charset");
        return new CodecOptions(charset, descriptionCharset, limits, allowedEnvironmentNames);
    }

    /**
     * Sets the charset of the description files. With the one of the strings, the texts of a description are compared
     * with those of a message byte by byte, as WSGD does. The names that are not in ASCII, such as those of the members
     * of an enum, are read with this charset too.
     *
     * @param charset the charset
     * @return a changed copy, never {@code null}
     * @throws NullPointerException if the charset is {@code null}
     */
    public CodecOptions withDescriptionCharset(Charset charset) {
        Objects.requireNonNull(charset, "charset");
        return new CodecOptions(stringCharset, charset, limits, allowedEnvironmentNames);
    }

    /**
     * Sets one limit.
     *
     * @param limit limit to set
     * @param value highest value accepted
     * @return a changed copy, never {@code null}
     * @throws NullPointerException if the limit is {@code null}
     * @throws IllegalArgumentException if the value is not positive
     */
    public CodecOptions withLimit(Limit limit, long value) {
        Objects.requireNonNull(limit, "limit");
        if (value <= 0) {
            throw new IllegalArgumentException("a limit must be positive, not " + value);
        }
        Map<Limit, Long> changed = new EnumMap<>(Limit.class);
        changed.putAll(limits);
        changed.put(limit, value);
        return new CodecOptions(
                stringCharset, descriptionCharset, Collections.unmodifiableMap(changed), allowedEnvironmentNames);
    }

    /**
     * Replaces the names that the function {@code getenv} may read. No effect yet: a later
     * version runs this function.
     *
     * @param names names of environment variables; the set is copied
     * @return a changed copy, never {@code null}
     * @throws NullPointerException if the set or a name is {@code null}
     */
    public CodecOptions withAllowedEnvironmentNames(Set<String> names) {
        return new CodecOptions(stringCharset, descriptionCharset, limits, Set.copyOf(names));
    }

    /**
     * Charset of the strings in messages.
     *
     * @return the charset, never {@code null}
     */
    public Charset stringCharset() {
        return stringCharset;
    }

    /**
     * Charset of the description files.
     *
     * @return the charset, never {@code null}
     */
    public Charset descriptionCharset() {
        return descriptionCharset;
    }

    /**
     * Value of one limit.
     *
     * @param limit the limit
     * @return the value set, or else the default value
     * @throws NullPointerException if the limit is {@code null}
     */
    public long limit(Limit limit) {
        Objects.requireNonNull(limit, "limit");
        return limits.getOrDefault(limit, limit.defaultValue());
    }

    /**
     * Names that the function {@code getenv} may read.
     *
     * @return the names, in a set that cannot be modified, never {@code null}
     */
    public Set<String> allowedEnvironmentNames() {
        // No real copy: the set is already immutable.
        return Set.copyOf(allowedEnvironmentNames);
    }
}
