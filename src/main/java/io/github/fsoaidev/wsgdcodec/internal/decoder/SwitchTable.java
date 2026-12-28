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
package io.github.fsoaidev.wsgdcodec.internal.decoder;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Cases of a switch on a value, by their value. Built once for a description, then shared by threads.
 */
final class SwitchTable {

    /** First case of each value. */
    private final Map<Object, Entry> entries = new HashMap<>();

    /** Place of the first case that is a number. */
    private Optional<SourceLocation> firstNumber = Optional.empty();

    /** Place of the first case that is a text. */
    private Optional<SourceLocation> firstText = Optional.empty();

    /** Content used if no value matches. */
    private Optional<List<Statement>> otherwise = Optional.empty();

    /** First case whose value must be calculated. */
    private Optional<Entry> firstUnknown = Optional.empty();

    /**
     * Case with its rank.
     *
     * @param rank number of cases before it
     * @param content its content
     * @param location place of its value
     */
    private record Entry(int rank, List<Statement> content, SourceLocation location) {
    }

    /**
     * Sorts the cases.
     *
     * @param cases the cases
     * @param plainValues gives the values of the cases
     */
    SwitchTable(List<Statement.Case> cases, PlainValues plainValues) {
        for (int rank = 0; rank < cases.size(); rank++) {
            Statement.Case one = cases.get(rank);
            if (one.label().isEmpty()) {
                otherwise = Optional.of(one.body());
            } else {
                Expression label = one.label().get();
                Entry entry = new Entry(rank, one.body(), label.location());
                Optional<Object> value = plainValues.find(label);
                if (value.isPresent()) {
                    entries.putIfAbsent(value.get(), entry);
                    if (value.get() instanceof String) {
                        firstText = firstText.or(() -> Optional.of(label.location()));
                    } else {
                        firstNumber = firstNumber.or(() -> Optional.of(label.location()));
                    }
                } else if (firstUnknown.isEmpty()) {
                    firstUnknown = Optional.of(entry);
                }
            }
        }
    }

    /**
     * Finds the content chosen by a value (FR-DEC-013). An empty case chooses nothing: it does not go on with the
     * next one (AMB-28).
     *
     * @param value a number or a text
     * @return the content, or empty if no case matches and there is no default
     */
    Optional<List<Statement>> find(Object value) {
        Entry found = entries.get(PlainValues.comparable(value));
        // An unknown value that comes first could be equal too: a guess could give a wrong result.
        if (firstUnknown.isPresent() && (found == null || firstUnknown.get().rank() < found.rank())) {
            throw ContentDecoder.because("a case whose value must be calculated")
                    .location(firstUnknown.get().location()).build();
        }
        if (found != null) {
            return Optional.of(found.content());
        }
        Optional<SourceLocation> otherKind = value instanceof String ? firstNumber : firstText;
        if (otherKind.isPresent()) {
            throw ContentDecoder.because("the comparison of a number with a text").location(otherKind.get()).build();
        }
        return otherwise;
    }
}
