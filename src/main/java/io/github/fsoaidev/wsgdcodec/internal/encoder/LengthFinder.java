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

import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldNames;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription.MainType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Selection;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.SwitchTable;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Unsupported;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.length.LengthSum;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Finds the fields that give the total length, in the contents of one main type. Threads can share it.
 *
 * <p>As for the identifier, the description names fields of the header, and the map holds the keys of the content.
 */
final class LengthFinder {

    /** Rank used if the main type is not a switch on a value. */
    private static final int NO_RANK = -1;

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** The main type. */
    private final MainType main;

    /** Byte order in effect at its first byte. */
    private final ByteOrder order;

    /** What was found, by the rank of the case. */
    private final Map<Integer, LengthPlan> plans = new ConcurrentHashMap<>();

    /**
     * Prepares a main type.
     *
     * @param description what the messages of the description share
     * @param main the main type
     * @param order byte order in effect at its first byte
     */
    LengthFinder(PreparedDescription description, MainType main, ByteOrder order) {
        this.order = order;
        this.description = description;
        this.main = main;
    }

    /**
     * Finds how a content gives the total length. This is searched for the first message, then kept.
     *
     * @param choice case of the main type, if it is a switch on a value
     * @return the plan, or empty if the description states no total length
     */
    Optional<LengthPlan> find(Optional<SwitchTable.Choice> choice) {
        return description.layout().totalLength().map(expression -> {
            int rank = choice.map(SwitchTable.Choice::rank).orElse(NO_RANK);
            LengthPlan known = plans.get(rank);
            if (known == null) {
                known = search(expression, choice);
                plans.put(rank, known);
            }
            return known;
        });
    }

    /**
     * Searches the fields in the header, then in the content.
     *
     * @param expression the total length
     * @param choice case of the main type, if there is one
     * @return the plan
     */
    private LengthPlan search(Expression expression, Optional<SwitchTable.Choice> choice) {
        LengthSum sum = LengthSum.of(expression).orElseThrow(() -> FieldNames.unsupported(expression));
        Map<String, Long> factors = factors(sum);
        List<String> names = List.copyOf(factors.keySet());
        if (names.isEmpty()) {
            return new LengthPlan(expression, sum, Map.of(), List.of());
        }
        List<String> identifiers = main.selection().map(Selection::names).orElse(List.of()).stream()
                .map(FieldNames::nameOf).toList();
        List<Predicate<FieldPlace.Field>> wanted = new ArrayList<>();
        for (String name : names) {
            wanted.add(field -> FieldNames.isNamed(field.key(), name));
        }
        for (String name : identifiers) {
            wanted.add(field -> FieldNames.isNamed(field.key(), name));
        }
        FieldFinder header = new FieldFinder(description, wanted, List.of(), description.firstOrder());
        header.walker().walk(description.header());
        Set<FieldPlace.Field> chosenBy = new HashSet<>();
        for (int index = names.size(); index < wanted.size(); index++) {
            header.found(index).ifPresent(chosenBy::add);
        }

        List<FieldPlace.Field> distinct = new ArrayList<>();
        Map<String, Integer> ranks = new LinkedHashMap<>();
        Map<Integer, Long> total = new LinkedHashMap<>();
        for (int index = 0; index < names.size(); index++) {
            // A length after a condition is refused by this version (ADR 0030).
            FieldPlace.Field field = header.found(index)
                    .filter(one -> one.type().isMadeOfBits() && !one.place().isConditional())
                    .orElseThrow(() -> FieldNames.unsupported(expression));
            if (!distinct.contains(field)) {
                distinct.add(field);
            }
            int rank = distinct.indexOf(field);
            ranks.put(names.get(index), rank);
            total.merge(rank, factors.get(names.get(index)), Long::sum);
        }
        List<LengthPlan.LengthField> fields = new ArrayList<>();
        FieldFinder content = searchContent(distinct, choice);
        for (int rank = 0; rank < distinct.size(); rank++) {
            FieldPlace.Field field = distinct.get(rank);
            fields.add(new LengthPlan.LengthField(
                    content.found(rank).orElseThrow(() -> Unsupported.because(
                            "a message whose content does not hold the total length as the header does")
                            .location(main.type().definition().orElseThrow().location()).build()),
                    field, total.get(rank), chosenBy.contains(field)));
        }
        return new LengthPlan(expression, sum, ranks, fields);
    }

    /**
     * Counts how many times a sum holds each field.
     *
     * @param sum the sum
     * @return the count by name, less those that are subtracted
     */
    private static Map<String, Long> factors(LengthSum sum) {
        Map<String, Long> factors = new LinkedHashMap<>();
        for (LengthSum.Term term : sum.terms()) {
            if (term.operand() instanceof Expression.Reference field) {
                factors.merge(FieldNames.nameOf(field), term.isSubtracted() ? -1L : 1L, Long::sum);
            }
        }
        return factors;
    }

    /**
     * Searches fields of the header in a content.
     *
     * @param fields the fields
     * @param choice case of the main type, if there is one
     * @return the search, once done
     */
    private FieldFinder searchContent(List<FieldPlace.Field> fields, Optional<SwitchTable.Choice> choice) {
        List<Predicate<FieldPlace.Field>> wanted = new ArrayList<>();
        for (FieldPlace.Field field : fields) {
            wanted.add(field::isSameAs);
        }
        FieldFinder finder = new FieldFinder(
                description, wanted, fields.stream().map(FieldPlace.Field::place).toList(), order);
        try {
            if (choice.isPresent()) {
                finder.walker().walk(main.type(), choice.get().content());
            } else {
                finder.walker().walk(main.type());
            }
        } catch (CodecFailure failure) {
            throw failure.locatedAt(finder.walker().location(),
                    Optional.of(finder.walker().path()).filter(path -> !path.isEmpty()), finder.smallestSize());
        }
        return finder;
    }
}
