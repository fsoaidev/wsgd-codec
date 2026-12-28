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
import java.util.Objects;

/**
 * Result of encoding.
 *
 * <p>Created by the library only. A minor version may add components: do not call the constructor, and do not use a
 * record pattern.
 *
 * @param writtenBytes size of the message in bytes
 * @param diagnostics diagnostics emitted while encoding, never {@code null}
 */
public record EncodeResult(int writtenBytes, Diagnostics diagnostics) {

    /**
     * Checks the values.
     *
     * @throws NullPointerException if the diagnostics are {@code null}
     */
    public EncodeResult {
        Objects.requireNonNull(diagnostics, "diagnostics");
    }
}
