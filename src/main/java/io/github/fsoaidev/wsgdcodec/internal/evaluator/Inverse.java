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

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression.Link;
import io.github.fsoaidev.wsgdcodec.internal.model.Operator;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds the values of a length that can give a size, by the forms of ADR 0018. It may give values that do not suit: the
 * caller checks each one with the expression itself. Used once.
 */
public final class Inverse {

    /** Largest number of values followed. */
    private static final int LARGEST_COUNT = 64;

    /** Number of bits that a shift to the right can lose, so that every value is listed. */
    private static final int LARGEST_SHIFT = 6;

    /** The length. */
    private final Pending length;

    /** Values found. */
    private final Set<Object> found = new LinkedHashSet<>();

    /** False once other values may suit. */
    private boolean isComplete = true;

    /**
     * Values that may suit.
     *
     * @param values the values: each one is a {@code Long} or a {@code Double}
     * @param isComplete false if others may suit
     */
    public record Solutions(List<Object> values, boolean isComplete) {

        /** Copies the list. */
        public Solutions {
            values = List.copyOf(values);
        }
    }

    /**
     * Prepares a search.
     *
     * @param length the length
     */
    private Inverse(Pending length) {
        this.length = length;
    }

    /**
     * Finds the values of a length.
     *
     * @param size a value that depends on this length. The other lengths that it depends on have their current value
     * @param length the length
     * @param wanted the size wanted: a {@code Long}, or a {@code Double} that is not whole
     * @return the values
     */
    public static Solutions solve(Pending size, Pending length, Object wanted) {
        Inverse search = new Inverse(length);
        search.follow(size, wanted);
        return new Solutions(new ArrayList<>(search.found), search.isComplete);
    }

    /**
     * Lets a failure go out, unless a part of the expression has no value for a reader either.
     *
     * @param failure the failure
     */
    static void refuseOther(CodecFailure failure) {
        if (!hasNoResult(failure) && failure.code() != ErrorCode.UNSUPPORTED_CONSTRUCT) {
            throw failure;
        }
    }

    /**
     * Tells whether a calculation has no result for a reader either.
     *
     * @param failure its failure
     * @return false if the failure only concerns the encoding, such as a length that is not known
     */
    static boolean hasNoResult(CodecFailure failure) {
        return failure.code() == ErrorCode.EVALUATION_FAILED || failure.code() == ErrorCode.ARITHMETIC_OVERFLOW;
    }

    /**
     * Goes back from a value to the length.
     *
     * @param content the value, as the expressions see it. It depends on the length
     * @param wanted the result that it must have
     */
    private void follow(Object content, Object wanted) {
        if (content == length) {
            found.add(wanted);
            isComplete = isComplete && found.size() <= LARGEST_COUNT;
        } else {
            Calculation calculation = (Calculation) content;
            boolean isChanged = calculation.type().map(ResolvedType::specifications)
                    .filter(one -> one.quantum().isPresent() || one.offset().isPresent()
                            || Transformation.isIn(one)).isPresent();
            if (isChanged) {
                // The variable has a transformation of its own.
                isComplete = false;
            } else {
                follow(calculation, calculation.expression(), wanted);
            }
        }
    }

    /**
     * Tells whether a value depends on the length.
     *
     * @param content the value
     * @return true if it does
     */
    private boolean isUncertain(Object content) {
        return content instanceof Pending pending && pending.lengths().contains(length);
    }

