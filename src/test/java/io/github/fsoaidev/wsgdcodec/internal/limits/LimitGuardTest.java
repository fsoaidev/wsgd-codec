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
package io.github.fsoaidev.wsgdcodec.internal.limits;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Tests of {@link LimitGuard}: the exact value passes, and one more fails (QR-SEC-002, FR-CFG-002).
 */
class LimitGuardTest {

    /** Entries are limited. */
    @Test
    void limitsEntries() {
        LimitGuard guard = guard(Limit.MAP_ENTRIES, 2);
        guard.countEntry("");
        guard.countEntry("a");
        refuses(Limit.MAP_ENTRIES, () -> guard.countEntry("a"));
    }

    /** A long key counts for several entries. */
    @Test
    void countsLongKeys() {
        guard(Limit.MAP_ENTRIES, 1).countEntry("x".repeat(100));
        refuses(Limit.MAP_ENTRIES, () -> guard(Limit.MAP_ENTRIES, 1).countEntry("x".repeat(101)));
        guard(Limit.MAP_ENTRIES, 2).countEntry("x".repeat(200));
        refuses(Limit.MAP_ENTRIES, () -> guard(Limit.MAP_ENTRIES, 2).countEntry("x".repeat(201)));
    }

    /** Iterations are limited, however large the number. */
    @Test
    void limitsIterations() {
        LimitGuard guard = guard(Limit.LOOP_ITERATIONS, 10);
        guard.countIterations(4);
        guard.countIterations(6);
        guard.countIterations(0);
        refuses(Limit.LOOP_ITERATIONS, () -> guard.countIterations(1));
        refuses(Limit.LOOP_ITERATIONS, () -> guard.countIterations(Long.MAX_VALUE));
        LimitGuard largest = guard(Limit.LOOP_ITERATIONS, Long.MAX_VALUE);
        largest.countIterations(5);
        refuses(Limit.LOOP_ITERATIONS, () -> largest.countIterations(Long.MAX_VALUE));
    }

    /** Steps are limited. Each one counts for one more when it copies ten characters. */
    @Test
    void limitsSteps() {
        LimitGuard guard = guard(Limit.EVALUATION_STEPS, 6);
        guard.countStep(0);
        guard.countStep(9);
        guard.countStep(10);
        refuses(Limit.EVALUATION_STEPS, () -> guard.countStep(20));
        guard.countStep(19);
        refuses(Limit.EVALUATION_STEPS, () -> guard.countStep(0));
    }

    /** Only structures that hold one another count for the depth. */
    @Test
    void limitsNesting() {
        LimitGuard guard = guard(Limit.MESSAGE_NESTING, 2);
        guard.enterStructure();
        guard.enterStructure();
        refuses(Limit.MESSAGE_NESTING, guard::enterStructure);
        guard.leaveStructure();
        guard.enterStructure();
        refuses(Limit.MESSAGE_NESTING, guard::enterStructure);
    }

    /**
     * Creates a guard.
     *
     * @param limit limit to set
     * @param value its value
     * @return the guard
     */
    private static LimitGuard guard(Limit limit, long value) {
        return new LimitGuard(CodecOptions.defaults().withLimit(limit, value));
    }

    /**
     * Checks that some work is refused.
     *
     * @param limit limit that must be reported
     * @param work the work
     */
    private static void refuses(Limit limit, Executable work) {
        CodecFailure failure = assertThrows(CodecFailure.class, work);
        assertEquals(ErrorCode.LIMIT_EXCEEDED, failure.code());
        assertEquals(Optional.of(limit), failure.limit());
    }
}
