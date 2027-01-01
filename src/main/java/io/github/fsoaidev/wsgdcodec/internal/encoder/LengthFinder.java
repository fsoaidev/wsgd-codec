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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldNames;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription.MainType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.SwitchTable;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Unsupported;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.util.ArrayList;
import java.util.HashSet;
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

    /** What was found, by the rank of the case. */
    private final Map<Integer, Set<Mark>> found = new ConcurrentHashMap<>();

    /**
     * Field of a content that takes the bits of a length of the header.
     *
     * @param location place of its statement
     * @param name its key, without any index nor number
     */
    record Mark(Optional<SourceLocation> location, String name) {
    }

    /**
     * Prepares a main type.
     *
     * @param description what the messages of the description share
     * @param main the main type
     */
    LengthFinder(PreparedDescription description, MainType main) {
        this.description = description;
        this.main = main;
    }

    /**
     * Finds the fields of a content on which the total length depends. This is searched for the first message, then
     * kept.
     *
     * @param choice case of the main type, if it is a switch on a value
     * @return the fields; empty if the total length is constant, or if the description states none
     */
    Set<Mark> find(Optional<SwitchTable.Choice> choice) {
        Expression expression = description.layout().totalLength().orElse(null);
        if (expression == null || FieldNames.in(expression).isEmpty()) {
            return Set.of();
        }
        int rank = choice.map(SwitchTable.Choice::rank).orElse(NO_RANK);
        Set<Mark> known = found.get(rank);
        if (known == null) {
            known = search(expression, choice);
            found.put(rank, known);
        }
        return known;
    }

    /**
     * Gives the name of a field as the marks hold it.
     *
     * @param key its key, or its path
     * @return the name
     */
    static String nameOf(String key) {
        return FieldNames.withoutIndexes(key).replaceAll("#\\d+", "");
    }

    /**
     * Searches the fields in the header, then in the content.
     *
     * @param expression the total length
     * @param choice case of the main type, if there is one
     * @return the fields of the content
     */
    private Set<Mark> search(Expression expression, Optional<SwitchTable.Choice> choice) {
        Set<String> names = description.namesLeadingTo(expression);
        List<FieldPlace.Field> fields = new ArrayList<>();
        FieldFinder header = new FieldFinder(description, List.of(field -> {
            String name = nameOf(field.key());
            if (field.place().unitStart() >= 0 && field.type().isMadeOfBits()
                    && names.contains(name.substring(name.lastIndexOf('.') + 1))) {
                fields.add(field);
            }
            return false;
        }));
        header.walker().walk(description.header());
        if (fields.isEmpty()) {
            throw FieldNames.unsupported(expression);
        }
        Set<Mark> marks = new HashSet<>();
        Set<FieldPlace> met = new HashSet<>();
        List<Predicate<FieldPlace.Field>> wanted = new ArrayList<>();
        FieldFinder[] content = new FieldFinder[1];
        for (FieldPlace.Field one : fields) {
            wanted.add(field -> {
                if (field.isSameAs(one)) {
                    met.add(one.place());
                    marks.add(new Mark(content[0].walker().location(), nameOf(field.key())));
                }
                return false;
            });
        }
        content[0] = new FieldFinder(description, wanted, fields.stream().map(FieldPlace.Field::place).toList(),
                header.walker().headerOrders());
        walk(content[0], choice);
        for (FieldPlace.Field one : fields) {
            if (!met.contains(one.place())) {
                throw Unsupported.because("a message whose content does not hold the total length as the header does")
                        .location(main.type().definition().orElseThrow().location()).build();
            }
        }
        return Set.copyOf(marks);
    }

    /**
     * Goes through a content.
     *
     * @param finder the search
     * @param choice case of the main type, if there is one
     */
    private void walk(FieldFinder finder, Optional<SwitchTable.Choice> choice) {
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
    }
}
