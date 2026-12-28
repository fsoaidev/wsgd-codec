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
import io.github.fsoaidev.wsgdcodec.internal.converter.Encoded;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.HeaderValues;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription.MainType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.SwitchTable;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Unsupported;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Chooses the content of the messages of one main type, from the map. Threads can share it.
 *
 * <p>A reader takes the identifier from the header, then starts again from the first byte with the main type. The map
 * holds the keys of the main type, such as {@code header.kind}. So each case tells which of its fields takes the same
 * bits as the identifier in the header, and the value of this field must choose this very case (FR-ENC-014).
 */
final class ContentChooser {

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** The main type. */
    private final MainType main;

    /** What was found in the description, or {@code null} before the first message. */
    private volatile Findings findings;

    /**
     * What encoding needs to know of a description.
     *
     * @param headerBits smallest size of the header in bits
     * @param identifier field of the header that chooses the content, if the header does
     * @param entries fields of the cases that give this identifier
     */
    private record Findings(long headerBits, Optional<FieldPlace.Field> identifier, List<Entry> entries) {
    }

    /**
     * Field that gives the identifier.
     *
     * @param field the field
     * @param ranks ranks of the cases that hold it
     */
    private record Entry(FieldPlace.Field field, Set<Integer> ranks) {
    }

    /**
     * Prepares a main type.
     *
     * @param description what the messages of the description share
     * @param main the main type
     */
    ContentChooser(PreparedDescription description, MainType main) {
        this.description = description;
        this.main = main;
    }

    /**
     * Chooses the content of a message.
     *
     * @param values values by key
     * @return the case, or empty if the main type is not a switch on a value
     */
    Optional<SwitchTable.Choice> choose(Map<String, Object> values) {
        if (main.table().isEmpty()) {
            return Optional.empty();
        }
        // The loader refuses a switch on a value that receives none.
        Expression selector = main.selector().orElseThrow();
        if (selector instanceof Expression.Reference) {
            return Optional.of(chooseByIdentifier(main.table().get(), values));
        }
        Object value = description.plainValues().find(selector)
                .orElseThrow(() -> HeaderValues.unsupported(selector));
        return Optional.of(main.table().get().find(value).orElseThrow(() -> noMatchingCase(null)));
    }

    /**
     * Smallest size of the header.
     *
     * @return the size in bits
     */
    long headerBits() {
        return findings().headerBits();
    }

    /**
     * Chooses the case whose own identifier is in the map.
     *
     * @param table the cases
     * @param values values by key
     * @return the case
     */
    private SwitchTable.Choice chooseByIdentifier(SwitchTable table, Map<String, Object> values) {
        Findings known = findings();
        Map<Integer, SwitchTable.Choice> chosen = new LinkedHashMap<>();
        List<CodecFailure> failures = new ArrayList<>();
        for (Entry entry : known.entries()) {
            String key = entry.field().key();
            Object value = values.get(key);
            if (value != null) {
                try {
                    Object identifier = identifier(entry.field(), known.identifier().orElseThrow(), value);
                    SwitchTable.Choice choice = table.find(identifier).orElseThrow(() -> noMatchingCase(key));
                    if (entry.ranks().contains(choice.rank())) {
                        chosen.put(choice.rank(), choice);
                    } else {
                        failures.add(notGiven(known, choice));
                    }
                } catch (CodecFailure failure) {
                    // The same key can be another field in another case: this is a failure only if no case suits.
                    failures.add(failure.key().isPresent() ? failure
                            : CodecFailure.because(failure.code(), failure.getMessage()).key(key)
                                    .location(failure.location().orElse(null)).build());
                }
            }
        }
        if (chosen.size() > 1) {
            throw CodecFailure.because(ErrorCode.IDENTIFIER_REQUIRED,
                    "the map gives the identifiers of several messages").build();
        }
        if (chosen.isEmpty()) {
            throw failures.isEmpty() ? noIdentifier(known, table) : failures.getFirst();
        }
        return chosen.values().iterator().next();
    }

    /**
     * Creates the failure of a map that gives no identifier at all.
     *
     * @param known what was found in the description
     * @param table the cases
     * @return the failure, to be thrown. It names the first key that could give the identifier
     */
    private CodecFailure noIdentifier(Findings known, SwitchTable table) {
        if (table.choices().isEmpty()) {
            return noMatchingCase(null);
        }
        return known.entries().isEmpty()
                ? notGiven(known, table.choices().getFirst()) : required(known.entries().getFirst());
    }

    /**
     * Creates the failure of a missing identifier (FR-ENC-022).
     *
     * @param entry field that gives it
     * @return the failure, to be thrown
     */
    private static CodecFailure required(Entry entry) {
        return CodecFailure.because(ErrorCode.IDENTIFIER_REQUIRED, "the map does not give the message identifier")
                .key(entry.field().key()).build();
    }

