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

    /** Number of ranges that a text shows. A type can have many. */
    private static final int SHOWN_RANGES = 5;

    /** Not used: this class has only static methods. */
    private Ranges() {
    }

    /**
     * Tells whether a value is outside all its ranges.
     *
     * @param value the value, after its transformation (AMB-08)
     * @param ranges its ranges, if it has any
     * @param counter counts the comparisons: a type can have any number of ranges
     * @return true if it has ranges, and none holds the value
     */
    public static boolean exclude(Number value, List<Specifications.Range> ranges, LongConsumer counter) {
        counter.accept(ranges.size());
        for (Specifications.Range range : ranges) {
            boolean isHighEnough = range.minimum().isEmpty()
                    || NumberConverter.compare(value, PlainValues.number(range.minimum().get())) >= 0;
            boolean isLowEnough = range.maximum().isEmpty()
                    || NumberConverter.compare(value, PlainValues.number(range.maximum().get())) <= 0;
            // NaN is outside every range, but the comparison takes it for the highest number.
            if (isHighEnough && isLowEnough && !Double.isNaN(value.doubleValue())) {
                return false;
            }
        }
        return !ranges.isEmpty();
    }

    /**
     * Shows ranges.
     *
     * @param ranges the ranges
     * @return the first ones, and the number of the others
     */
    public static String show(List<Specifications.Range> ranges) {
        StringJoiner text = new StringJoiner(", ");
        for (Specifications.Range range : ranges.subList(0, Math.min(ranges.size(), SHOWN_RANGES))) {
            text.add("[" + range.minimum().map(one -> PlainValues.number(one).toString()).orElse("") + ".."
                    + range.maximum().map(one -> PlainValues.number(one).toString()).orElse("") + "]");
        }
        int hidden = ranges.size() - SHOWN_RANGES;
        return hidden > 0 ? text + " and " + hidden + " other ranges" : text.toString();
    }
}