    /**
     * Tells whether a part of an expression depends on the length.
     *
     * @param calculation the calculation
     * @param part the part
     * @return true if it does
     */
    private boolean isUncertain(Calculation calculation, Expression part) {
        for (Expression.Reference name : FieldNames.in(part)) {
            if (isUncertain(calculation.behind(name))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Goes back from a part of an expression to the length.
     *
     * @param calculation the calculation
     * @param part the part
     * @param wanted the result that it must have
     */
    private void follow(Calculation calculation, Expression part, Object wanted) {
        if (!isUncertain(calculation, part)) {
            try {
                // Any length gives this result, or none.
                isComplete = isComplete && !plain(calculation, part).equals(wanted);
            } catch (CodecFailure failure) {
                refuseOther(failure);
                // No length gives this result here.
            }
            return;
        }
        switch (part) {
            case Expression.Reference name -> follow(calculation.behind(name), wanted);
            case Expression.Signed signed -> signed(calculation, signed, wanted);
            case Expression.Chain chain -> chain(calculation, chain, wanted);
            case Expression.Conditional conditional -> {
                // The caller keeps the values for which the right condition holds.
                conditional.choices().forEach(one -> follow(calculation, one.value(), wanted));
                follow(calculation, conditional.otherwise(), wanted);
            }
            default -> isComplete = false;
        }
    }

    /**
     * Goes back through signs.
     *
     * @param calculation the calculation
     * @param signed the value with its signs
     * @param wanted the result that it must have
     */
    private void signed(Calculation calculation, Expression.Signed signed, Object wanted) {
        Object target = wanted;
        for (Operator sign : signed.signs()) {
            if (sign == Operator.MINUS) {
                target = target instanceof Long number ? (Object) (-number) : (Object) (-(Double) target);
            } else if (sign != Operator.PLUS) {
                isComplete = false;
                return;
            }
        }
        follow(calculation, signed.operand(), target);
    }

    /**
     * Goes back through operators of one priority. They apply from left to right.
     *
     * @param calculation the calculation
     * @param chain the values and the operators
     * @param wanted the result that it must have
     */
    private void chain(Calculation calculation, Expression.Chain chain, Object wanted) {
        List<Link> links = chain.links();
        int uncertain = 0;
        int rank = 0;
        for (int index = 0; index <= links.size(); index++) {
            if (isUncertain(calculation, index == 0 ? chain.first() : links.get(index - 1).operand())) {
                uncertain++;
                rank = index;
            }
        }
        if (uncertain > 1) {
            sum(calculation, chain, wanted);
            return;
        }
        if (links.size() > 1 && links.getFirst().operator().isFromRight()) {
            isComplete = false;
            return;
        }
        try {
            List<Object> targets = List.of(wanted);
            for (int index = links.size(); index > rank; index--) {
                Link link = links.get(index - 1);
                Object right = plain(calculation, link.operand());
                List<Object> before = new ArrayList<>();
                targets.forEach(target -> before.addAll(leftOf(link.operator(), right, target)));
                if (before.size() > LARGEST_COUNT) {
                    isComplete = false;
                    return;
                }
                targets = before;
            }
            Expression uncertainPart = rank == 0 ? chain.first() : links.get(rank - 1).operand();
            if (rank > 0) {
                Object left = plain(calculation, rank == 1 ? chain.first()
                        : new Expression.Chain(chain.first(), links.subList(0, rank - 1), chain.location()));
                Operator operator = links.get(rank - 1).operator();
                targets = targets.stream().flatMap(target -> rightOf(operator, left, target).stream()).toList();
            }
            targets.forEach(target -> follow(calculation, uncertainPart, target));
        } catch (CodecFailure failure) {
            refuseOther(failure);
            // A certain part has no value: no length gives this result.
        }
    }

    /**
     * Goes back through a sum that holds the length several times, such as {@code n + n - 1}.
     *
     * @param calculation the calculation
     * @param chain the values and the operators
     * @param wanted the result that it must have
     */
    private void sum(Calculation calculation, Expression.Chain chain, Object wanted) {
        long factor = 0;
        long rest = wanted instanceof Long number ? number : 0;
        boolean isSum = wanted instanceof Long;
        try {
            for (int index = 0; index <= chain.links().size() && isSum; index++) {
                Expression operand = index == 0 ? chain.first() : chain.links().get(index - 1).operand();
                Operator operator = index == 0 ? Operator.PLUS : chain.links().get(index - 1).operator();
                int sign = operator == Operator.MINUS ? -1 : 1;
                isSum = operator == Operator.PLUS || operator == Operator.MINUS;
                if (operand instanceof Expression.Reference name && calculation.behind(name) == length) {
                    factor += sign;
                } else if (!isUncertain(calculation, operand) && plain(calculation, operand) instanceof Long number) {
                    rest = Math.subtractExact(rest, Math.multiplyExact(sign, number));
                } else {
                    isSum = false;
                }
            }
        } catch (ArithmeticException _) {
            isSum = false;
        }
        if (!isSum || factor == 0 && rest == 0) {
            isComplete = false;
        } else if (factor != 0 && rest % factor == 0) {
            follow(length, rest / factor);
        }
    }

    /**
     * Calculates a part that does not depend on the length.
     *
     * @param calculation the calculation
     * @param part the part
     * @return its value, which can be a text; a whole float is given as an integer
     */
    private static Object plain(Calculation calculation, Expression part) {
        return PlainValues.comparable(calculation.calculate(part));
    }

    /**
     * Finds what stands on the left of an operator.
     *
     * @param operator the operator
     * @param right value on its right
     * @param wanted the result
     * @return the values
     */
    private List<Object> leftOf(Operator operator, Object right, Object wanted) {
        if (!(right instanceof Number) || !(wanted instanceof Number)) {
            // A text gives no size.
            return List.of();
        }
        if (!(right instanceof Long by && wanted instanceof Long result)) {
            double first = ((Number) wanted).doubleValue();
            double second = ((Number) right).doubleValue();
            return switch (operator) {
                case PLUS -> List.of(PlainValues.comparable(first - second));
                case MINUS -> List.of(PlainValues.comparable(first + second));
                case MULTIPLY -> second == 0 ? unknown() : List.of(PlainValues.comparable(first / second));
                case DIVIDE -> List.of(PlainValues.comparable(first * second));
                default -> unknown();
            };
        }
        try {
            return switch (operator) {
                case PLUS -> List.of(Math.subtractExact(result, by));
                case MINUS -> List.of(Math.addExact(result, by));
                case MULTIPLY -> product(by, result);
                case SHIFT_LEFT -> by < 0 || by >= Long.SIZE ? List.of() : List.of(result >> by);
                case BIT_XOR -> List.of(result ^ by);
                case DIVIDE -> dividends(by, result);
                case SHIFT_RIGHT -> by < 0 || by > LARGEST_SHIFT ? unknown() : range(
                        Math.multiplyExact(result, 1L << by), 0, (1L << by) - 1);
                default -> unknown();
            };
        } catch (ArithmeticException _) {
            return List.of();
        }
    }

    /**
     * Finds what stands on the right of an operator.
     *
     * @param operator the operator
     * @param left value on its left
     * @param wanted the result
     * @return the values
     */
    private List<Object> rightOf(Operator operator, Object left, Object wanted) {
        return switch (operator) {
            case PLUS, MULTIPLY, BIT_XOR -> leftOf(operator, left, wanted);
            // The left side less the result.
            case MINUS -> leftOf(Operator.PLUS, wanted, left);
            default -> left instanceof Number ? unknown() : List.of();
        };
    }

    /**
     * Finds one factor of a product.
     *
     * @param by the other factor
     * @param result the product
     * @return the values
     */
    private List<Object> product(long by, long result) {
        if (by == 0) {
            return result == 0 ? unknown() : List.of();
        }
        return List.of(result % by == 0 ? (Object) Math.divideExact(result, by) : (Object) ((double) result / by));
    }

    /**
     * Finds the numbers that a division of integers turns into a result.
     *
     * @param by the divisor
     * @param result the result
     * @return the values
     */
    private List<Object> dividends(long by, long result) {
        if (by == 0) {
            return List.of();
        }
        if (by > LARGEST_COUNT || by < -LARGEST_COUNT) {
            return unknown();
        }
        long rest = Math.abs(by) - 1;
        // The quotient is rounded towards 0: what is added to the exact product has its sign.
        long exact = Math.multiplyExact(result, by);
        return range(exact, exact > 0 ? 0 : -rest, exact < 0 ? 0 : rest);
    }

    /**
     * Lists numbers that follow each other.
     *
     * @param start a number
     * @param first what to add to it for the first one
     * @param last what to add to it for the last one
     * @return the numbers
     */
    private static List<Object> range(long start, long first, long last) {
        List<Object> numbers = new ArrayList<>();
        for (long added = first; added <= last; added++) {
            numbers.add(Math.addExact(start, added));
        }
        return numbers;
    }

    /**
     * Notes that the values cannot be listed.
     *
     * @return no value
     */
    private List<Object> unknown() {
        isComplete = false;
        return List.of();
    }
}
