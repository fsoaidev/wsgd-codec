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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.testing.Generators;
import io.github.fsoaidev.wsgdcodec.testing.PropertyRunner;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests of {@link NumberConverter} (FR-DEC-002, FR-DEC-007, FR-DEC-008, FR-DEC-009, FR-MAP-008, ADR 0012, ADR 0017).
 */
class NumberConverterTest {

    /**
     * Integers keep their value, at the limits of each type. Expected values worked out by hand.
     *
     * @param type name of the type
     * @param bits its bits, in hexadecimal
     * @param expected the value
     */
    @ParameterizedTest
    @CsvSource({
        "int2, 1, 1", "int2, 2, -2", "int2, 3, -1", "int8, 7F, 127", "int8, 80, -128", "int8, FF, -1", "schar, FE, -2",
        "int12, 7FF, 2047", "int12, 800, -2048", "int32, 7FFFFFFF, 2147483647", "int32, 80000000, -2147483648",
        "int40, FFFFFFFFFF, -1", "int48, 800000000000, -140737488355328",
        "int64, 7FFFFFFFFFFFFFFF, 9223372036854775807",
        "int64, 8000000000000000, -9223372036854775808", "int64, FFFFFFFFFFFFFFFF, -1", "uint1, 1, 1", "uint8, FF, 255",
        "uchar, 80, 128", "uint32, FFFFFFFF, 4294967295", "uint48, FFFFFFFFFFFF, 281474976710655"})
    void readsIntegers(String type, String bits, Long expected) {
        assertEquals(expected, NumberConverter.rawValue(typeOf(type), Long.parseUnsignedLong(bits, 16)));
    }

    /**
     * Floats follow IEEE 754.
     *
     * @param type name of the type
     * @param bits its bits, in hexadecimal
     * @param expected the value
     */
    @ParameterizedTest
    @CsvSource({
        "float32, 3F800000, 1.0", "float32, C0490FDB, -3.1415927410125732", "float32, 7F800000, Infinity",
        "float32, 00000001, 1.401298464324817E-45", "float32, 80000000, -0.0", "float32, 7FC00000, NaN",
        "float64, 3FF8000000000000, 1.5", "float64, FFF0000000000000, -Infinity",
        "float64, 0000000000000001, 4.9E-324"})
    void readsFloats(String type, String bits, Double expected) {
        assertEquals(expected, NumberConverter.rawValue(typeOf(type), Long.parseUnsignedLong(bits, 16)));
    }

    /** The sign of any size is the one given by its first bit. */
    @Test
    void agreesWithNaiveSign() {
        PropertyRunner.forAll(random -> new long[] {random.nextLong(), 1 + random.nextInt(64)}, value -> {
            int size = (int) value[1];
            BigInteger bits = new BigInteger(Long.toUnsignedString(value[0]))
                    .mod(BigInteger.ONE.shiftLeft(size));
            BigInteger expected = bits.testBit(size - 1) ? bits.subtract(BigInteger.ONE.shiftLeft(size)) : bits;
            assertEquals(expected.longValueExact(), NumberConverter.signed(bits.longValue(), size));
        });
    }

    /** Only 0 is false, and only 1 is an ordinary true (AMB-03). */
    @Test
    void readsBooleans() {
        assertEquals(new Converted(false, List.of()), NumberConverter.booleanValue(0));
        assertEquals(new Converted(true, List.of()), NumberConverter.booleanValue(1));
        Converted unusual = new Converted(true, List.of(DiagnosticCode.UNUSUAL_BOOLEAN));
        assertEquals(unusual, NumberConverter.booleanValue(2));
        assertEquals(unusual, NumberConverter.booleanValue(0xFFFFFFFFL));
    }

    /**
     * The no-statement value is compared with the raw value, and nothing is rounded (AMB-07).
     *
     * @param raw the raw value
     * @param noStatement the no-statement value
     * @param expected true if they match
     */
    @ParameterizedTest
    @CsvSource({
        "65535, 65535, true", "65535, 65534, false", "-1, -1, true", "-1, 255, false", "2, 2.0, true", "2, 2.5, false",
        "9007199254740993, 9007199254740992, false", "1.5, 1.5, true", "1.5, 1.25, false",
        "0.10000000149011612, 0.1, false", "2.0, 2, true", "-0.0, 0, true", "0.0, -0.0, true",
        "1.0, NaN, false", "NaN, 1.0, false", "1.6777216E7, 16777217, false"})
    void comparesNoStatement(String raw, String noStatement, boolean expected) {
        assertEquals(expected, NumberConverter.isNoStatement(numberOf(raw), numberOf(noStatement)));
    }

