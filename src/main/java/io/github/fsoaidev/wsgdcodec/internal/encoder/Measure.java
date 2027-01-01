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
package io.github.fsoaidev.wsgdcodec.internal.encoder;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldValue;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Pending;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;

/**
 * What a content that is written demands from the lengths that give its size (ADR 0033).
 *
 * @param size the size, as the description states it
 * @param smallest smallest size that suits
 * @param largest largest size that suits
 * @param preferred size to give if the map gives none that suits
 * @param isSkipped true if the size can also be negative, or not an integer: nothing is written then
 */
record Measure(Pending size, long smallest, long largest, long preferred, boolean isSkipped) {

    /**
     * Demands one size.
     *
     * @param size the size, as the description states it
     * @param wanted the size wanted
     * @return the measure
     */
    static Measure exactly(Pending size, long wanted) {
        return new Measure(size, wanted, wanted, wanted, false);
    }

    /**
     * Demands any size, or none: nothing is written in any case.
     *
     * @param size the size, as the description states it
     * @return the measure
     */
    static Measure anySize(Pending size) {
        return new Measure(size, 0, Long.MAX_VALUE, 0, true);
    }

    /**
     * Tells whether one size only suits.
     *
     * @return true if it does
     */
    boolean isExact() {
        return smallest == largest;
    }

    /**
     * Tells whether the lengths, as they are now, give a size that suits.
     *
     * @return true if they do
     */
    boolean isMet() {
        Object found;
        try {
            found = FieldValue.raw(size.suppose());
        } catch (CodecFailure failure) {
            if (failure.code() == ErrorCode.EVALUATION_FAILED || failure.code() == ErrorCode.ARITHMETIC_OVERFLOW) {
                // A reader would stop here.
                return false;
            }
            throw failure;
        }
        return found instanceof Long number && number >= 0 ? number >= smallest && number <= largest : isSkipped;
    }
}
