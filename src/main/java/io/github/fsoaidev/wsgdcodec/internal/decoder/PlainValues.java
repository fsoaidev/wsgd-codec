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
package io.github.fsoaidev.wsgdcodec.internal.decoder;

import io.github.fsoaidev.wsgdcodec.internal.converter.EnumConverter;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.Optional;

/**
 * Gives the values that need no calculation: numbers, texts and members of enums.
 *
 * @param types finds the enums
 * @param enums knows their members
 */
record PlainValues(TypeResolver types, EnumConverter enums) {

    /** Length of the mark between the name of an enum and the one of its member. */
    private static final int MARK_LENGTH = "::".length();

    /** First power of two that a {@code long} cannot hold. */
    private static final double TOO_LARGE = 0x1p63;

    /**
     * Gives the value of an expression.
     *
     * @param expression the expression
     * @return a value to compare, as {@link #comparable} gives it; empty if it must be calculated
     */
    Optional<Object> find(Expression expression) {
        return switch (expression) {
            case Expression.IntegerValue number -> Optional.of(number.value());
            case Expression.FloatValue number -> Optional.of(comparable(number.value()));
            // The meaning of the escapes is not settled yet (AMB-24).
            case Expression.TextValue text when text.written().indexOf('\\') < 0 -> Optional.of(text.written());
            case Expression.ConstantName name -> member(name.name());
            default -> Optional.empty();
        };
    }

    /**
     * Gives equal objects for equal numbers, whatever their type.
     *
     * @param value a value
     * @return a {@code Long} if the value is a whole number that fits in one, otherwise the value itself
     */
    static Object comparable(Object value) {
        return value instanceof Double number && Math.abs(number) < TOO_LARGE
                && Double.compare(number, Math.rint(number)) == 0
                ? (Object) number.longValue() : value;
    }

    /**
     * Finds the value of a member of an enum.
     *
     * @param name full name
     * @return the value, or empty if this is the name of a constant
     */
    private Optional<Object> member(String name) {
        int end = name.lastIndexOf("::");
        return types.find(name.substring(0, end)).definition()
                .filter(TypeDefinition.Enumeration.class::isInstance).map(TypeDefinition.Enumeration.class::cast)
                .flatMap(type -> enums.value(type, name.substring(end + MARK_LENGTH)));
    }
}
