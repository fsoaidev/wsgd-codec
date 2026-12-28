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
package io.github.fsoaidev.wsgdcodec.api.diagnostic;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * One remark that did not stop the operation.
 *
 * <p>The text is in English, may change between versions, and never holds message content. Control
 * characters are escaped in it. The key and the location are exact instead: escape them before writing
 * them to a log.
 *
 * <p>Created by the library only. A minor version may add components: do not call the constructor, and do not use a
 * record pattern.
 *
 * @param code stable code, never {@code null}
 * @param text explanation for people, never {@code null}
 * @param location place in the description, if known; never {@code null}
 * @param key key of the field, if known; never {@code null}
 * @param bitOffset offset from the first bit of the message, if known; never {@code null}
 */
public record Diagnostic(
        DiagnosticCode code,
        String text,
        Optional<SourceLocation> location,
        Optional<String> key,
        OptionalLong bitOffset) {

    /**
     * Checks the values.
     *
     * @throws NullPointerException if a value is {@code null}
     */
    public Diagnostic {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(bitOffset, "bitOffset");
    }

    /**
     * Level of the diagnostic. Same as {@code code().level()}.
     *
     * @return the level, never {@code null}
     */
    public DiagnosticLevel level() {
        return code.level();
    }

    /**
     * Gives the level, the code, the line and column if known, and the text.
     *
     * <p>The file and the key are left out: they are not escaped, and this text often goes to a log.
     *
     * @return one line of text, never {@code null}
     */
    @Override
    public String toString() {
        String place = location.map(found -> " at " + found.line() + ":" + found.column()).orElse("");
        return level() + " " + code + place + ": " + text;
    }
}
