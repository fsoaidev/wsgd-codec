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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import java.math.BigInteger;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link MapValue} (FR-ENC-009, FR-ENC-011, QR-SEC-002).
 */
class MapValueTest {

    /** A boolean gives one bit. No number stands for it. */
    @Test
    void readsBooleans() {
        assertEquals(1, MapValue.flag(true));
        assertEquals(0, MapValue.flag(false));
        CodecFailure failure = assertThrows(CodecFailure.class, () -> MapValue.flag(1));
        assertEquals(ErrorCode.WRONG_VALUE_TYPE, failure.code());
        assertEquals("the field needs a Boolean, not a java.lang.Integer", failure.getMessage());
    }

    /** Raw data has exactly the size of its field. */
    @Test
    void readsBytes() {
        assertArrayEquals(new byte[] {1, 2}, MapValue.bytes(new byte[] {1, 2}, 2));
        for (long size : new long[] {1, 3, Long.MAX_VALUE}) {
            CodecFailure failure = assertThrows(CodecFailure.class, () -> MapValue.bytes(new byte[2], size));
            assertEquals(ErrorCode.VALUE_DOES_NOT_FIT, failure.code());
            assertEquals("the array has 2 bytes, and the field has " + size, failure.getMessage());
        }
        CodecFailure failure = assertThrows(CodecFailure.class, () -> MapValue.bytes(new int[2], 2));
        assertEquals(ErrorCode.WRONG_VALUE_TYPE, failure.code());
        assertEquals("the field needs a byte[], not a int[]", failure.getMessage());
    }

    /** An integer that no field can hold is refused before any calculation. */
    @Test
    void refusesHugeIntegers() {
        BigInteger largest = BigInteger.ONE.shiftLeft(MapValue.LARGEST_INTEGER).subtract(BigInteger.ONE);
        assertEquals(largest, MapValue.integer(largest));
        CodecFailure failure = assertThrows(CodecFailure.class, () -> MapValue.integer(largest.add(BigInteger.ONE)));
        assertEquals(ErrorCode.VALUE_DOES_NOT_FIT, failure.code());
        assertEquals("the value is outside the bounds of the field", failure.getMessage());
    }

    /** A text is a string. */
    @Test
    void readsTexts() {
        assertEquals("a", MapValue.text("a"));
        CodecFailure failure = assertThrows(CodecFailure.class, () -> MapValue.text('a'));
        assertEquals(ErrorCode.WRONG_VALUE_TYPE, failure.code());
        assertEquals("the field needs a String, not a java.lang.Character", failure.getMessage());
    }
}
