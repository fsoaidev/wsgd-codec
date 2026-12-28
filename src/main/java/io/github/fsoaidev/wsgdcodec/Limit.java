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
package io.github.fsoaidev.wsgdcodec;

/**
 * Limits on work and memory. Except for {@link #KEPT_DIAGNOSTICS}, going past a limit stops the operation
 * with the code {@link ErrorCode#LIMIT_EXCEEDED}.
 *
 * <p>A minor version may add constants.
 */
public enum Limit {

    /** Size of one description file, in bytes. */
    DESCRIPTION_FILE_SIZE(1L << 20),

    /** Number of included files. */
    INCLUDED_FILES(100),

    /**
     * Nesting depth of the description text, expressions included. Also limits how many enums expand one
     * another.
     *
     * <p>The default suits a thread that has a stack of 512 KiB or more. A higher value needs a larger stack:
     * otherwise a {@link StackOverflowError} may stop the loading.
     */
    TEXT_NESTING(200),

    /**
     * Nesting depth of structures and function calls in a message. No effect yet: messages are not
     * processed in this version.
     */
    MESSAGE_NESTING(64),

    /**
     * Iterations of all loops, and elements of all arrays, in one operation. No effect yet: messages are
     * not processed in this version.
     */
    LOOP_ITERATIONS(1_000_000),

    /** Evaluation steps in one operation. No effect yet: messages are not processed in this version. */
    EVALUATION_STEPS(10_000_000),

    /**
     * Entries in one value map. A key counts for one entry for each 100 characters that it starts. No effect
     * yet: messages are not processed in this version.
     */
    MAP_ENTRIES(1_000_000),

    /**
     * Length of one text built by an expression, in characters. No effect yet: messages are not
     * processed in this version.
     */
    TEXT_LENGTH(1L << 20),

    /**
     * Bytes appended to internal frames in one operation. No effect yet: messages are not processed in
     * this version.
     */
    INTERNAL_FRAME_SIZE(1L << 20),

    /**
     * Diagnostics kept for one operation. Beyond it, the operation goes on and the others are only
     * counted.
     */
    KEPT_DIAGNOSTICS(1_000);

    /** Value used when the option is not set. */
    private final long defaultValue;

    /**
     * Creates a constant.
     *
     * @param defaultValue value used when the option is not set
     */
    Limit(long defaultValue) {
        this.defaultValue = defaultValue;
    }

    /**
     * Value used when the option is not set.
     *
     * @return a positive number
     */
    public long defaultValue() {
        return defaultValue;
    }
}
