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
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition.Enumeration;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition.Member;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition.Structure;
import java.math.BigInteger;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link EnumConverter} (FR-DEC-010, FR-ENC-009, FR-ENC-011, FR-MAP-008, QR-SEC-008, AMB-38).
 */
class EnumConverterTest {

    /** Place of the definitions. */
    private static final SourceLocation PLACE = new SourceLocation("a.fdesc", 1, 1);

    /** Enum without negative value. */
    private static final Enumeration SKY = new Enumeration("Sky", 8, Optional.empty(),
            List.of(new Member("clear", 0), new Member("rain", 1), new Member("shower", 1)), PLACE);

    /** Enum that adds members to the first one, on more bits. */
    private static final Enumeration WEATHER = new Enumeration("Weather", 16, Optional.of(SKY),
            List.of(new Member("drizzle", 1), new Member("snow", 2), new Member("unknown", -1)), PLACE);

    /** Copy of the second one, on fewer bits. */
    private static final Enumeration SHORT = new Enumeration("Short", 4, Optional.of(WEATHER), List.of(), PLACE);

    /** Converter under test, which ignores other types. */
    private final EnumConverter converter = new EnumConverter(List.of(
            SKY, new Structure("Other", List.of(), PLACE), WEATHER, SHORT));

    /** A name or a number gives the bits. A number without a name is written, with a remark. */
    @Test
    void encodesValues() {
        assertEquals(new Encoded(1, List.of()), converter.encode(SKY, false, "shower"));
        assertEquals(new Encoded(1, List.of()), converter.encode(SKY, false, (byte) 1));
        assertEquals(new Encoded(2, List.of()), converter.encode(SHORT, false, "snow"));
        assertEquals(new Encoded(-1, List.of()), converter.encode(SHORT, false, "unknown"));
        assertEquals(new Encoded(255, List.of(DiagnosticCode.UNKNOWN_ENUM_VALUE)), converter.encode(SKY, false, 255));
        assertEquals(new Encoded(-8, List.of(DiagnosticCode.UNKNOWN_ENUM_VALUE)), converter.encode(SHORT, false, -8L));
    }

    /** A number outside the enum, an unknown name and another type are refused. */
    @Test
    void refusesWrongValues() {
        for (Object value : List.of(-1, 256, BigInteger.ONE.shiftLeft(64), BigInteger.ONE.shiftLeft(63))) {
            assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, "the value is outside the bounds of the enum", SKY, value);
        }
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, "the value is outside the bounds of the enum", SHORT, 8);
        assertRefused(ErrorCode.UNKNOWN_ENUM_MEMBER, "'Clear' is not a member of the enum 'Sky'", SKY, "Clear");
        assertRefused(ErrorCode.UNKNOWN_ENUM_MEMBER, "'a\\u{A}b' is not a member of the enum 'Sky'", SKY, "a\nb");
        assertRefused(ErrorCode.WRONG_VALUE_TYPE,
                "the field needs the name of a member or an integer, not a java.lang.Boolean", SKY, true);
        assertRefused(ErrorCode.WRONG_VALUE_TYPE, "the field needs an integer, not a java.lang.Double", SKY, 1.0);
    }

    /** An empty name stands for no member, even if one has this name. */
    @Test
    void refusesTheEmptyName() {
        Enumeration unnamed = new Enumeration("Odd", 8, Optional.empty(), List.of(new Member("", 0)), PLACE);
        CodecFailure failure = assertThrows(CodecFailure.class,
                () -> new EnumConverter(List.of(unnamed)).encode(unnamed, false, ""));
        assertEquals(ErrorCode.UNKNOWN_ENUM_MEMBER, failure.code());
    }

    /**
     * Checks that a value is refused.
     *
     * @param code code expected
     * @param text text expected
     * @param type the enum
     * @param value the value
     */
    private void assertRefused(ErrorCode code, String text, Enumeration type, Object value) {
        CodecFailure failure = assertThrows(CodecFailure.class, () -> converter.encode(type, false, value));
        assertEquals(code, failure.code());
        assertEquals(text, failure.getMessage());
    }

    /** A value gives the first name declared, the base first. */
    @Test
    void findsNames() {
        assertEquals(Converted.of("clear"), converter.name(SKY, 0));
        assertEquals(Converted.of("rain"), converter.name(SKY, 1));
        assertEquals(Converted.of("rain"), converter.name(WEATHER, 1));
        assertEquals(Converted.of("snow"), converter.name(WEATHER, 2));
        assertEquals(Converted.of("unknown"), converter.name(SHORT, -1));
        assertEquals(Converted.of("clear"), converter.name(SHORT, 0));
    }

    /** A value without name gives the number, with a remark. */
    @Test
    void keepsUnknownValues() {
        List<DiagnosticCode> remarks = List.of(DiagnosticCode.UNKNOWN_ENUM_VALUE);
        assertEquals(new Converted(2L, remarks), converter.name(SKY, 2));
        assertEquals(new Converted(-2L, remarks), converter.name(WEATHER, -2));
    }

    /** A member gives its value, whichever enum of the chain declares it. */
    @Test
    void findsValues() {
        assertEquals(Optional.of(1L), converter.value(SKY, "shower"));
        assertEquals(Optional.of(0L), converter.value(SHORT, "clear"));
        assertEquals(Optional.of(2L), converter.value(SHORT, "snow"));
        assertEquals(Optional.of(-1L), converter.value(WEATHER, "unknown"));
        assertEquals(Optional.empty(), converter.value(SKY, "snow"));
    }

    /** An enum is signed as soon as one of its members, or of its base, is negative. */
    @Test
    void readsSign() {
        assertEquals(255, converter.rawValue(SKY, false, 0xFF));
        assertEquals(-1, converter.rawValue(WEATHER, false, 0xFFFF));
        assertEquals(255, converter.rawValue(WEATHER, false, 0xFF));
        assertEquals(-1, converter.rawValue(SHORT, false, 0xF));
        assertEquals(7, converter.rawValue(SHORT, false, 7));
    }
}
