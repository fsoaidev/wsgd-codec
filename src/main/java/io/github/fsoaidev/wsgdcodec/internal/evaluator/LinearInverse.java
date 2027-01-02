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

import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression.Link;
import io.github.fsoaidev.wsgdcodec.internal.model.Operator;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.util.List;
import java.util.Optional;

/**
 * Undoes an expression that is linear in the raw value of a field, such as {@code this * 2 + 1}. The result is exact,
 * or nearly: the caller looks for the nearest raw value, as for a quantum (ADR 0034).
 */
final class LinearInverse {

    /** Enough digits to find the nearest float64. */
    private static final MathContext PRECISION = new MathContext(60);

    /** Not used: this class has only static methods. */
    private LinearInverse() {
    }

    /**
     * Finds the raw value that gives a value.
     *
     * @param calculation the expression, with what it sees
     * @param raw the raw value
     * @param wanted the value
     * @param isFloat true if the raw value is a float
     * @return the raw value, or empty if the expression is not linear
     */
    static Optional<BigDecimal> solve(Calculation calculation, Pending raw, BigDecimal wanted, boolean isFloat) {
        return follow(calculation, raw, calculation.expression(), wanted, isFloat);
    }

    /**
     * Goes back from a part of the expression to the raw value.
     *
     * @param calculation the calculation
     * @param raw the raw value
     * @param part the part
     * @param wanted the result that it must have
     * @param isFloat true if the raw value is a float
     * @return the raw value, or empty if the part is not linear
     */
    private static Optional<BigDecimal> follow(
            Calculation calculation, Pending raw, Expression part, BigDecimal wanted, boolean isFloat) {
        return switch (part) {
            case Expression.Reference name -> calculation.behind(name) == raw ? Optional.of(wanted) : Optional.empty();
            case Expression.Signed signed -> {
                BigDecimal target = wanted;
                for (Operator sign : signed.signs()) {
                    if (sign != Operator.MINUS && sign != Operator.PLUS) {
                        yield Optional.empty();
                    }
                    target = sign == Operator.MINUS ? target.negate() : target;
                }
                yield follow(calculation, raw, signed.operand(), target, isFloat);
            }
            case Expression.Chain chain -> chain(calculation, raw, chain, wanted, isFloat);
            default -> Optional.empty();
        };
    }

    /**
     * Goes back through operators of one priority.
     *
     * @param calculation the calculation
     * @param raw the raw value
     * @param chain the values and the operators
     * @param wanted the result that it must have
     * @param isFloat true if the raw value is a float
     * @return the raw value, or empty if the chain is not linear
     */
    private static Optional<BigDecimal> chain(
            Calculation calculation, Pending raw, Expression.Chain chain, BigDecimal wanted, boolean isFloat) {
        List<Link> links = chain.links();
        if (links.size() > 1 && links.getFirst().operator().isFromRight()) {
            return Optional.empty();
        }
        int rank = -1;
        for (int index = 0; index <= links.size(); index++) {
            Expression operand = index == 0 ? chain.first() : links.get(index - 1).operand();
            if (uses(calculation, raw, operand)) {
                if (rank >= 0) {
                    return Optional.empty();
                }
                rank = index;
            }
        }
        if (rank < 0) {
            return Optional.empty();
        }
        try {
            BigDecimal target = wanted;
            for (int index = links.size(); index > rank; index--) {
                Link link = links.get(index - 1);
                Object right = calculation.calculate(link.operand());
                boolean isDivisionOfFloats = link.operator() == Operator.DIVIDE
                        && (isFloat || right instanceof Double || isFloat(calculation, before(chain, index - 1)));
                target = leftOf(link.operator(), number(right), target, isDivisionOfFloats);
                if (target == null) {
                    return Optional.empty();
                }
            }
            if (rank > 0) {
                BigDecimal left = number(calculation.calculate(before(chain, rank - 1)));
                target = left == null ? null : switch (links.get(rank - 1).operator()) {
                    case PLUS -> target.subtract(left);
                    case MINUS -> left.subtract(target);
                    case MULTIPLY -> left.signum() == 0 ? null : target.divide(left, PRECISION);
                    default -> null;
                };
                if (target == null) {
                    return Optional.empty();
                }
            }
            return follow(calculation, raw, rank == 0 ? chain.first() : links.get(rank - 1).operand(), target, isFloat);
        } catch (CodecFailure failure) {
            Inverse.refuseOther(failure);
            // A part has no value: see the other way to undo the expression.
            return Optional.empty();
        }
    }

    /**
     * Gives the start of a chain.
     *
     * @param chain the chain
     * @param count number of operators to keep
     * @return the start
     */
    private static Expression before(Expression.Chain chain, int count) {
        return count == 0 ? chain.first() : new Expression.Chain(
                chain.first(), chain.links().subList(0, count), chain.location());
    }

    /**
     * Tells whether a part gives a float, whatever the raw value.
     *
     * @param calculation the calculation
     * @param part the part
     * @return true if it does
     */
    private static boolean isFloat(Calculation calculation, Expression part) {
        return calculation.calculate(part) instanceof Double;
    }

    /**
     * Finds what stands on the left of an operator.
     *
     * @param operator the operator
     * @param right value on its right, or {@code null} if it is not a finite number
     * @param wanted the result
     * @param isDivisionOfFloats true if the operator divides floats: for integers, several values give one result
     * @return the value, or {@code null} if the operator is not linear
     */
    private static BigDecimal leftOf(
            Operator operator, BigDecimal right, BigDecimal wanted, boolean isDivisionOfFloats) {
        if (right == null) {
            return null;
        }
        return switch (operator) {
            case PLUS -> wanted.subtract(right);
            case MINUS -> wanted.add(right);
            case MULTIPLY -> right.signum() == 0 ? null : wanted.divide(right, PRECISION);
            case DIVIDE -> right.signum() == 0 || !isDivisionOfFloats ? null : wanted.multiply(right);
            case SHIFT_LEFT -> right.signum() < 0 || right.compareTo(BigDecimal.valueOf(Long.SIZE)) >= 0 ? null
                    : wanted.divide(new BigDecimal(BigInteger.ONE.shiftLeft(right.intValue())), PRECISION);
            default -> null;
        };
    }

    /**
     * Gives the exact value of a number.
     *
     * @param value a result
     * @return the number, or {@code null} for a text, NaN or an infinite value
     */
    private static BigDecimal number(Object value) {
        return switch (value) {
            case Long integer -> BigDecimal.valueOf(integer);
            case Double number when Double.isFinite(number) -> new BigDecimal(number);
            default -> null;
        };
    }

    /**
     * Tells whether a part uses the raw value.
     *
     * @param calculation the calculation
     * @param raw the raw value
     * @param part the part
     * @return true if it does
     */
    private static boolean uses(Calculation calculation, Pending raw, Expression part) {
        return FieldNames.in(part).stream().anyMatch(name -> calculation.behind(name) == raw);
    }
}
