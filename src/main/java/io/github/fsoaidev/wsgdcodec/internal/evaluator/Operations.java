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
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.converter.NumberConverter;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.Operator;
import java.util.Arrays;

/**
 * Results of the operators (FR-DEC-015, ADR 0028).
 *
 * <p>A value is a {@code Long}, a {@code Double} or a {@code String}. What has no exact meaning fails: nothing is cut,
 * and no result wraps around (QR-SEC-005). No text shows a value, since it can come from the message (QR-SEC-006).
 */
final class Operations {

    /** Smallest exponent that exceeds 64 bits, whatever the base, unless this one is -1, 0 or 1. */
    private static final int LARGE_EXPONENT = 64;

    /** Not used: this class has only static methods. */
    private Operations() {
    }

    /**
     * Applies an operator to two values. The logical operators are not handled here: they may not need both.
     *
     * @param operator the operator
     * @param left value on its left
     * @param right value on its right
     * @param location place of the value on the right
     * @return the result
     */
    static Object binary(Operator operator, Object left, Object right, SourceLocation location) {
        if (left instanceof String first && right instanceof String second) {
            return texts(operator, first, second, location);
        }
        if (!(left instanceof Number first) || !(right instanceof Number second)) {
            throw wrongKind(operator, location);
        }
        return switch (operator) {
            case EQUAL, NOT_EQUAL, LESS, LESS_OR_EQUAL, GREATER, GREATER_OR_EQUAL -> compare(operator, first, second);
            default -> {
                if (first instanceof Long one && second instanceof Long two) {
                    yield integers(operator, one, two, location);
                }
                yield floats(operator, first.doubleValue(), second.doubleValue(), location);
            }
        };
    }

    /**
     * Applies an operator written before a value.
     *
     * @param operator a sign or a negation
     * @param value the value
     * @param location its place
     * @return the result
     */
    static Object unary(Operator operator, Object value, SourceLocation location) {
        if (operator == Operator.NOT) {
            return number(!isTrue(value, location));
        }
        if (operator == Operator.PLUS && value instanceof Number) {
            return value;
        }
        if (operator == Operator.MINUS && value instanceof Double number) {
            return -number;
        }
        if (operator == Operator.MINUS && value instanceof Long number) {
            // As 0 - number: only the lowest integer has no opposite.
            return integers(Operator.MINUS, 0, number, location);
        }
        if (operator == Operator.BIT_NOT && value instanceof Long number) {
            return ~number;
        }
        throw wrongKind(operator, location);
    }

    /**
     * Tells whether a condition holds.
     *
     * @param value its value
     * @param location its place
     * @return true for any number other than 0
     */
    static boolean isTrue(Object value, SourceLocation location) {
        return switch (value) {
            case Long number -> number != 0;
            case Double number -> number != 0;
            default -> throw noResult("a text is neither true nor false", location);
        };
    }

    /**
     * Gives the value of a comparison, or of a logical operator.
     *
     * @param holds true if it holds
     * @return 1 or 0
     */
    static Long number(boolean holds) {
        return holds ? 1L : 0L;
    }

    /**
     * Creates the failure of an expression that has no result (FR-DEC-026).
     *
     * @param text explanation, without any value
     * @param location its place
     * @return the failure, to be thrown
     */
    static CodecFailure noResult(String text, SourceLocation location) {
        return CodecFailure.because(ErrorCode.EVALUATION_FAILED, text).location(location).build();
    }

    /**
     * Calculates with integers.
     *
     * @param operator the operator
     * @param left first value
     * @param right second value
     * @param location place of the second value
     * @return the result
     */
    private static Long integers(Operator operator, long left, long right, SourceLocation location) {
        if (right == 0 && (operator == Operator.DIVIDE || operator == Operator.REMAINDER)
                || left == 0 && right < 0 && operator == Operator.POWER) {
            throw divisionByZero(location);
        }
        if ((operator == Operator.SHIFT_LEFT || operator == Operator.SHIFT_RIGHT)
                && (right < 0 || right >= Long.SIZE)) {
            throw noResult("a shift must be from 0 to 63 bits", location);
        }
        try {
            return switch (operator) {
                case PLUS -> Math.addExact(left, right);
                case MINUS -> Math.subtractExact(left, right);
                case MULTIPLY -> Math.multiplyExact(left, right);
                case DIVIDE -> Math.divideExact(left, right);
                case REMAINDER -> left % right;
                case POWER -> power(left, right);
                case SHIFT_LEFT -> shiftLeft(left, right);
                case SHIFT_RIGHT -> left >> right;
                case BIT_AND -> left & right;
                case BIT_XOR -> left ^ right;
                case BIT_OR -> left | right;
                default -> throw new IllegalArgumentException("not an operator on two numbers: " + operator);
            };
        } catch (ArithmeticException _) {
            throw overflow(operator, location);
        }
    }

