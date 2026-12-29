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

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.testing.PropertyRunner;
import java.math.BigInteger;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/**
 * Compares the results of random expressions with those of a simple calculation, which has no limit of size and checks
 * each result (FR-DEC-015, FR-DEC-026, QR-SEC-005).
 */
class ExpressionPropertyTest {

    /** Operators on two integers. */
    private static final List<String> OPERATORS = List.of("+", "-", "*", "/", "%", "**", "<<", ">>", "&", "^", "|",
            "==", "!=", "<", "<=", ">", ">=", "&&", "||");

    /** Operators whose right side is a small number, most of the time. */
    private static final List<String> SMALL_RIGHT = List.of("**", "<<", ">>");

    /** Integers near which the faults hide. */
    private static final long[] CORNERS = {
            0, 1, -1, 2, 3, 10, 63, 64, Integer.MAX_VALUE, 1L << 32, 3_037_000_500L, Long.MAX_VALUE, Long.MIN_VALUE,
            Long.MIN_VALUE + 1
    };

    /**
     * Expression with its result.
     *
     * @param text the expression
     * @param result the result, or the code of the failure
     */
    private record Sample(String text, Object result) {
    }

    /** Every random expression gives the result of the reference, or the same failure. */
    @Test
    void agreesWithTheReference() {
        PropertyRunner.forAll(random -> sample(random, 4), sample -> {
            Object actual;
            try {
                actual = new ExpressionEvaluator(_ -> Optional.empty(), (_, _) -> 0L,
                        new LimitGuard(CodecOptions.defaults())).evaluate(Expressions.parse(sample.text()));
            } catch (CodecFailure failure) {
                actual = failure.code();
            }
            Object expected = sample.result() instanceof BigInteger number ? number.longValueExact() : sample.result();
            assertEquals(expected, actual, sample.text());
        });
    }

    /**
     * Makes an expression, and calculates it.
     *
     * @param random source of the choices
     * @param depth largest number of operators one inside the other
     * @return the expression
     */
    private static Sample sample(RandomGenerator random, int depth) {
        int form = depth == 0 ? 0 : random.nextInt(8);
        if (form == 0) {
            long value = switch (random.nextInt(3)) {
                case 0 -> CORNERS[random.nextInt(CORNERS.length)];
                case 1 -> random.nextLong(-20, 20);
                default -> random.nextLong();
            };
            return new Sample(Long.toString(value), BigInteger.valueOf(value));
        }
        if (form == 1) {
            String sign = List.of("-", "+", "~", "!").get(random.nextInt(4));
            Sample operand = sample(random, depth - 1);
            return new Sample(sign + "(" + operand.text() + ")", unary(sign, operand.result()));
        }
        if (form == 2) {
            Sample condition = sample(random, depth - 1);
            Sample first = sample(random, depth - 1);
            Sample second = sample(random, depth - 1);
            return new Sample("(" + condition.text() + ") ? (" + first.text() + ") : (" + second.text() + ")",
                    !(condition.result() instanceof BigInteger value) ? condition.result()
                            : value.signum() != 0 ? first.result() : second.result());
        }
        String operator = OPERATORS.get(random.nextInt(OPERATORS.size()));
        Sample left = sample(random, depth - 1);
        Sample right = sample(random, depth - 1);
        if (SMALL_RIGHT.contains(operator)) {
            long small = random.nextLong(-3, 67);
            right = new Sample(Long.toString(small), BigInteger.valueOf(small));
        }
        return new Sample("(" + left.text() + ") " + operator + " (" + right.text() + ")",
                binary(operator, left.result(), right.result()));
    }

    /**
     * Applies a sign.
     *
     * @param sign the sign
     * @param operand the value, or the code of its failure
     * @return the result, or the code of the failure
     */
    private static Object unary(String sign, Object operand) {
        if (!(operand instanceof BigInteger value)) {
            return operand;
        }
        return switch (sign) {
            case "-" -> checked(value.negate());
            case "~" -> value.not();
            case "!" -> number(value.signum() == 0);
            default -> value;
        };
    }

    /**
     * Applies an operator.
     *
     * @param operator the operator
     * @param left first value, or the code of its failure
     * @param right second value, or the code of its failure
     * @return the result, or the code of the failure
     */
    private static Object binary(String operator, Object left, Object right) {
        if (!(left instanceof BigInteger first)) {
            return left;
        }
        if (operator.equals("&&") && first.signum() == 0 || operator.equals("||") && first.signum() != 0) {
            return number(first.signum() != 0);
        }
        if (!(right instanceof BigInteger second)) {
            return right;
        }
        boolean isShift = operator.equals("<<") || operator.equals(">>");
        if (isShift && (second.signum() < 0 || second.intValue() > 63)
                || second.signum() == 0 && (operator.equals("/") || operator.equals("%"))) {
            return ErrorCode.EVALUATION_FAILED;
        }
        if (operator.equals("**") && second.signum() < 0) {
            // A division of 1, rounded toward 0.
            return first.signum() == 0 ? ErrorCode.EVALUATION_FAILED
                    : BigInteger.ONE.divide(first.pow(-second.intValueExact()));
        }
        return switch (operator) {
            case "+" -> checked(first.add(second));
            case "-" -> checked(first.subtract(second));
            case "*" -> checked(first.multiply(second));
            case "/" -> checked(first.divide(second));
            case "%" -> first.remainder(second);
            case "**" -> checked(first.pow(second.intValueExact()));
            case "<<" -> checked(first.shiftLeft(second.intValueExact()));
            case ">>" -> first.shiftRight(second.intValueExact());
            case "&" -> first.and(second);
            case "^" -> first.xor(second);
            case "|" -> first.or(second);
            case "==" -> number(first.compareTo(second) == 0);
            case "!=" -> number(first.compareTo(second) != 0);
            case "<" -> number(first.compareTo(second) < 0);
            case "<=" -> number(first.compareTo(second) <= 0);
            case ">" -> number(first.compareTo(second) > 0);
            case ">=" -> number(first.compareTo(second) >= 0);
            default -> number(second.signum() != 0);
        };
    }

    /**
     * Checks the size of a result.
     *
     * @param value the result
     * @return the same, or the code of an overflow
     */
    private static Object checked(BigInteger value) {
        return value.bitLength() < Long.SIZE ? value : ErrorCode.ARITHMETIC_OVERFLOW;
    }

    /**
     * Gives the value of a comparison.
     *
     * @param holds true if it holds
     * @return 1 or 0
     */
    private static BigInteger number(boolean holds) {
        return holds ? BigInteger.ONE : BigInteger.ZERO;
    }
}
