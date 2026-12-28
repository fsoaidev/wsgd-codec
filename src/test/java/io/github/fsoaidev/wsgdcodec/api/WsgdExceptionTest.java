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
package io.github.fsoaidev.wsgdcodec.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostics;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests of the public exceptions (FR-DIA-003, FR-DIA-004).
 */
class WsgdExceptionTest {

    /** Failure for which everything is known. */
    private static final ErrorDetails FULL = new ErrorDetails(
            ErrorCode.LIMIT_EXCEEDED, "too large", "LIMIT_EXCEEDED, bit 0", Optional.of(Limit.INCLUDED_FILES),
            Optional.of(new SourceLocation("main.wsgd", 4, 2)), Optional.of("header.size"), OptionalLong.of(0),
            new Diagnostics(List.of(), 3, 2), new IOException("disk"));

    /** Failure for which only the code and the text are known. */
    private static final ErrorDetails BARE = new ErrorDetails(
            ErrorCode.SYNTAX_ERROR, "unexpected", "SYNTAX_ERROR", Optional.empty(), Optional.empty(), Optional.empty(),
            OptionalLong.empty(), new Diagnostics(List.of(), 0, 0), null);

    /**
     * Constructors of the three exceptions.
     *
     * @return the constructors
     */
    static Stream<Function<ErrorDetails, WsgdException>> constructors() {
        return Stream.of(DescriptionException::new, DecodeException::new, EncodeException::new);
    }

    /**
     * Every detail reaches the caller, diagnostics included.
     *
     * @param constructor constructor of the exception
     */
    @ParameterizedTest
    @MethodSource("constructors")
    void givesEveryDetail(Function<ErrorDetails, WsgdException> constructor) {
        WsgdException exception = constructor.apply(FULL);
        assertEquals(ErrorCode.LIMIT_EXCEEDED, exception.code());
        assertEquals("too large", exception.getMessage());
        assertEquals(FULL.limit(), exception.limit());
        assertEquals(FULL.location(), exception.location());
        assertEquals(FULL.key(), exception.key());
        assertEquals(FULL.bitOffset(), exception.bitOffset());
        assertSame(FULL.diagnostics(), exception.diagnostics());
        assertSame(FULL.cause(), exception.getCause());
    }

    /** What is not known is empty, never {@code null}. */
    @Test
    void leavesUnknownDetailsEmpty() {
        WsgdException exception = new DescriptionException(BARE);
        assertEquals(Optional.empty(), exception.limit());
        assertEquals(Optional.empty(), exception.location());
        assertEquals(Optional.empty(), exception.key());
        assertEquals(OptionalLong.empty(), exception.bitOffset());
        assertNull(exception.getCause());
    }

    /**
     * An application cannot create an exception (ADR 0013, ADR 0023).
     *
     * @param constructor constructor of the exception
     */
    @ParameterizedTest
    @MethodSource("constructors")
    void isCreatedByTheLibraryOnly(Function<ErrorDetails, WsgdException> constructor) {
        for (Constructor<?> declared : constructor.apply(BARE).getClass().getDeclaredConstructors()) {
            assertEquals(0, declared.getModifiers() & (Modifier.PUBLIC | Modifier.PROTECTED));
        }
    }

    /**
     * Some logging tools serialize exceptions. This loses only the diagnostics.
     *
     * @throws IOException never
     * @throws ClassNotFoundException never
     */
    @Test
    void survivesSerialization() throws IOException, ClassNotFoundException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(new DecodeException(FULL));
        }
        try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            WsgdException copy = (WsgdException) input.readObject();
            assertEquals(ErrorCode.LIMIT_EXCEEDED, copy.code());
            assertEquals(FULL.location(), copy.location());
            assertEquals(FULL.key(), copy.key());
            assertEquals("io.github.fsoaidev.wsgdcodec.api.DecodeException: too large (LIMIT_EXCEEDED, bit 0)",
                    copy.toString());
            assertEquals(new Diagnostics(List.of(), 0, 0), copy.diagnostics());
            assertTrue(copy.getCause() instanceof IOException);
        }
    }
}
