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
package io.github.fsoaidev.wsgdcodec.internal.converter;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import java.math.BigDecimal;
import java.util.List;

/**
 * Turns the bits of a number or of a boolean into a Java value (ADR 0012).
 */
public final class NumberConverter {

    /** Not used: this class has only static methods. */
    private NumberConverter() {
    }

    /**
     * Gives the value of a number, before any transformation.
     *
     * @param type an integer or a float
     * @param bits its bits, as an unsigned number
     * @return a {@code Long} for an integer, a {@code Double} for a float
     */
    public static Number rawValue(BasicType type, long bits) {
        return switch (type.kind()) {
            case SIGNED -> signed(bits, type.bits());
            case UNSIGNED -> bits;
            case FLOAT -> type.bits() == Float.SIZE
                    ? (double) Float.intBitsToFloat((int) bits) : Double.longBitsToDouble(bits);
            default -> throw new IllegalArgumentException("not a number: " + type.kind());
        };
    }

    /**
     * Gives the value of a boolean. Any number other than 0 is true (AMB-03).
     *
     * @param bits its bits, as an unsigned number
     * @return the value, with a remark if the number is neither 0 nor 1
     */
    public static Converted booleanValue(long bits) {
        return bits == 0 || bits == 1
                ? Converted.of(bits == 1)
                : new Converted(true, List.of(DiagnosticCode.UNUSUAL_BOOLEAN));
    }

    /**
     * Compares a raw value with the no-statement value (FR-DEC-007, ADR 0017). Nothing is rounded: a float of 32 bits
     * is never equal to 0.1, which it cannot hold (AMB-07).
     *
     * @param raw the raw value
     * @param noStatement the no-statement value: a {@code Long} or a {@code Double}
     * @return true if the field means "not provided"
     */
    public static boolean isNoStatement(Number raw, Number noStatement) {
        // Adding 0 turns -0 into 0, which this comparison would tell apart.
        return raw instanceof Long ? compare(raw, noStatement) == 0
                : Double.compare(raw.doubleValue() + 0.0, noStatement.doubleValue() + 0.0) == 0;
    }

    /**
     * Tells whether a field can hold a value exactly.
     *
     * @param type an integer or a float
     * @param value a {@code Long} or a {@code Double}
     * @return true if one raw value is equal to it
     */
    public static boolean canHold(BasicType type, Number value) {
        if (type.isInteger()) {
            long whole = value.longValue();
            return compare(value, whole) == 0 && type.canHold(whole);
        }
        return type.bits() > Float.SIZE || compare(value, (double) value.floatValue()) == 0;
    }

    /**
     * Applies a quantum and an offset (FR-DEC-008): {@code raw * quantum + offset}.
     *
     * @param raw the raw value
     * @param quantum the quantum
     * @param offset the offset
     * @return a {@code Long} if the three numbers are integers, otherwise a {@code Double} (ADR 0012)
     */
    public static Number transform(Number raw, Number quantum, Number offset) {
        if (raw instanceof Long value && quantum instanceof Long factor && offset instanceof Long added) {
            try {
                return Math.addExact(Math.multiplyExact(value, factor), added);
            } catch (ArithmeticException _) {
                throw CodecFailure.because(ErrorCode.ARITHMETIC_OVERFLOW,
                        "the quantum and the offset give more than 64 bits").build();
            }
        }
        double product = raw.doubleValue() * quantum.doubleValue();
        // Adding 0 would turn -0 into 0: encoding could not find the sign again.
        return offset.doubleValue() == 0 ? product : product + offset.doubleValue();
    }

    /**
     * Compares two numbers without rounding any of them.
     *
     * @param first a {@code Long} or a {@code Double}
     * @param second another one
     * @return a negative number, 0 or a positive number, as {@link Comparable} does; NaN is the highest number
     */
    public static int compare(Number first, Number second) {
        if (Double.isFinite(first.doubleValue()) && Double.isFinite(second.doubleValue())) {
            return exact(first).compareTo(exact(second));
        }
        return Double.compare(first.doubleValue(), second.doubleValue());
    }

    /**
     * Gives the exact value of a number.
     *
     * @param number a finite number
     * @return the same value
     */
    private static BigDecimal exact(Number number) {
        return number instanceof Long value ? BigDecimal.valueOf(value) : new BigDecimal(number.doubleValue());
    }

    /**
     * Gives the signed value of some bits.
     *
     * @param bits the bits, as an unsigned number
     * @param size their number, from 1 to 64
     * @return the value in two's complement
     */
    static long signed(long bits, int size) {
        int unused = Long.SIZE - size;
        return bits << unused >> unused;
    }
}