    /**
     * A no-statement value that no field holds is found before any message (FR-DSC-010).
     *
     * @param type name of the type
     * @param value the value
     * @param expected true if a field can hold it
     */
    @ParameterizedTest
    @CsvSource({
        "uint8, 0, true", "uint8, 255, true", "uint8, 256, false", "uint8, -1, false", "uint8, 2.0, true",
        "uint8, 2.5, false", "int8, -128, true", "int8, 128, false", "int64, 9.3E18, false", "float32, 2.5, true",
        "float32, 0.1, false", "float32, 16777216, true", "float32, 16777217, false", "float64, 0.1, true"})
    void knowsWhatAFieldHolds(String type, String value, boolean expected) {
        assertEquals(expected, NumberConverter.canHold(typeOf(type), numberOf(value)));
    }

    /** Every integer that a type can hold is found again from its bits. */
    @Test
    void findsEveryIntegerAgain() {
        for (int bits : new int[] {2, 7, 31, 32, 40, 48, 64}) {
            long largest = -1L >>> Long.SIZE - bits + 1;
            BasicType type = new BasicType(BasicType.Kind.SIGNED, bits);
            long mask = -1L >>> Long.SIZE - bits;
            PropertyRunner.forAll(Generators.longs(-largest - 1, largest),
                    value -> assertEquals(value, NumberConverter.rawValue(type, value & mask)));
        }
    }

    /**
     * Two numbers are compared without rounding.
     *
     * @param first a number
     * @param second another one
     * @param expected sign of the comparison
     */
    @ParameterizedTest
    @CsvSource({"1, 2, -1", "2, 2.0, 0", "2.0, 2, 0", "2.5, 2, 1", "0.0, -0.0, 0",
        "9007199254740993, 9007199254740992.0, 1", "9223372036854775807, 9223372036854775808.0, -1",
        "NaN, 1, 1", "1, Infinity, -1", "-Infinity, -9223372036854775808, -1", "Infinity, Infinity, 0"})
    void comparesNumbers(String first, String second, int expected) {
        assertEquals(expected, Integer.signum(NumberConverter.compare(numberOf(first), numberOf(second))));
    }

    /** Three integers give an exact integer. Any other number gives a float. */
    @Test
    void transformsNumbers() {
        assertEquals(9007199254740995L, NumberConverter.transform(9007199254740993L, 1L, 2L));
        assertEquals(-9223372036854775807L, NumberConverter.transform(Long.MAX_VALUE, -1L, 0L));
        assertEquals(7.0, NumberConverter.transform(2L, 3.0, 1L));
        assertEquals(7.0, NumberConverter.transform(2L, 3L, 1.0));
        assertEquals(7.0, NumberConverter.transform(2.0, 3L, 1L));
        assertEquals(-0.0, NumberConverter.transform(-0.0, 2L, 0L));
        assertEquals(0.0, NumberConverter.transform(-0.0, -2.0, -0.0));
        assertEquals(1.0, NumberConverter.transform(-0.0, 2L, 1L));
        assertEquals(ErrorCode.ARITHMETIC_OVERFLOW, assertThrows(CodecFailure.class,
                () -> NumberConverter.transform(Long.MIN_VALUE, -1L, 0L)).code());
        assertEquals(ErrorCode.ARITHMETIC_OVERFLOW, assertThrows(CodecFailure.class,
                () -> NumberConverter.transform(Long.MIN_VALUE, 1L, -1L)).code());
    }

    /** Other types have no number. */
    @Test
    void refusesOtherTypes() {
        BasicType text = typeOf("string");
        assertThrows(IllegalArgumentException.class, () -> NumberConverter.rawValue(text, 0));
    }

    /**
     * Finds a type.
     *
     * @param name its name
     * @return the type
     */
    private static BasicType typeOf(String name) {
        return BasicType.of(name).orElseThrow();
    }

    /**
     * Reads a number.
     *
     * @param text the number
     * @return a {@code Long}, or a {@code Double} if it has a point
     */
    private static Number numberOf(String text) {
        return text.matches("-?\\d+") ? (Number) Long.valueOf(text) : (Number) Double.valueOf(text);
    }
}
