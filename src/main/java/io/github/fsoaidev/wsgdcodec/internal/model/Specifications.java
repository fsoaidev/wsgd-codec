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

import java.util.List;
import java.util.Optional;

/**
 * Specifications of a type, without those that only concern the display.
 *
 * @param noStatement raw value that means "not provided"
 * @param quantum factor applied to the raw value
 * @param offset number added after the quantum
 * @param integerExpression transformation that gives an integer
 * @param floatExpression transformation that gives a float
 * @param ranges ranges of the decoded value; one of them must match; empty if there is no constraint
 * @param byteOrder byte order of this field only
 * @param decoder name of the function that decodes this field only
 */
public record Specifications(
        Optional<Expression> noStatement,
        Optional<Expression> quantum,
        Optional<Expression> offset,
        Optional<Expression> integerExpression,
        Optional<Expression> floatExpression,
        List<Range> ranges,
        Optional<ByteOrder> byteOrder,
        Optional<String> decoder) {

    /** Copies the list. */
    public Specifications {
        ranges = List.copyOf(ranges);
    }

    /**
     * Range of a constraint. At least one bound is present.
     *
     * @param minimum lowest value
     * @param maximum highest value
     */
    public record Range(Optional<Expression> minimum, Optional<Expression> maximum) {
    }
}
