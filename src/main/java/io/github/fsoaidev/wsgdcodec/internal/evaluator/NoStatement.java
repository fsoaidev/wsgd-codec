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
 * Value that means "not provided", as the expressions see it. A copy of it means the same, and any calculation uses
 * its raw value (AMB-16).
 *
 * @param value the raw value: a {@code Long}, a {@code Double} or a {@code String}
 */
record NoStatement(Object value) {

    /**
     * Gives the value that a calculation uses.
     *
     * @param value any value
     * @return the raw value if it means "not provided", otherwise the value itself
     */
    static Object raw(Object value) {
        return value instanceof NoStatement missing ? missing.value() : value;
    }
}