    /**
     * Calculates a power. With a negative exponent, this is a division of 1, rounded toward 0 like the others.
     *
     * @param base the base, not 0 if the exponent is negative
     * @param exponent the exponent
     * @return the result
     */
    private static long power(long base, long exponent) {
        if (exponent < 0) {
            // Only 1 and -1 give something else than a part of 1.
            return base == 1 || base == -1 && (exponent & 1) == 0 ? 1 : base == -1 ? -1 : 0;
        }
        // A large exponent gives the same result as a smaller one of the same parity: 0, 1, -1, or an overflow.
        int equivalent = exponent < LARGE_EXPONENT ? (int) exponent : LARGE_EXPONENT + (int) (exponent & 1);
        return Math.powExact(base, equivalent);
    }

    /**
     * Shifts to the left, as a multiplication by a power of two.
     *
     * @param value the value
     * @param bits number of bits, from 0 to 63
     * @return the result
     */
    private static long shiftLeft(long value, long bits) {
        long result = value << bits;
        if (result >> bits != value) {
            throw new ArithmeticException("overflow");
        }
        return result;
    }

    /**
     * Calculates with floats.
     *
     * @param operator the operator
     * @param left first value
     * @param right second value
     * @param location place of the second value
     * @return the result
     */
    private static Double floats(Operator operator, double left, double right, SourceLocation location) {
        double result = switch (operator) {
            case PLUS -> left + right;
            case MINUS -> left - right;
            case MULTIPLY -> left * right;
            case DIVIDE -> {
                if (right == 0) {
                    throw divisionByZero(location);
                }
                yield left / right;
            }
            // The same result on every machine (QR-REL-003), which Math.pow does not promise.
            case POWER -> StrictMath.pow(left, right);
            default -> throw wrongKind(operator, location);
        };
        if (!Double.isFinite(result) && Double.isFinite(left) && Double.isFinite(right)) {
            throw noResult(quoted(operator) + " gives a result that is infinite, or not a number", location);
        }
        return result;
    }

    /**
     * Compares two numbers, without rounding any of them. NaN is different from everything, itself included.
     *
     * @param operator a comparison
     * @param left first value
     * @param right second value
     * @return 1 or 0
     */
    private static Long compare(Operator operator, Number left, Number right) {
        if (Double.isNaN(left.doubleValue()) || Double.isNaN(right.doubleValue())) {
            return number(operator == Operator.NOT_EQUAL);
        }
        return holds(operator, left instanceof Long one && right instanceof Long two
                ? Long.compare(one, two) : NumberConverter.compare(left, right));
    }

    /**
     * Calculates with texts.
     *
     * @param operator the operator
     * @param left first text
     * @param right second text
     * @param location place of the second text
     * @return a {@code String}, or 1 or 0 for a comparison
     */
    private static Object texts(Operator operator, String left, String right, SourceLocation location) {
        return switch (operator) {
            case PLUS -> left + right;
            // Not String.compareTo, which would not follow the codes of the characters above U+FFFF.
            case EQUAL, NOT_EQUAL, LESS, LESS_OR_EQUAL, GREATER, GREATER_OR_EQUAL -> holds(operator,
                    Arrays.compare(left.codePoints().toArray(), right.codePoints().toArray()));
            default -> throw wrongKind(operator, location);
        };
    }

    /**
     * Gives the value of a comparison.
     *
     * @param operator the comparison
     * @param order negative, 0 or positive, as the first value is lower, equal or higher
     * @return 1 or 0
     */
    private static Long holds(Operator operator, int order) {
        return number(switch (operator) {
            case EQUAL -> order == 0;
            case NOT_EQUAL -> order != 0;
            case LESS -> order < 0;
            case LESS_OR_EQUAL -> order <= 0;
            case GREATER -> order > 0;
            case GREATER_OR_EQUAL -> order >= 0;
            default -> throw new IllegalArgumentException("not a comparison: " + operator);
        });
    }

    /**
     * Creates the failure of a division by zero.
     *
     * @param location place of the divisor
     * @return the failure, to be thrown
     */
    private static CodecFailure divisionByZero(SourceLocation location) {
        return noResult("a division by zero has no result", location);
    }

    /**
     * Creates the failure of a value that an operator does not accept.
     *
     * @param operator the operator
     * @param location place of the value
     * @return the failure, to be thrown
     */
    private static CodecFailure wrongKind(Operator operator, SourceLocation location) {
        return noResult(quoted(operator) + " does not accept values of these kinds", location);
    }

    /**
     * Creates the failure of an integer that is too large.
     *
     * @param operator the operator
     * @param location place of the value
     * @return the failure, to be thrown
     */
    private static CodecFailure overflow(Operator operator, SourceLocation location) {
        return CodecFailure.because(ErrorCode.ARITHMETIC_OVERFLOW,
                "the result of " + quoted(operator) + " exceeds 64 bits").location(location).build();
    }

    /**
     * Shows an operator.
     *
     * @param operator the operator
     * @return its text between quotes
     */
    private static String quoted(Operator operator) {
        return "'" + operator.symbol() + "'";
    }
}
