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

import io.github.fsoaidev.wsgdcodec.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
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
     * Compares a raw value with the no-statement value (FR-DEC-007, ADR 0017).
     *
     * @param type type of the value
     * @param raw the raw value
     * @param noStatement the no-statement value: a {@code Long} or a {@code Double}
     * @return true if the field means "not provided"
     */
    public static boolean isNoStatement(BasicType type, Number raw, Number noStatement) {
        if (type.isInteger()) {
            return raw.equals(noStatement);
        }
        // Rounded as the field was, otherwise 0.1 would never match. A long is rounded once, not twice.
        double wanted = noStatement.doubleValue();
        if (type.bits() == Float.SIZE) {
            wanted = noStatement.floatValue();
        }
        // This comparison takes any NaN for equal. Adding 0 turns -0 into 0, which it would tell apart.
        return Double.compare(raw.doubleValue() + 0.0, wanted + 0.0) == 0;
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
