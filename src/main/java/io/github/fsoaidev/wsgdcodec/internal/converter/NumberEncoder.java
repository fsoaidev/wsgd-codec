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
import java.util.function.ToDoubleFunction;

/**
 * Finds the raw value of a number to write: the reverse of {@link NumberConverter}.
 *
 * <p>Calculations are exact, then rounded once to the nearest raw value (FR-ENC-008). With binary floats, 23.5
 * divided by 0.1 could otherwise give 234. A reader does round its own calculation, twice: so the neighbours of the
 * result are compared too, with the very calculation of the reader.
 */
public final class NumberEncoder {

    /** A number much larger than any finite value. */
    private static final BigDecimal FARTHEST = BigDecimal.TEN.pow(1000);

    /** Largest number of neighbours tried in each direction. The two roundings of a reader move the value less. */
    private static final int TRIED_NEIGHBOURS = 4;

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
     * @param raw the raw value
     * @param noStatement the no-statement value: a {@code Long} or a {@code Double}
     */
    public static void refuseNoStatement(Number raw, Number noStatement) {
        if (NumberConverter.isNoStatement(raw, noStatement)) {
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
        return quantum instanceof Long && offset instanceof Long ? raw.longValue()
                : nearest(type, raw.longValue(), exact(value),
                        one -> NumberConverter.transform(one, quantum, offset).doubleValue()).longValue();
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
        if (value instanceof Double number && (!Double.isFinite(number)
                || offset.doubleValue() == 0 && (number == 0 || quantum.doubleValue() == 1))) {
            // Exact: the calculation below would lose the sign of -0, and cannot take NaN.
            double raw = number / quantum.doubleValue();
            return fitted(type, raw, type.bits() == Float.SIZE ? (float) raw : raw);
        }
        BigDecimal raw = exact(value).subtract(exact(offset)).divide(exact(quantum), MathContext.DECIMAL128);
        // Each one rounds once: a float64 rounded to a float32 could be rounded twice.
        double rounded = fitted(type, 0, type.bits() == Float.SIZE ? raw.floatValue() : raw.doubleValue());
        return nearest(type, rounded, exact(value),
                one -> NumberConverter.transform(one, quantum, offset).doubleValue()).doubleValue();
    }

    /**
     * Gives the number that the map holds.
     *
     * @param value value of the map
     * @param isInteger true if the field is decoded as an integer: a float would show a mistake of the caller
     * @return a {@code BigInteger} or a {@code Double}
     */
    public static Number wanted(Object value, boolean isInteger) {
        return isInteger ? MapValue.integer(value) : MapValue.number(value);
    }

    /**
     * Finds the raw value nearest to the one that a linear transformation needs.
     *
     * @param type an integer or a float
     * @param raw the raw value needed, which the type may not hold
     * @param value value of the map, which is finite
     * @param isInteger true if the transformation gives integers
     * @param read gives the value that a reader gets, or NaN if it gets none
     * @return the raw value
     */
    public static Number nearestRaw(
            BasicType type, BigDecimal raw, Number value, boolean isInteger, ToDoubleFunction<Number> read) {
        if (type.isInteger()) {
            BigInteger whole = raw.setScale(0, RoundingMode.HALF_EVEN).toBigIntegerExact();
            if (whole.bitLength() >= Long.SIZE || !type.canHold(whole.longValue())) {
                throw MapValue.doesNotFit("the value is outside the bounds of the field");
            }
            return isInteger ? (Number) whole.longValue() : nearest(type, whole.longValue(), exact(value), read);
        }
        double rounded = fitted(type, 0, type.bits() == Float.SIZE ? raw.floatValue() : raw.doubleValue());
        Number found = nearest(type, rounded, exact(value), read);
        // Two floats are 0: the reader must get the sign of the map.
        return found.doubleValue() == 0 && Double.compare(read.applyAsDouble(-0.0), value.doubleValue()) == 0
                ? (Number) (-0.0) : found;
    }

    /**
     * Moves to a neighbour as long as a reader would get a nearer value from it.
     *
     * @param type an integer or a float
     * @param start the raw value found by the exact calculation
     * @param wanted value of the map
     * @param read gives the value that a reader gets, or NaN if it gets none
     * @return the best raw value
     */
    private static Number nearest(
            BasicType type, Number start, BigDecimal wanted, ToDoubleFunction<Number> read) {
        Number best = start;
        BigDecimal distance = distance(start, wanted, read);
        for (int direction = -1; direction <= 1; direction += 2) {
            Number next = start;
            for (int count = 0; count < TRIED_NEIGHBOURS && distance.signum() != 0; count++) {
                next = neighbour(type, next, direction);
                BigDecimal found = distance(next, wanted, read);
                if (found.compareTo(distance) < 0) {
                    best = next;
                    distance = found;
                }
            }
        }
        return best;
    }

    /**
     * Gives the next raw value.
     *
     * @param type an integer or a float
     * @param raw a raw value
     * @param direction 1 for the next higher one, -1 for the next lower one
     * @return the raw value, or the same one at the end of the type
     */
    private static Number neighbour(BasicType type, Number raw, int direction) {
        if (type.isInteger()) {
            long next = raw.longValue() + direction;
            return Long.signum(Long.compare(next, raw.longValue())) == direction && type.canHold(next) ? next : raw;
        }
        double limit = direction * Double.POSITIVE_INFINITY;
        double next = type.bits() == Float.SIZE
                ? Math.nextAfter(raw.floatValue(), limit) : Math.nextAfter(raw.doubleValue(), limit);
        return Double.isInfinite(next) ? raw : next;
    }

    /**
     * Measures how far a reader would be from the value of the map.
     *
     * @param raw a raw value
     * @param wanted value of the map
     * @param reader gives the value that a reader gets, or NaN if it gets none
     * @return the distance
     */
    private static BigDecimal distance(Number raw, BigDecimal wanted, ToDoubleFunction<Number> reader) {
        double read = reader.applyAsDouble(raw);
        // A result that overflows for the reader is farther than any other.
        BigDecimal value = !Double.isFinite(read) ? FARTHEST.multiply(new BigDecimal(read < 0 ? -1 : 1))
                : new BigDecimal(read);
        return value.subtract(wanted).abs();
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
    public static BigDecimal exact(Number number) {
        return switch (number) {
            case BigInteger integer -> new BigDecimal(integer);
            case Long integer -> BigDecimal.valueOf(integer);
            default -> new BigDecimal(number.doubleValue());
        };
    }
}
