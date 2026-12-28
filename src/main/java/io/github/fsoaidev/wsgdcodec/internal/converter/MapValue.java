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
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.failure.SafeText;
import java.math.BigInteger;

/**
 * Checks the Java types of the values given by the application (FR-ENC-011, ADR 0012). None of them is {@code null}:
 * an absent value is handled before.
 */
public final class MapValue {

    /**
     * Largest size in bits of an integer worth a calculation. Even divided by the largest quantum, a larger one fits in
     * no field, and its calculation could take very long (QR-SEC-002).
     */
    static final int LARGEST_INTEGER = 2 * Double.MAX_EXPONENT + 2;

    /** Not used: this class has only static methods. */
    private MapValue() {
    }

    /**
     * Gives an integer.
     *
     * @param value value of the map
     * @return the same number
     */
    static BigInteger integer(Object value) {
        return switch (value) {
            case BigInteger number when number.bitLength() > LARGEST_INTEGER ->
                    throw doesNotFit("the value is outside the bounds of the field");
            case BigInteger number -> number;
            case Byte _, Short _, Integer _, Long _ -> BigInteger.valueOf(((Number) value).longValue());
            default -> throw wrongType("an integer", value);
        };
    }

    /**
     * Gives an integer or a float.
     *
     * @param value value of the map
     * @return the same number: a {@code BigInteger} or a {@code Double}
     */
    static Number number(Object value) {
        return switch (value) {
            case Double number -> number;
            case Float number -> number.doubleValue();
            case BigInteger _, Byte _, Short _, Integer _, Long _ -> integer(value);
            default -> throw wrongType("a number", value);
        };
    }

    /**
     * Gives the bit of a boolean.
     *
     * @param value value of the map
     * @return 1 for true, 0 for false
     */
    public static long flag(Object value) {
        if (value instanceof Boolean flag) {
            return flag ? 1 : 0;
        }
        throw wrongType("a Boolean", value);
    }

    /**
     * Gives a text.
     *
     * @param value value of the map
     * @return the text
     */
    static String text(Object value) {
        if (value instanceof String text) {
            return text;
        }
        throw wrongType("a String", value);
    }

    /**
     * Gives raw data.
     *
     * @param value value of the map
     * @param size size of the field in bytes
     * @return the array of the map, not a copy
     */
    public static byte[] bytes(Object value, long size) {
        if (!(value instanceof byte[] bytes)) {
            throw wrongType("a byte[]", value);
        }
        if (bytes.length != size) {
            throw doesNotFit("the array has " + bytes.length + " bytes, and the field has " + size);
        }
        return bytes;
    }

    /**
     * Creates the failure of a value that a field cannot hold (FR-ENC-009).
     *
     * @param text explanation, without the value itself (QR-SEC-006)
     * @return the failure, to be thrown
     */
    static CodecFailure doesNotFit(String text) {
        return CodecFailure.because(ErrorCode.VALUE_DOES_NOT_FIT, text).build();
    }

    /**
     * Creates the failure of a wrong type.
     *
     * @param expected the types accepted, as a noun
     * @param value the value
     * @return the failure, to be thrown
     */
    static CodecFailure wrongType(String expected, Object value) {
        return CodecFailure.because(ErrorCode.WRONG_VALUE_TYPE,
                "the field needs " + expected + ", not a " + SafeText.of(value.getClass().getTypeName())).build();
    }
}
