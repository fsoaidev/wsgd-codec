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
package io.github.fsoaidev.wsgdcodec.internal.evaluator;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;

/**
 * Creates the failures of the constructs that the library does not handle yet (FR-DSC-006).
 */
public final class Unsupported {

    /** Not used: this class has only static methods. */
    private Unsupported() {
    }

    /**
     * Refuses a construct.
     *
     * @param construct the construct, as the start of a sentence
     * @return the failure, to be thrown
     */
    public static CodecFailure construct(String construct) {
        return because(construct).build();
    }

    /**
     * Starts a failure, to add what is known.
     *
     * @param construct the construct, as the start of a sentence
     * @return a builder
     */
    public static CodecFailure.Builder because(String construct) {
        return CodecFailure.because(ErrorCode.UNSUPPORTED_CONSTRUCT, construct + " is not supported yet");
    }
}
