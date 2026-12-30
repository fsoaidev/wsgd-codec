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

import io.github.fsoaidev.wsgdcodec.internal.converter.EnumConverter;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.Optional;

/**
 * Gives a calculated value to a type (FR-DEC-027). Nothing is cut: a value that does not fit is refused.
 */
final class AssignedValues {

    /** Not used: this class has only static methods. */
    private AssignedValues() {
    }

    /**
     * Gives a value to a type.
     *
     * @param type the type; its specifications have no effect here
     * @param value the value: a {@code Long}, a {@code Double} or a {@code String}
     * @param enums knows the bounds of the enums
     * @return the value of the type, or empty if it does not fit: a {@code Long} for an integer, a boolean or an
     *     enum, a {@code Double} for a float, a {@code String} for a text
     */
    static Optional<Object> fit(ResolvedType type, Object value, EnumConverter enums) {
        // A float that is a whole number is as good as the integer.
        Object plain = PlainValues.comparable(value);
        if (type.definition().orElse(null) instanceof TypeDefinition.Enumeration enumeration) {
            return plain instanceof Long number && enums.canHold(enumeration, number)
                    ? Optional.of(number) : Optional.empty();
        }
        BasicType basic = type.basic().orElseThrow();
        return switch (basic.kind()) {
            case SIGNED, UNSIGNED, BOOLEAN -> plain instanceof Long number && basic.canHold(number)
                    ? Optional.of(number) : Optional.empty();
            case FLOAT -> value instanceof Number number ? decimal(basic, number) : Optional.empty();
            case TEXT -> value instanceof String text ? Optional.of(text) : Optional.empty();
            case BYTES, SKIPPED -> Optional.empty();
        };
    }

    /**
     * Gives a number to a float. It keeps all its digits, even for 32 bits: only a field is rounded (AMB-47).
     *
     * @param type the float type
     * @param number the number
     * @return the value, or empty if it is too large
     */
    private static Optional<Object> decimal(BasicType type, Number number) {
        double value = number.doubleValue();
        boolean isTooLarge = type.bits() == Float.SIZE && Float.isInfinite(number.floatValue())
                && !Double.isInfinite(value);
        return isTooLarge ? Optional.empty() : Optional.of(value);
    }
}
