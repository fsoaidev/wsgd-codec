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
package io.github.fsoaidev.wsgdcodec.internal.length;

import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Operator;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.ToLongFunction;

/**
 * Length written as a sum of fields and numbers, such as {@code size + 2} (FR-DEC-006, FR-ENC-004).
 *
 * @param terms the terms, at least one, in the order of the text
 */
public record LengthSum(List<Term> terms) {

    /** Copies the list. */
    public LengthSum {
        terms = List.copyOf(terms);
    }

    /**
     * Term of the sum.
     *
     * @param isSubtracted true after a minus sign
     * @param operand an integer or the name of a field
     */
    public record Term(boolean isSubtracted, Expression operand) {
    }

    /**
     * Reads a sum.
     *
     * @param expression any expression
     * @return the sum, or empty if the expression has another form
     */
    public static Optional<LengthSum> of(Expression expression) {
        List<Term> terms = new ArrayList<>();
        if (expression instanceof Expression.Chain chain) {
            terms.add(new Term(false, chain.first()));
            for (Expression.Link link : chain.links()) {
                if (link.operator() != Operator.PLUS && link.operator() != Operator.MINUS) {
                    return Optional.empty();
                }
                terms.add(new Term(link.operator() == Operator.MINUS, link.operand()));
            }
        } else {
            terms.add(new Term(false, expression));
        }
        return terms.stream().allMatch(term -> isOperand(term.operand()))
                ? Optional.of(new LengthSum(terms)) : Optional.empty();
    }

    /**
     * Tells whether a sum can hold a value.
     *
     * @param value the value
     * @return true for an integer, and for a field whose indexes are plain numbers
     */
    private static boolean isOperand(Expression value) {
        return value instanceof Expression.IntegerValue
                || value instanceof Expression.Reference field && field.segments().stream()
                        .flatMap(segment -> segment.indexes().stream())
                        .allMatch(Expression.IntegerValue.class::isInstance);
    }

    /**
     * Calculates the sum, from left to right.
     *
     * @param values gives the value of a field
     * @return the length
     * @throws ArithmeticException if a result exceeds 64 bits
     */
    public long calculate(ToLongFunction<Expression.Reference> values) {
        long total = 0;
        for (Term term : terms) {
            long value = switch (term.operand()) {
                case Expression.IntegerValue number -> number.value();
                case Expression.Reference field -> values.applyAsLong(field);
                default -> throw new IllegalStateException("not a term of a sum");
            };
            total = term.isSubtracted() ? Math.subtractExact(total, value) : Math.addExact(total, value);
        }
        return total;
    }
}
