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

/**
 * Keys of the map that are not those of a field. No field can have such a name (ADR 0032).
 */
public final class ReservedKeys {

    /** Key of the message identifier (FR-MAP-009, FR-ENC-022). */
    public static final String IDENTIFIER = "@id";

    /** Not used: this class has only constants. */
    private ReservedKeys() {
    }
}
