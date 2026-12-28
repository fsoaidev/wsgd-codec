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
package io.github.fsoaidev.wsgdcodec.api;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostics;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.SequencedMap;

/**
 * Result of decoding.
 *
 * <p>A key that is absent stands for a field that is not in the message. A key that is present with the value
 * {@code null} stands for a field that holds its no-statement value.
 *
 * @param values values by key, in the order of the message; the map cannot be modified, never {@code null}
 * @param diagnostics diagnostics emitted while decoding, never {@code null}
 */
public record DecodeResult(SequencedMap<String, Object> values, Diagnostics diagnostics) {

    /**
     * Copies the map. The arrays of bytes that it holds are not copied.
     *
     * @throws NullPointerException if an argument is {@code null}
     */
    public DecodeResult {
        values = new LinkedHashMap<>(values);
        Objects.requireNonNull(diagnostics, "diagnostics");
    }

    /**
     * Values by key, in the order of the message.
     *
     * @return the map, which cannot be modified, never {@code null}
     */
    @Override
    public SequencedMap<String, Object> values() {
        return Collections.unmodifiableSequencedMap(values);
    }
}
