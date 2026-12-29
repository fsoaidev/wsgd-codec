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
package io.github.fsoaidev.wsgdcodec.internal.converter;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import java.util.List;

/**
 * Value given to the application, with what must be said about it.
 *
 * @param value the value
 * @param remarks codes of the diagnostics to emit, usually none
 */
public record Converted(Object value, List<DiagnosticCode> remarks) {

    /** Copies the list. */
    public Converted {
        remarks = List.copyOf(remarks);
    }

    /**
     * Creates a value without remark.
     *
     * @param value the value
     * @return the result
     */
    public static Converted of(Object value) {
        return new Converted(value, List.of());
    }
}
