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

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

/**
 * Place in a description. It can be serialized only because exceptions hold one.
 *
 * <p>The name of the file is exact, as the description or the caller gives it. It may hold any
 * character: escape it before writing it to a log.
 *
 * @param file name of the file, never {@code null}
 * @param line line, from 1
 * @param column column, from 1
 */
public record SourceLocation(String file, int line, int column) implements Serializable {

    /** Version of the serialized form, which is not part of the API. */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Checks the values.
     *
     * @throws NullPointerException if the file is {@code null}
     * @throws IllegalArgumentException if the line or the column is lower than 1
     */
    public SourceLocation {
        Objects.requireNonNull(file, "file");
        if (line < 1 || column < 1) {
            throw new IllegalArgumentException("line and column start at 1, not " + line + ":" + column);
        }
    }
}
