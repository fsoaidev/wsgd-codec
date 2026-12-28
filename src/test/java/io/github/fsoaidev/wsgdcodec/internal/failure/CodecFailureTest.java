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
package io.github.fsoaidev.wsgdcodec.internal.failure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import java.io.IOException;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link CodecFailure} (ADR 0023, FR-DIA-003).
 */
class CodecFailureTest {

    /** Everything that is known is carried. */
    @Test
    void carriesEveryDetail() {
        SourceLocation place = new SourceLocation("types.fdesc", 9, 1);
        IOException cause = new IOException();
        CodecFailure failure = CodecFailure.because(ErrorCode.LIMIT_EXCEEDED, "too deep")
                .limit(Limit.TEXT_NESTING).location(place).key("a.b").bitOffset(0).causedBy(cause);
        assertEquals(ErrorCode.LIMIT_EXCEEDED, failure.code());
        assertEquals("too deep", failure.getMessage());
        assertEquals(Optional.of(Limit.TEXT_NESTING), failure.limit());
        assertEquals(Optional.of(place), failure.location());
        assertEquals(Optional.of("a.b"), failure.key());
        assertEquals(OptionalLong.of(0), failure.bitOffset());
        assertSame(cause, failure.getCause());
    }

    /** A place can be added later. Only an offset that is already known stays. */
    @Test
    void receivesItsPlace() {
        SourceLocation place = new SourceLocation("types.fdesc", 9, 1);
        IOException cause = new IOException();
        CodecFailure failure = CodecFailure.because(ErrorCode.LIMIT_EXCEEDED, "too deep")
                .limit(Limit.MESSAGE_NESTING).causedBy(cause);
        CodecFailure complete = failure.locatedAt(Optional.of(place), Optional.of("a.b"), 12);
        assertEquals(ErrorCode.LIMIT_EXCEEDED, complete.code());
        assertEquals("too deep", complete.getMessage());
        assertEquals(Optional.of(Limit.MESSAGE_NESTING), complete.limit());
        assertEquals(Optional.of(place), complete.location());
        assertEquals(Optional.of("a.b"), complete.key());
        assertEquals(OptionalLong.of(12), complete.bitOffset());
        assertSame(cause, complete.getCause());
        assertArrayEquals(failure.getStackTrace(), complete.getStackTrace());
        CodecFailure moved = complete.locatedAt(Optional.empty(), Optional.empty(), 20);
        assertEquals(OptionalLong.of(12), moved.bitOffset());
        assertEquals(Optional.empty(), moved.location());
        assertEquals(Optional.empty(), moved.key());
    }

    /** What is not known is empty. */
    @Test
    void leavesUnknownDetailsEmpty() {
        CodecFailure failure = CodecFailure.because(ErrorCode.SYNTAX_ERROR, "unexpected").build();
        assertEquals(Optional.empty(), failure.limit());
        assertEquals(Optional.empty(), failure.location());
        assertEquals(Optional.empty(), failure.key());
        assertEquals(OptionalLong.empty(), failure.bitOffset());
        assertNull(failure.getCause());
    }

    /** A failure always has a code and a text. */
    @Test
    void requiresACodeAndAText() {
        assertThrows(NullPointerException.class, () -> CodecFailure.because(null, ""));
        assertThrows(NullPointerException.class, () -> CodecFailure.because(ErrorCode.SYNTAX_ERROR, null));
    }
}
