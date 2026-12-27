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
package io.github.fsoaidev.wsgdcodec.internal.model;

import java.util.Optional;

/**
 * What stands between the parentheses of a type, or the brackets of an array.
 *
 * @param kind form of the extent
 * @param value the expression; present for {@link Kind#EXPRESSION} only
 */
public record Extent(Kind kind, Optional<Expression> value) {

    /**
     * Form of an extent.
     */
    public enum Kind {

        /** A size, a number of elements, or the value given to a switch. */
        EXPRESSION,

        /** Written {@code *}: up to the end of the message. */
        ANY,

        /** Written {@code +}: up to the end of the message, with at least one element. */
        AT_LEAST_ONE
    }
}
