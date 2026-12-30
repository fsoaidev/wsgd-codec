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

import io.github.fsoaidev.wsgdcodec.internal.converter.NumberConverter;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import java.util.List;
import java.util.StringJoiner;
import java.util.function.LongConsumer;

/**
 * Compares a value with the ranges of its field (FR-DEC-009, FR-ENC-010).
 */
public final class Ranges {

    /** Number of bounds that a text shows. A type can have many. */
    private static final int SHOWN_BOUNDS = 5;

    /** Not used: this class has only static methods. */
    private Ranges() {
    }

    /**
     * Tells whether a value is outside its ranges. The bounds are tried in their order (AMB-39): a minimum that is
     * too high decides, and a maximum that is high enough ends the search. Otherwise the next bound can still accept a
     * value that a maximum refused.
     *
     * @param value the value, after its transformation (AMB-08)
     * @param bounds its bounds, if it has any
     * @param counter counts the comparisons: a type can have any number of bounds
     * @return true if the bounds refuse the value
     */
    public static boolean exclude(Number value, List<Specifications.Bound> bounds, LongConsumer counter) {
        counter.accept(bounds.size());
        // A NaN is neither lower than a minimum nor higher than a maximum.
        if (Double.isNaN(value.doubleValue())) {
            return false;
        }
        boolean isRefused = false;
        for (Specifications.Bound bound : bounds) {
            int order = NumberConverter.compare(value, PlainValues.number(bound.value()));
            if (bound.isMinimum()) {
                if (order < 0) {
                    return true;
                }
                isRefused = false;
            } else if (order <= 0) {
                return isRefused;
            } else {
                isRefused = true;
            }
        }
        return isRefused;
    }

    /**
     * Shows bounds.
     *
     * @param bounds the bounds
     * @return the first ones, and the number of the others
     */
    public static String show(List<Specifications.Bound> bounds) {
        StringJoiner text = new StringJoiner(", ");
        for (Specifications.Bound bound : bounds.subList(0, Math.min(bounds.size(), SHOWN_BOUNDS))) {
            text.add((bound.isMinimum() ? "min=" : "max=") + PlainValues.number(bound.value()));
        }
        int hidden = bounds.size() - SHOWN_BOUNDS;
        return hidden > 0 ? text + ", and " + hidden + " more" : text.toString();
    }
}
