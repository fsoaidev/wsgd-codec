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
import io.github.fsoaidev.wsgdcodec.internal.evaluator.OrderChange;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription.MainType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Selection;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.SwitchTable;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Unsupported;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.keys.ReservedKeys;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Chooses the content of the messages of one main type, from the key {@code @id} of the map. Threads can share it.
 *
 * <p>A reader takes the identifier from the header, then starts again from the first byte with the main type. So the
 * chosen case tells which of its fields takes the same bits as the identifier in the header (ADR 0032).
 */
final class ContentChooser {

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** The main type. */
    private final MainType main;

    /** What was found in the description, or {@code null} before the first message. */
    private volatile Findings findings;

    /** Field of each case that takes the same bits as the identifier, by the rank of the case. */
    private final Map<Integer, FieldPlace.Field> fields = new ConcurrentHashMap<>();

    /**
     * What encoding needs to know of a header.
     *
     * @param headerBits its smallest size in bits
     * @param identifier the field that chooses the content, if there is a choice
     * @param orders its commands that change the byte order
     */
    private record Findings(long headerBits, Optional<FieldPlace.Field> identifier, List<OrderChange> orders) {
    }

    /**
     * Content chosen.
     *
     * @param choice the case
     * @param identifier the identifier that chose it
     */
    record Chosen(SwitchTable.Choice choice, Identifier identifier) {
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
     * Chooses the content of a message (FR-ENC-022).
     *
     * @param values values by key
     * @return the case with its identifier, or empty if the main type is not a switch
     */
    Optional<Chosen> choose(Map<String, Object> values) {
        if (main.selection().isEmpty()) {
            return Optional.empty();
        }
        Selection selection = main.selection().get();
        if (selection.fields().isEmpty()) {
            throw required("no field of the header chooses the content, so the map cannot name the message");
        }
        FieldPlace.Field header = findings().identifier().orElseThrow();
        Object value = values.get(ReservedKeys.IDENTIFIER);
        if (value == null) {
            throw required("the map does not give the message identifier");
        }
        long bits;
        Object seen;
        try {
            LimitGuard limits = new LimitGuard(description.options());
            ValueWriter writer = new ValueWriter(description, limits::countSteps);
            ResolvedType type = description.transformed(header.type(), limits);
            if (type.isMadeOfBits()) {
                bits = writer.bits(type, value).bits() & -1L >>> Long.SIZE - type.bits();
            } else {
                // Checked as it will be when it is written: a reader gets the same text.
                writer.providedBytes(type, value);
                bits = 0;
            }
            seen = writer.seen(type, value, bits);
        } catch (CodecFailure failure) {
            throw CodecFailure.because(failure.code(), failure.getMessage()).key(ReservedKeys.IDENTIFIER)
                    .location(failure.location().orElse(null)).build();
        }
        SwitchTable.Choice choice = HeaderCheck.choose(description, selection, seen)
                .orElseThrow(() -> CodecFailure.because(ErrorCode.NO_MATCHING_CASE,
                                "no case of the switch matches the message identifier, and there is no default")
                        .key(ReservedKeys.IDENTIFIER).location(main.type().definition().orElseThrow().location())
                        .build());
        // Searched for the first message of this case, then kept.
        FieldPlace.Field content = fields.get(choice.rank());
        if (content == null) {
            content = search(header, choice);
            fields.put(choice.rank(), content);
        }
        return Optional.of(new Chosen(choice, new Identifier(header, content, value, bits, seen)));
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
     * Commands of the header that change the byte order, as far as they are known without any message. In a message, a
     * condition decides of some of them, and others follow a text.
     *
     * @return the commands
     */
    List<OrderChange> headerOrders() {
        return findings().orders();
    }

    /**
     * Creates the failure of a missing identifier.
     *
     * @param text what is wrong
     * @return the failure, to be thrown
     */
    private static CodecFailure required(String text) {
        return CodecFailure.because(ErrorCode.IDENTIFIER_REQUIRED, text).key(ReservedKeys.IDENTIFIER).build();
    }

    /**
     * Gives what encoding needs to know of the header. This is searched for the first message, then kept: an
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
     * Searches the identifier in the header.
     *
     * @return the findings
     */
    private Findings search() {
        List<Expression.Reference> names = main.selection().map(Selection::fields).orElse(List.of());
        List<Predicate<FieldPlace.Field>> wanted = new ArrayList<>();
        for (Expression.Reference reference : names) {
            String name = FieldNames.nameOf(reference);
            wanted.add(field -> FieldNames.isNamed(field.key(), name));
        }
        FieldFinder finder = new FieldFinder(description, wanted);
        try {
            finder.walker().walk(description.header());
        } catch (CodecFailure failure) {
            throw failure.locatedAt(finder.walker().location(), Optional.of(finder.walker().path())
                    .filter(path -> !path.isEmpty()), finder.smallestSize());
        }
        Optional<FieldPlace.Field> identifier = Optional.empty();
        for (int index = 0; index < names.size(); index++) {
            Expression.Reference name = names.get(index);
            // Raw data has no value in an expression (F-10).
            FieldPlace.Field field = finder.found(index).filter(one -> one.type().basic()
                            .map(BasicType::kind).filter(BasicType.Kind.BYTES::equals).isEmpty())
                    .orElseThrow(() -> FieldNames.unsupported(name));
            if (identifier.isPresent() && !identifier.get().equals(field)) {
                throw Unsupported.because("a message chosen by several fields of its header")
                        .location(name.location()).build();
            }
            identifier = Optional.of(field);
        }
        return new Findings(finder.smallestSize(), identifier, finder.walker().headerOrders());
    }

    /**
     * Searches the identifier in a case.
     *
     * @param header field of the header
     * @param choice the case
     * @return the field that takes the same bits
     */
    private FieldPlace.Field search(FieldPlace.Field header, SwitchTable.Choice choice) {
        FieldFinder finder = new FieldFinder(
                description, List.of(header::isSameAs), List.of(header.place()), findings().orders());
        try {
            finder.walker().walk(main.type(), choice.content());
        } catch (CodecFailure failure) {
            // Before the identifier: this construct may hide it.
            throw failure.locatedAt(finder.walker().location(), Optional.empty(), 0);
        }
        return finder.found(0).orElseThrow(() -> Unsupported.because(
                        "a message whose content does not hold the identifier as the header does")
                .location(main.type().definition().orElseThrow().location()).build());
    }
}
