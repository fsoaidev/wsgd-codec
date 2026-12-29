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
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldNames;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription.MainType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Selection;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.SwitchTable;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Unsupported;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;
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

    /** Byte order in effect at its first byte. */
    private final ByteOrder order;

    /** What was found in the description, or {@code null} before the first message. */
    private volatile Findings findings;

    /**
     * What encoding needs to know of a description.
     *
     * @param headerBits smallest size of the header in bits
     * @param identifiers fields of the header that choose the content, by the name that the description uses
     * @param entries fields of the cases that give these identifiers
     */
    private record Findings(long headerBits, SequencedMap<String, FieldPlace.Field> identifiers, List<Entry> entries) {
    }

    /**
     * Fields that give the identifiers.
     *
     * @param fields the fields, in the order of the identifiers; usually one
     * @param ranks ranks of the cases that hold them
     */
    private record Entry(List<FieldPlace.Field> fields, Set<Integer> ranks) {
    }

    /**
     * Prepares a main type.
     *
     * @param description what the messages of the description share
     * @param main the main type
     * @param order byte order in effect at its first byte
     */
    ContentChooser(PreparedDescription description, MainType main, ByteOrder order) {
        this.order = order;
        this.description = description;
        this.main = main;
    }

    /**
     * Chooses the content of a message.
     *
     * @param values values by key
     * @return the case, or empty if the main type is not a switch
     */
    Optional<SwitchTable.Choice> choose(Map<String, Object> values) {
        if (main.selection().isEmpty()) {
            return Optional.empty();
        }
        Selection selection = main.selection().get();
        if (!selection.names().isEmpty()) {
            return Optional.of(chooseByIdentifier(selection, values));
        }
        return Optional.of(choose(selection, Map.of()).orElseThrow(() -> noMatchingCase(null)));
    }

    /**
     * Chooses a case as a reader does, once it knows the header.
     *
     * @param selection the choice
     * @param identifiers values of the header that the choice needs, by their names
     * @return the case, or empty if no case matches
     */
    private Optional<SwitchTable.Choice> choose(Selection selection, Map<String, Object> identifiers) {
        return selection.choose(
                description.evaluator((_, name) -> identifiers.get(name), new LimitGuard(description.options())));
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
     * @param selection the choice
     * @param values values by key
     * @return the case
     */
    private SwitchTable.Choice chooseByIdentifier(Selection selection, Map<String, Object> values) {
        Findings known = findings();
        Map<Integer, SwitchTable.Choice> chosen = new LinkedHashMap<>();
        List<CodecFailure> failures = new ArrayList<>();
        for (Entry entry : known.entries()) {
            // A failure names the first identifier, usually the only one.
            String key = entry.fields().getFirst().key();
            if (entry.fields().stream().allMatch(field -> values.get(field.key()) != null)) {
                try {
                    SwitchTable.Choice choice = choose(selection, identifiers(entry, known, values))
                            .orElseThrow(() -> noMatchingCase(key));
                    if (entry.ranks().contains(choice.rank())) {
                        chosen.put(choice.rank(), choice);
                    } else {
                        failures.add(notGiven(known, choice, values));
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
            throw failures.isEmpty() ? noIdentifier(known, selection, values) : failures.getFirst();
        }
        return chosen.values().iterator().next();
    }

    /**
     * Creates the failure of a map that gives no identifier at all.
     *
     * @param known what was found in the description
     * @param selection the choice
     * @param values values by key
     * @return the failure, to be thrown. It names the first key that could give the identifier
     */
    private CodecFailure noIdentifier(Findings known, Selection selection, Map<String, Object> values) {
        List<SwitchTable.Choice> choices = selection.choices();
        if (choices.isEmpty()) {
            return noMatchingCase(null);
        }
        return known.entries().isEmpty()
                ? notGiven(known, choices.getFirst(), values) : required(known.entries().getFirst(), values);
    }

    /**
     * Creates the failure of a missing identifier (FR-ENC-022).
     *
     * @param entry fields that give it
     * @param values values by key
     * @return the failure, to be thrown. It names the first one that is missing
     */
    private static CodecFailure required(Entry entry, Map<String, Object> values) {
        String missing = entry.fields().stream().map(FieldPlace.Field::key).filter(key -> values.get(key) == null)
                .findFirst().orElse(entry.fields().getFirst().key());
        return CodecFailure.because(ErrorCode.IDENTIFIER_REQUIRED, "the map does not give the message identifier")
                .key(missing).build();
    }

    /**
     * Explains why the map does not give the identifier of a case, although another key designates this case.
     *
     * @param known what was found in the description
     * @param choice the case
     * @param values values by key
     * @return the failure, to be thrown
     */
    private CodecFailure notGiven(Findings known, SwitchTable.Choice choice, Map<String, Object> values) {
        for (Entry entry : known.entries()) {
            if (entry.ranks().contains(choice.rank())) {
                return required(entry, values);
            }
        }
        // A construct that is not supported may hide the identifier: its own failure tells more.
        FieldFinder finder = new FieldFinder(description, List.of(), List.of(), order);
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
     * Gives the identifiers that a reader of the header would get.
     *
     * @param entry fields of the case
     * @param known what was found in the description
     * @param values values by key
     * @return the identifiers, by the names that the description uses
     */
    private Map<String, Object> identifiers(Entry entry, Findings known, Map<String, Object> values) {
        Map<String, Object> identifiers = new HashMap<>();
        int index = 0;
        for (Map.Entry<String, FieldPlace.Field> one : known.identifiers().entrySet()) {
            FieldPlace.Field field = entry.fields().get(index);
            identifiers.put(one.getKey(), identifier(field, one.getValue(), values.get(field.key())));
            index++;
        }
        return identifiers;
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
        return new HeaderView(description).read(field, identifier, writer.bits(field.type(), value).bits());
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
     * Searches the identifiers in the header, then in each case.
     *
     * @return the findings
     */
    private Findings search() {
        SequencedMap<String, Expression.Reference> names = new LinkedHashMap<>();
        main.selection().ifPresent(one -> one.names().forEach(name -> names.put(FieldNames.nameOf(name), name)));
        List<Predicate<FieldPlace.Field>> wanted = new ArrayList<>();
        for (String name : names.keySet()) {
            wanted.add(field -> FieldNames.isNamed(field.key(), name));
        }
        FieldFinder header = new FieldFinder(description, wanted, List.of(), description.firstOrder());
        try {
            header.walker().walk(description.header());
        } catch (CodecFailure failure) {
            throw failure.locatedAt(header.walker().location(), Optional.of(header.walker().path())
                    .filter(path -> !path.isEmpty()), header.smallestSize());
        }
        SequencedMap<String, FieldPlace.Field> identifiers = new LinkedHashMap<>();
        for (Map.Entry<String, Expression.Reference> name : names.entrySet()) {
            // Raw data has no value in an expression (F-10).
            identifiers.put(name.getKey(), header.found(identifiers.size()).filter(field -> field.type().basic()
                            .map(BasicType::kind).filter(BasicType.Kind.BYTES::equals).isEmpty())
                    .orElseThrow(() -> FieldNames.unsupported(name.getValue())));
        }
        return new Findings(header.smallestSize(), identifiers, entries(List.copyOf(identifiers.values())));
    }

    /**
     * Searches the identifiers in each case.
     *
     * @param identifiers fields of the header
     * @return the fields found, each group with its cases
     */
    private List<Entry> entries(List<FieldPlace.Field> identifiers) {
        List<Entry> entries = new ArrayList<>();
        if (identifiers.isEmpty()) {
            return entries;
        }
        List<Predicate<FieldPlace.Field>> wanted = new ArrayList<>();
        for (FieldPlace.Field identifier : identifiers) {
            wanted.add(identifier::isSameAs);
        }
        List<FieldPlace> places = identifiers.stream().map(FieldPlace.Field::place).toList();
        // The search in one case has its own limits. This guard limits the sum of all of them (QR-SEC-002).
        LimitGuard total = new LimitGuard(description.options());
        for (SwitchTable.Choice choice : main.selection().orElseThrow().choices()) {
            FieldFinder finder = new FieldFinder(description, wanted, places, order);
            try {
                finder.walker().walk(main.type(), choice.content());
            } catch (CodecFailure _) {
                // Only a message that uses this case fails: it will meet the same construct (FR-DSC-006).
            }
            total.countSteps(finder.walker().work() + entries.size());
            List<FieldPlace.Field> fields = new ArrayList<>();
            for (int index = 0; index < identifiers.size(); index++) {
                finder.found(index).ifPresent(fields::add);
            }
            if (fields.size() == identifiers.size()) {
                add(entries, fields, choice.rank());
            }
        }
        return List.copyOf(entries);
    }

    /**
     * Adds fields, or a case to fields already known.
     *
     * @param entries the fields
     * @param fields the fields of the case
     * @param rank rank of the case
     */
    private static void add(List<Entry> entries, List<FieldPlace.Field> fields, int rank) {
        for (Entry entry : entries) {
            if (entry.fields().equals(fields)) {
                entry.ranks().add(rank);
                return;
            }
        }
        entries.add(new Entry(fields, new HashSet<>(Set.of(rank))));
    }
}