    /**
     * Explains why the map does not give the identifier of a case, although another key designates this case.
     *
     * @param known what was found in the description
     * @param choice the case
     * @return the failure, to be thrown
     */
    private CodecFailure notGiven(Findings known, SwitchTable.Choice choice) {
        for (Entry entry : known.entries()) {
            if (entry.ranks().contains(choice.rank())) {
                return required(entry);
            }
        }
        // A construct that is not supported may hide the identifier: its own failure tells more.
        FieldFinder finder = new FieldFinder(description, _ -> false, Optional.empty());
        try {
            finder.walker().walk(main.type(), choice.content());
        } catch (CodecFailure failure) {
            return failure.locatedAt(finder.walker().location(), Optional.empty(), 0);
        }
        return Unsupported.because("a message whose content does not hold the identifier as the header does")
                .location(main.type().definition().orElseThrow().location()).build();
    }

    /**
     * Creates the failure of an identifier that no case has.
     *
     * @param key key of the identifier, or {@code null} if the description itself gives it
     * @return the failure, to be thrown
     */
    private CodecFailure noMatchingCase(String key) {
        return CodecFailure.because(ErrorCode.NO_MATCHING_CASE,
                        "no case of the switch matches the message identifier, and there is no default")
                .key(key).location(main.type().definition().orElseThrow().location()).build();
    }

    /**
     * Gives the identifier that a reader of the header would get.
     *
     * @param field field of the case
     * @param identifier field of the header, which takes the same bits
     * @param value value of the map for the field of the case
     * @return the identifier, as the expressions see it
     */
    private Object identifier(FieldPlace.Field field, FieldPlace.Field identifier, Object value) {
        ValueWriter writer = new ValueWriter(description, new LimitGuard(description.options())::countSteps);
        if (!field.type().isMadeOfBits()) {
            // Checked as it will be when it is written: a reader gets the same text.
            writer.bytes(field.type(), value);
            return value;
        }
        Encoded encoded = writer.bits(field.type(), value);
        int unitBits = field.place().unitBits();
        long mask = -1L >>> Long.SIZE - field.type().bits();
        long unit = (encoded.bits() & mask) << field.place().shift();
        if (field.order() != identifier.order() && unitBits > Byte.SIZE) {
            unit = Long.reverseBytes(unit) >>> Long.SIZE - unitBits;
        }
        return description.value(identifier.type(), unit >>> field.place().shift() & mask).inExpressions();
    }

    /**
     * Gives what encoding needs to know of the description. This is searched for the first message, then kept: an
     * application that only decodes does not pay for it. Two threads may both do it, and find the same.
     *
     * @return the findings
     */
    private Findings findings() {
        Findings known = findings;
        if (known == null) {
            known = search();
            findings = known;
        }
        return known;
    }

    /**
     * Searches the identifier in the header, then in each case.
     *
     * @return the findings
     */
    private Findings search() {
        Optional<Expression.Reference> selector = main.table().flatMap(_ -> main.selector())
                .filter(Expression.Reference.class::isInstance).map(Expression.Reference.class::cast);
        Optional<String> name = selector.map(HeaderValues::nameOf);
        Predicate<FieldPlace.Field> isNamed =
                field -> name.isPresent() && HeaderValues.isNamed(field.key(), name.get());
        FieldFinder header = new FieldFinder(description, isNamed, Optional.empty());
        try {
            header.walker().walk(description.header());
        } catch (CodecFailure failure) {
            throw failure.locatedAt(header.walker().location(), Optional.of(header.walker().path())
                    .filter(path -> !path.isEmpty()), header.smallestSize());
        }
        if (selector.isEmpty()) {
            return new Findings(header.smallestSize(), Optional.empty(), List.of());
        }
        // Raw data has no value in an expression (F-10).
        FieldPlace.Field identifier = header.found().filter(field -> field.type().basic().map(BasicType::kind)
                        .filter(BasicType.Kind.BYTES::equals).isEmpty())
                .orElseThrow(() -> HeaderValues.unsupported(selector.get()));
        return new Findings(header.smallestSize(), Optional.of(identifier), entries(identifier));
    }

    /**
     * Searches the identifier in each case.
     *
     * @param identifier field of the header
     * @return the fields found, each with its cases
     */
    private List<Entry> entries(FieldPlace.Field identifier) {
        List<Entry> entries = new ArrayList<>();
        // The search in one case has its own limits. This guard limits the sum of all of them (QR-SEC-002).
        LimitGuard total = new LimitGuard(description.options());
        for (SwitchTable.Choice choice : main.table().orElseThrow().choices()) {
            FieldFinder finder =
                    new FieldFinder(description, identifier::isSameAs, Optional.of(identifier.place()));
            try {
                finder.walker().walk(main.type(), choice.content());
            } catch (CodecFailure _) {
                // Only a message that uses this case fails: it will meet the same construct (FR-DSC-006).
            }
            total.countSteps(finder.walker().work() + entries.size());
            finder.found().ifPresent(field -> add(entries, field, choice.rank()));
        }
        return List.copyOf(entries);
    }

    /**
     * Adds a field, or a case to a field already known.
     *
     * @param entries the fields
     * @param field the field
     * @param rank rank of the case
     */
    private static void add(List<Entry> entries, FieldPlace.Field field, int rank) {
        for (Entry entry : entries) {
            if (entry.field().equals(field)) {
                entry.ranks().add(rank);
                return;
            }
        }
        entries.add(new Entry(field, new HashSet<>(Set.of(rank))));
    }
}
