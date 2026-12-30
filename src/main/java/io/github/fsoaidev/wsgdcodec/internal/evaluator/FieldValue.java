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

import io.github.fsoaidev.wsgdcodec.internal.converter.Converted;

/**
 * Value of a field or of a variable.
 *
 * @param content the value for the map, with what must be said about it
 * @param inExpressions the value that the expressions see (AMB-16): a {@code Long}, a {@code Double}, a
 *     {@code String}, or bytes
 */
public record FieldValue(Converted content, Object inExpressions) {

    /**
     * Gives the value that the expressions receive. A variable that copies it needs to know that it is missing.
     *
     * @return the value, marked if it means "not provided"
     */
    public Object seen() {
        return content.value() == null ? new NoStatement(inExpressions) : inExpressions;
    }

    /**
     * Gives the value that a calculation uses.
     *
     * @param seen a value that the expressions receive
     * @return the same value, without any mark
     */
    public static Object raw(Object seen) {
        return NoStatement.raw(seen);
    }
}
