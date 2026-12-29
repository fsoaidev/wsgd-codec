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

import java.util.Objects;

/**
 * Names stated by the protocol file, exactly as written. A name that is not stated is an empty string.
 *
 * <p>Created by the library only. A minor version may add components: do not call the constructor, and do not use a
 * record pattern.
 *
 * @param name full name, never {@code null}
 * @param shortName short name, never {@code null}
 * @param abbreviation abbreviation, never {@code null}
 */
public record ProtocolInfo(String name, String shortName, String abbreviation) {

    /**
     * Checks the values.
     *
     * @throws NullPointerException if a name is {@code null}
     */
    public ProtocolInfo {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(shortName, "shortName");
        Objects.requireNonNull(abbreviation, "abbreviation");
    }
}
