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

import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Finds the raw value of a number to write: the reverse of {@link NumberConverter}.
 *
 * <p>Calculations are exact, then rounded once to the nearest raw value (FR-ENC-008). With binary floats, 23.5
 * divided by 0.1 could otherwise give 234.
 */
public final class NumberEncoder {

    /** Not used: this class has only static methods. */
    private NumberEncoder() {
    }

    /**
     * Finds the raw value whose decoded value is the nearest to a value of the map. Between two raw integers at the
     * same distance, the even one is taken.
     *
     * @param type an integer or a float
     * @param value value of the map
     * @param quantum the quantum, not 0: a {@code Long} or a {@code Double}
     * @param offset the offset: a {@code Long} or a {@code Double}
     * @return a {@code Long} for an integer type, a {@code Double} for a float, as
     *     {@link NumberConverter#rawValue} gives them
     */
    public static Number rawValue(BasicType type, Object value, Number quantum, Number offset) {
        if (!type.isInteger()) {
            return rawFloat(type, MapValue.number(value), quantum, offset);
        }
        // Such a field is decoded as an integer: a float would show a mistake of the caller (ADR 0012).
        boolean isInteger = quantum instanceof Long && offset instanceof Long;
        return rawInteger(type, isInteger ? MapValue.integer(value) : MapValue.number(value), quantum, offset);
    }

    /**
     * Gives the bits of a raw value.
     *
     * @param type an integer or a float
     * @param raw the raw value, which the type can hold: a {@code Long} for an integer type, a {@code Double} for a
     *     float
     * @return its bits. Those above the size of the type have no meaning
     */
    public static long bits(BasicType type, Number raw) {
        if (type.isInteger()) {
            return raw.longValue();
        }
        return type.bits() == Float.SIZE
                ? Float.floatToRawIntBits(raw.floatValue()) : Double.doubleToRawLongBits(raw.doubleValue());
    }

    /**
     * Refuses a value that a reader would take for "not provided". The caller gives {@code null} to say so.
     *
     * @param type an integer or a float
     * @param raw the raw value
     * @param noStatement the no-statement value: a {@code Long} or a {@code Double}
     */
    public static void refuseNoStatement(BasicType type, Number raw, Number noStatement) {
        if (NumberConverter.isNoStatement(type, raw, noStatement)) {
            throw MapValue.doesNotFit("the value is written as the no-statement value, which is read as null");
        }
    }

    /**
     * Finds a raw integer.
     *
     * @param type the integer type
     * @param value a {@code BigInteger} or a {@code Double}
     * @param quantum the quantum
     * @param offset the offset
     * @return the raw value
     */
    private static Long rawInteger(BasicType type, Number value, Number quantum, Number offset) {
        if (!Double.isFinite(value.doubleValue()) && value instanceof Double) {
            throw MapValue.doesNotFit("an integer field cannot hold NaN nor an infinite value");
        }
        BigInteger raw = exact(value).subtract(exact(offset))
                .divide(exact(quantum), 0, RoundingMode.HALF_EVEN).toBigIntegerExact();
        if (raw.bitLength() >= Long.SIZE || !type.canHold(raw.longValue())) {
            throw MapValue.doesNotFit("the value is outside the bounds of the field");
        }
        return raw.longValue();
    }

    /**
     * Finds a raw float.
     *
     * @param type the float type
     * @param value a {@code BigInteger} or a {@code Double}
     * @param quantum the quantum
     * @param offset the offset
     * @return the raw value, rounded to the size of the type
     */
    private static Double rawFloat(BasicType type, Number value, Number quantum, Number offset) {
        boolean isTransformed = quantum.doubleValue() != 1 || offset.doubleValue() != 0;
        if (value instanceof Double number && (!isTransformed || !Double.isFinite(number))) {
            // Exact: the calculation below would lose the sign of -0, and cannot take NaN.
            double raw = isTransformed ? number / quantum.doubleValue() : number;
            return fitted(type, raw, type.bits() == Float.SIZE ? (float) raw : raw);
        }
        BigDecimal raw = exact(value).subtract(exact(offset)).divide(exact(quantum), MathContext.DECIMAL128);
        // Each one rounds once: a float64 rounded to a float32 could be rounded twice.
        return fitted(type, 0, type.bits() == Float.SIZE ? raw.floatValue() : raw.doubleValue());
    }

    /**
     * Refuses a float that became infinite.
     *
     * @param type its type
     * @param wanted the value before it was rounded, or 0 for a finite one
     * @param raw the value once rounded
     * @return the raw value
     */
    private static Double fitted(BasicType type, double wanted, double raw) {
        if (Double.isInfinite(raw) && !Double.isInfinite(wanted)) {
            throw MapValue.doesNotFit("the value is too large for a float of " + type.bits() + " bits");
        }
        return raw;
    }

    /**
     * Gives the exact value of a number.
     *
     * @param number a {@code BigInteger}, a {@code Long} or a finite {@code Double}
     * @return the same value
     */
    private static BigDecimal exact(Number number) {
        return switch (number) {
            case BigInteger integer -> new BigDecimal(integer);
            case Long integer -> BigDecimal.valueOf(integer);
            default -> new BigDecimal(number.doubleValue());
        };
    }
}
