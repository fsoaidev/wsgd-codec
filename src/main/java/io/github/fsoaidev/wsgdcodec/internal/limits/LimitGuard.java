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

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;

/**
 * Counts the work of one operation, and refuses to exceed a limit (QR-SEC-002). Used by one thread.
 */
public final class LimitGuard {

    /** Number of characters of a key that count for one entry of the map. */
    static final int KEY_CHARACTERS_PER_ENTRY = 100;

    /** Number of characters copied that count for one step. */
    static final int CHARACTERS_PER_STEP = 10;

    /** Highest values allowed. */
    private final CodecOptions options;

    /** Entries put in the map. A long key counts for several. */
    private long entries;

    /** Iterations of the loops, and elements of the arrays. */
    private long iterations;

    /** Structures that are being processed, one inside the other. */
    private long depth;

    /** Statements processed, and names copied. */
    private long steps;

    /**
     * Creates a guard for one operation.
     *
     * @param options limits of the application
     */
    public LimitGuard(CodecOptions options) {
        this.options = options;
    }

    /**
     * Counts an entry of the map.
     *
     * <p>A key counts for one entry for each hundred characters that it starts. Otherwise a description with very
     * long names could use much more memory than the limit suggests.
     *
     * @param key its key
     */
    public void countEntry(String key) {
        entries = add(entries, 1L + Math.max(0, key.length() - 1) / KEY_CHARACTERS_PER_ENTRY, Limit.MAP_ENTRIES);
    }

    /**
     * Counts iterations before they are run. Elements of an array count too: when they are empty, nothing else would
     * stop a huge array.
     *
     * @param count their number, not negative
     */
    public void countIterations(long count) {
        iterations = add(iterations, count, Limit.LOOP_ITERATIONS);
    }

    /**
     * Counts a step of the processing. Structures without data would otherwise do any amount of work on a short
     * message, when each one holds several others.
     *
     * @param characters length of the name or of the key that this step copies, 0 if there is none
     */
    public void countStep(int characters) {
        countSteps(1L + characters / CHARACTERS_PER_STEP);
    }

    /**
     * Counts several steps.
     *
     * @param count their number, not negative
     */
    public void countSteps(long count) {
        steps = add(steps, count, Limit.EVALUATION_STEPS);
    }

    /**
     * Counts a text that an expression gives.
     *
     * @param length its length in characters
     */
    public void countText(int length) {
        add(0, length, Limit.TEXT_LENGTH);
        countStep(length);
    }

    /**
     * Total of the work counted until now.
     *
     * @return the number of steps and of iterations
     */
    public long work() {
        return steps + iterations;
    }

    /**
     * Refuses elements that are too many, before the first one. They are still counted one by one.
     *
     * @param count their number
     */
    public void requireIterations(long count) {
        add(iterations, count, Limit.LOOP_ITERATIONS);
    }

    /** Enters a structure, or a dimension of an array. */
    public void enterStructure() {
        depth = add(depth, 1, Limit.MESSAGE_NESTING);
    }

    /** Leaves the last structure entered. */
    public void leaveStructure() {
        depth--;
    }

    /**
     * Adds work to a counter.
     *
     * @param current value of the counter
     * @param added work added, not negative
     * @param limit limit of the counter
     * @return the new value
     */
    private long add(long current, long added, Limit limit) {
        long maximum = options.limit(limit);
        // Not compared as a sum, which could overflow.
        if (added > maximum - current) {
            throw CodecFailure.because(ErrorCode.LIMIT_EXCEEDED,
                    "the limit " + limit + " is exceeded: at most " + maximum).limit(limit).build();
        }
        return current + added;
    }
}
