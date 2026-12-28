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
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.testing.PropertyRunner;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests of {@link NumberEncoder} (FR-ENC-003, FR-ENC-008, FR-ENC-009, FR-ENC-011, QR-SEC-006, ADR 0012).
 */
class NumberEncoderTest {

    /** Numbers written with a type, a quantum and an offset. */
    private record Case(String type, long raw, Number quantum, Number offset) {
    }

    /**
     * One value at each bound of a type is accepted, and the next one is refused. Bits worked out by hand.
     *
     * @param type name of the type
     * @param minimum its lowest value
     * @param lowest bits of this value
     * @param maximum its highest value
     * @param highest bits of this value
     */
    @ParameterizedTest
    @CsvSource({
        "uint1, 0, 0, 1, 1", "uint3, 0, 0, 7, 7", "int2, -2, 2, 1, 1",
        "int8, -128, 80, 127, 7F", "uint8, 0, 0, 255, FF",
        "schar, -128, 80, 127, 7F", "uchar, 0, 0, 255, FF", "int12, -2048, 800, 2047, 7FF", "uint16, 0, 0, 65535, FFFF",
        "int24, -8388608, 800000, 8388607, 7FFFFF", "uint32, 0, 0, 4294967295, FFFFFFFF",
        "int32, -2147483648, 80000000, 2147483647, 7FFFFFFF", "uint40, 0, 0, 1099511627775, FFFFFFFFFF",
        "int40, -549755813888, 8000000000, 549755813887, 7FFFFFFFFF",
        "uint48, 0, 0, 281474976710655, FFFFFFFFFFFF",
        "int48, -140737488355328, 800000000000, 140737488355327, 7FFFFFFFFFFF",
        "int64, -9223372036854775808, 8000000000000000, 9223372036854775807, 7FFFFFFFFFFFFFFF"})
    void acceptsTheBounds(
            String type, BigInteger minimum, String lowest, BigInteger maximum, String highest) {
        BasicType basic = typeOf(type);
        long mask = basic.bits() == 64 ? -1 : (1L << basic.bits()) - 1;
        assertEquals(Long.parseUnsignedLong(lowest, 16), NumberEncoder.bits(basic, plain(type, minimum)) & mask);
        assertEquals(Long.parseUnsignedLong(highest, 16), NumberEncoder.bits(basic, plain(type, maximum)) & mask);
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, () -> plain(type, minimum.subtract(BigInteger.ONE)));
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, () -> plain(type, maximum.add(BigInteger.ONE)));
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, () -> plain(type, maximum.shiftLeft(64).add(BigInteger.ONE)));
    }

    /** Every integer type of Java is accepted, and floats only where decoding gives one (ADR 0012). */
    @Test
    void checksJavaTypes() {
        for (Object value : List.of((byte) 5, (short) 5, 5, 5L, BigInteger.valueOf(5))) {
            assertEquals(5L, plain("uint8", value));
            assertEquals(5.0, plain("float32", value));
            assertEquals(10L, NumberEncoder.rawValue(typeOf("uint8"), value, 0.5, 0L));
            assertEquals(4L, NumberEncoder.rawValue(typeOf("uint8"), value, 1L, 1.0));
        }
        for (Object value : List.of(5.0f, 5.0)) {
            assertEquals(5.0, plain("float64", value));
            assertEquals(10L, NumberEncoder.rawValue(typeOf("uint8"), value, 0.5, 0L));
            CodecFailure failure = assertRefused(ErrorCode.WRONG_VALUE_TYPE, () -> plain("uint8", value));
            assertEquals("the field needs an integer, not a " + value.getClass().getName(), failure.getMessage());
        }
        for (Object value : List.of("5", true, 'a', new byte[0], BigDecimal.ONE)) {
            assertRefused(ErrorCode.WRONG_VALUE_TYPE, () -> plain("int64", value));
            CodecFailure failure = assertRefused(ErrorCode.WRONG_VALUE_TYPE, () -> plain("float64", value));
            assertEquals("the field needs a number, not a " + value.getClass().getTypeName(), failure.getMessage());
        }
    }

    /**
     * The nearest raw integer is taken, and the even one at equal distance. Expected values worked out by hand.
     *
     * @param type name of the type
     * @param value value of the map
     * @param quantum the quantum
     * @param offset the offset
     * @param expected the raw value
     */
    @ParameterizedTest
    @CsvSource({
        "uint16, 23.5, 0.1, 0, 235", "uint16, 23.54, 0.1, 0, 235", "uint16, 23.56, 0.1, 0, 236",
        "uint16, 0.30000000000000004, 0.1, 0, 3", "int8, -40, 0.5, -40, 0", "int8, -45, 0.5, -40, -10",
        "uint8, 1.25, 0.5, 0, 2", "uint8, 1.75, 0.5, 0, 4", "int8, -1.25, 0.5, 0, -2", "int8, -0.25, 0.5, 0, 0",
        "uint8, 7, 2, 3, 2", "uint8, 8, 2, 3, 2", "uint8, 10, 2, 3, 4", "int8, 7, -2, 3, -2",
        "uint8, 127.7, 0.5, 0, 255",
        "uint8, -0.2, 0.5, 0, 0", "int64, 9223372036854775807, 1, 0, 9223372036854775807",
        "int64, 9223372036854775807, 2, 1, 4611686018427387903", "int64, 9007199254740993, 1, 0.0, 9007199254740993"})
    void takesTheNearestRawInteger(String type, String value, String quantum, String offset, long expected) {
        assertEquals(expected, NumberEncoder.rawValue(
                typeOf(type), numberOf(value), numberOf(quantum), numberOf(offset)));
    }

    /**
     * A value whose nearest raw integer is outside the type is refused.
     *
     * @param value value of the map
     */
    @ParameterizedTest
    @CsvSource({"127.8", "-0.3", "1e300", "-1e300", "NaN", "Infinity", "-Infinity"})
    void refusesValuesThatDoNotFit(double value) {
        CodecFailure failure = assertRefused(ErrorCode.VALUE_DOES_NOT_FIT,
                () -> NumberEncoder.rawValue(typeOf("uint8"), value, 0.5, 0L));
        assertTrue(!failure.getMessage().contains("127") && !failure.getMessage().contains("300"));
    }

    /**
     * Floats keep every bit, unless they need rounding. Bits of IEEE 754 worked out by hand.
     *
     * @param type name of the type
     * @param value value of the map
     * @param quantum the quantum
     * @param offset the offset
     * @param expected the bits, in hexadecimal
     */
    @ParameterizedTest
    @CsvSource({
        "float32, 1.5, 1, 0, 3FC00000", "float32, -0.0, 1, 0, 80000000", "float32, -0.0, 2, 0, 80000000",
        "float32, 0.0, -2, 0, 80000000", "float32, 0.1, 1, 0, 3DCCCCCD",
        "float32, NaN, 1, 0, 7FC00000", "float32, -Infinity, 1, 0, FF800000", "float32, 4.0, 2, 1, 3FC00000",
        "float32, 1e-60, 1, 0, 0", "float32, 16777217, 1, 0, 4B800000", "float32, Infinity, -2, 0, FF800000",
        "float32, NaN, 2, 0, 7FC00000", "float64, 1.5, 1, 0, 3FF8000000000000", "float64, 4, 2, 1, 3FF8000000000000",
        "float64, 4.0, 2.0, 1.0, 3FF8000000000000", "float64, -0.0, 1.0, 0.0, 8000000000000000",
        "float64, 9007199254740993, 1, 0, 4340000000000000", "float64, 2.5, 1, 1, 3FF8000000000000",
        "float64, 3.0, 2, 0, 3FF8000000000000"})
    void writesFloats(String type, String value, String quantum, String offset, String expected) {
        BasicType basic = typeOf(type);
        long bits = NumberEncoder.bits(basic,
                NumberEncoder.rawValue(basic, numberOf(value), numberOf(quantum), numberOf(offset)));
        assertEquals(Long.parseUnsignedLong(expected, 16), basic.bits() == 32 ? bits & 0xFFFFFFFFL : bits);
    }

    /** A finite number never becomes infinite. */
    @Test
    void refusesFloatsThatAreTooLarge() {
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, () -> plain("float32", 1e39));
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, () -> plain("float32", BigInteger.TEN.pow(39)));
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, () -> plain("float64", BigInteger.TEN.pow(309)));
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT,
                () -> NumberEncoder.rawValue(typeOf("float64"), 1e300, 1e-300, 0L));
        assertEquals(1e38f, plain("float32", 1e38).floatValue());
    }

    /**
     * A reader rounds twice. Its own calculation decides between neighbours, up to the ends of the type.
     *
     * @param name name of the type
     * @param quantum the quantum
     * @param offset the offset
     */
    @ParameterizedTest
    @CsvSource({"float64, 3.0, 0.1", "float64, 0.1, 0.0", "float64, -7.3, 1e-3", "float32, 0.1, 0.3",
        "float32, 1e-3, 5.0", "int48, 0.1, 0.7", "uint48, 1e-3, -0.1", "int64, 0.1, 0.0"})
    void findsWhatAReaderGets(String name, double quantum, double offset) {
        BasicType type = BasicType.of(name).orElseThrow();
        Random random = new Random(42);
        for (int i = 0; i < 2000; i++) {
            long bits = random.nextLong();
            Number raw = NumberConverter.rawValue(type, bits & -1L >>> Long.SIZE - type.bits());
            Number value = NumberConverter.transform(raw, quantum, offset);
            if (Double.isFinite(value.doubleValue())) {
                Number found = NumberEncoder.rawValue(type, value, quantum, offset);
                assertEquals(value, NumberConverter.transform(found, quantum, offset), () -> "raw value " + raw);
            }
        }
    }

    /** At the ends of a type, there is no neighbour on one side. */
    @Test
    void staysInsideTheType() {
        BasicType small = BasicType.of("uint8").orElseThrow();
        assertEquals(255L, NumberEncoder.rawValue(small, 25.54, 0.1, 0L));
        assertEquals(0L, NumberEncoder.rawValue(small, -0.04, 0.1, 0L));
        BasicType large = BasicType.of("int64").orElseThrow();
        assertEquals(Long.MIN_VALUE, NumberEncoder.rawValue(large, -0x1p63, 1.0, 0L));
        BasicType real = BasicType.of("float32").orElseThrow();
        assertEquals((double) Float.MAX_VALUE,
                NumberEncoder.rawValue(real, Float.MAX_VALUE * 0.1 * 1.00000001, 0.1, 0L));
    }

    /** Decoding then encoding gives every raw value of 8 bits back (FR-ENC-008). */
    @Test
    void givesEveryRawValueBack() {
        Number[][] transformations = {{1L, 0L}, {2L, 3L}, {-3L, 7L}, {0.1, 0L}, {0.1, -40L}, {1L, 0.3}, {-0.7, 12.25},
            {1e-9, 5L}, {1e9, 1e-3}};
        for (String type : new String[] {"uint8", "int8"}) {
            for (Number[] one : transformations) {
                for (long bits = 0; bits < 256; bits++) {
                    Number raw = NumberConverter.rawValue(typeOf(type), bits);
                    Number decoded = NumberConverter.transform(raw, one[0], one[1]);
                    assertEquals(raw, NumberEncoder.rawValue(typeOf(type), decoded, one[0], one[1]));
                }
            }
        }
    }

    /** No other raw value is nearer, for integers of any size up to 48 bits. */
    @Test
    void findsNoNearerValue() {
        List<String> types = List.of("uint8", "int16", "uint24", "int32", "uint48", "int48");
        PropertyRunner.forAll(random -> {
            String type = types.get(random.nextInt(types.size()));
            long raw = NumberConverter.rawValue(typeOf(type),
                    random.nextLong() >>> 64 - typeOf(type).bits()).longValue();
            return new Case(type, raw, random.nextDouble(-10, 10), random.nextDouble(-100, 100));
        }, one -> {
            BasicType type = typeOf(one.type());
            Number decoded = NumberConverter.transform(one.raw(), one.quantum(), one.offset());
            assertEquals(one.raw(), NumberEncoder.rawValue(type, decoded, one.quantum(), one.offset()));
            // A little further: still the nearest one, by exact comparison with its neighbours.
            double moved = decoded.doubleValue() + one.quantum().doubleValue() * 0.3;
            if (type.canHold(one.raw() + 1)) {
                long found = NumberEncoder.rawValue(type, moved, one.quantum(), one.offset()).longValue();
                BigDecimal distance = distance(one, found, moved);
                assertTrue(distance.compareTo(distance(one, found + 1, moved)) <= 0);
                assertTrue(distance.compareTo(distance(one, found - 1, moved)) <= 0);
            }
        });
    }

    /** Bits read from a message are written again, for every type of number. */
    @Test
    void writesWhatWasRead() {
        List<String> types = List.of("uint1", "int7", "uint31", "int40", "int64", "float32", "float64");
        PropertyRunner.forAll(random -> {
            String type = types.get(random.nextInt(types.size()));
            return new Case(type, random.nextLong() >>> 64 - typeOf(type).bits(), 1L, 0L);
        }, one -> {
            BasicType type = typeOf(one.type());
            Number decoded = NumberConverter.rawValue(type, one.raw());
            if (!Double.isNaN(decoded.doubleValue())) {
                long mask = -1L >>> 64 - type.bits();
                assertEquals(one.raw(), NumberEncoder.bits(type, plain(one.type(), decoded)) & mask);
            }
        });
    }

    /** A value read as "not provided" is refused, even when only its rounding gives it. */
    @Test
    void refusesTheNoStatementValue() {
        BasicType type = typeOf("uint16");
        Number raw = NumberEncoder.rawValue(type, 6553.52, 0.1, 0L);
        assertEquals(65535L, raw);
        CodecFailure failure = assertRefused(ErrorCode.VALUE_DOES_NOT_FIT,
                () -> NumberEncoder.refuseNoStatement(type, raw, 65535L));
        assertEquals("the value is written as the no-statement value, which is read as null", failure.getMessage());
        NumberEncoder.refuseNoStatement(type, 65534L, 65535L);
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT,
                () -> NumberEncoder.refuseNoStatement(typeOf("float32"), (double) 0.1f, 0.1));
    }

    /**
     * Gives the exact distance between a value and the decoded value of a raw integer.
     *
     * @param one the quantum and the offset
     * @param raw the raw integer
     * @param value the value
     * @return the distance
     */
    private static BigDecimal distance(Case one, long raw, double value) {
        return BigDecimal.valueOf(raw).multiply(new BigDecimal(one.quantum().doubleValue()))
                .add(new BigDecimal(one.offset().doubleValue())).subtract(new BigDecimal(value)).abs();
    }

    /**
     * Finds a raw value without transformation.
     *
     * @param type name of the type
     * @param value value of the map
     * @return the raw value
     */
    private static Number plain(String type, Object value) {
        return NumberEncoder.rawValue(typeOf(type), value, 1L, 0L);
    }

    /**
     * Checks that a value is refused.
     *
     * @param code code expected
     * @param work what must fail
     * @return the failure
     */
    private static CodecFailure assertRefused(ErrorCode code, Executable work) {
        CodecFailure failure = assertThrows(CodecFailure.class, work);
        assertEquals(code, failure.code());
        return failure;
    }

    /**
     * Reads a number.
     *
     * @param text its text
     * @return a {@code Long} if it is written as an integer, otherwise a {@code Double}
     */
    private static Number numberOf(String text) {
        return text.matches("-?\\d+") ? (Number) Long.valueOf(text) : (Number) Double.valueOf(text);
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
}
