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
package io.github.fsoaidev.wsgdcodec.internal.evaluator;

/**
 * Receives the values as the expressions see them (AMB-16).
 */
@FunctionalInterface
public interface ValueObserver {

    /**
     * Receives a value.
     *
     * @param key key of the field
     * @param value a {@code Long} for an integer, a boolean or an enum, a {@code Double}, a {@code String}, or bytes;
     *     never {@code null}, since a no-statement value is given as it is in the message
     * @param bitOffset offset of its first bit
     */
    void accept(String key, Object value, long bitOffset);
}
