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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.FieldType;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Finds the fields that lead to a size, directly or through variables and {@code set} (ADR 0033).
 *
 * <p>A name that a structure uses after its own field designates this field. For any other name, every field that has
 * the same last part counts: only a message tells which one is met last (AMB-12).
 */
final class SizeNames {

    /**
     * Field or variable, in the text of the description.
     *
     * @param name its name
     * @param location its place
     */
    private record Declaration(String name, SourceLocation location) {
    }

    /** Largest number of types searched one inside the other. */
    private static final int LARGEST_DEPTH = 16;

    /** Largest number of statements read to compare the names: types without a name can hold each other. */
    private static final int LARGEST_WORK = 1_000_000;

    /** Finds the types. */
    private final TypeResolver types;

    /** The fields and the variables, by name. */
    private final Map<String, Set<Declaration>> declared = new HashMap<>();

    /** What the value of a field or of a variable can come from, by {@code var} and {@code set}. */
    private final Map<Declaration, Set<Object>> sources = new HashMap<>();

    /** What the sizes use: a {@link Declaration}, or a name for all those that have it. */
    private final Set<Object> direct = new HashSet<>();

    /** Places of the fields whose keys can be taken for those of another one. */
    private final Set<SourceLocation> confusable = new HashSet<>();

    /** Number of statements read to compare the names. */
    private int work;

    /** True if the names were not all compared: any field can then have the keys of another one. */
    private boolean isIncomplete;

    /** What the names designate at the current place, if this structure tells it for certain. */
    private Map<String, Declaration> known = new HashMap<>();

    /** Names that the current branch declares or changes. */
    private Set<String> changed = new HashSet<>();

    /** True if a size is not a plain number. */
    private boolean hasSizesToFind;

    /**
     * Reads a description.
     *
     * @param types finds the types
     * @param definitions the types of the description
     */
    SizeNames(TypeResolver types, Collection<TypeDefinition> definitions) {
        this.types = types;
        for (TypeDefinition one : definitions) {
            known = new HashMap<>();
            switch (one) {
                case TypeDefinition.Structure structure -> structure(structure.body());
                case TypeDefinition.Bitfield bitfield -> structure(bitfield.members());
                case TypeDefinition.Switch choice -> choice.cases().forEach(each -> structure(each.body()));
                case TypeDefinition.Alias alias -> type(alias.target());
                case TypeDefinition.Enumeration _ -> { }
            }
        }
    }

    /**
     * Tells whether a size of the description is not a plain number.
     *
     * @return true if one of them must be found
     */
    boolean hasSizesToFind() {
        return hasSizesToFind;
    }

    /**
     * Fields that lead to the sizes of the description.
     *
     * @return their places
     */
    Set<SourceLocation> lengths() {
        return Set.copyOf(leadingTo(direct).stream().map(Declaration::location).toList());
    }

    /**
     * Tells whether the keys of a field can be taken for those of another field of the same structure: they have the
     * same name, and one of them is in a loop, or they have none.
     *
     * @param location place of the field
     * @return true if they can
     */
    boolean isConfusable(SourceLocation location) {
        return isIncomplete || confusable.contains(location);
    }

    /**
     * Names that lead to an expression, through variables and {@code set}.
     *
     * @param expression the expression
     * @return the last part of each name
     */
    Set<String> namesLeadingTo(Expression expression) {
        Set<Object> names = new HashSet<>(in(expression));
        Set<String> found = new HashSet<>(in(expression));
        leadingTo(names).forEach(one -> found.add(one.name()));
        return Set.copyOf(found);
    }

    /**
     * Finds what leads to some values.
     *
     * @param values fields, or names
     * @return the fields and the variables, those of the values included
     */
    private Set<Declaration> leadingTo(Set<Object> values) {
        Set<Object> met = new HashSet<>(values);
        Set<Declaration> found = new HashSet<>();
        Deque<Object> open = new ArrayDeque<>(values);
        while (!open.isEmpty()) {
            Object value = open.pop();
            Set<Declaration> behind = value instanceof Declaration one ? Set.of(one)
                    : declared.getOrDefault(value, Set.of());
            for (Declaration one : behind) {
                if (found.add(one)) {
                    for (Object source : sources.getOrDefault(one, Set.of())) {
                        if (met.add(source)) {
                            open.push(source);
                        }
                    }
                }
            }
        }
        return found;
    }

    /**
     * Gives the last part of the names of an expression.
     *
     * @param expression the expression
     * @return the names
     */
    private static Set<String> in(Expression expression) {
        Set<String> names = new HashSet<>();
        for (Expression.Reference reference : FieldNames.in(expression)) {
            names.add(reference.segments().getLast().name());
        }
        return names;
    }

    /**
     * Reads the content of a structure, or of a bitfield.
     *
     * @param body the content
     */
    private void structure(List<Statement> body) {
        branch(body);
        Map<String, List<Place>> places = new HashMap<>();
        place(body, false, 0, places);
        for (List<Place> same : places.values()) {
            // A loop without any iteration gives no key: the next one with this name takes its keys.
            if (same.size() > 1 && same.stream().anyMatch(Place::isRepeated)) {
                same.forEach(one -> confusable.add(one.location()));
            }
        }
    }

    /**
     * Place of a field.
     *
     * @param location its place in the description
     * @param isRepeated true if a loop holds it
     */
    private record Place(SourceLocation location, boolean isRepeated) {
    }

    /**
     * Sorts the fields whose keys start at the same place, by name.
     *
     * @param body the content
     * @param isRepeated true if a loop holds it
     * @param depth number of types around it
     * @param places receives the places of the fields
     */
    private void place(
            List<Statement> body, boolean isRepeated, int depth, Map<String, List<Place>> places) {
        work += body.size();
        if (depth > LARGEST_DEPTH || work > LARGEST_WORK || isIncomplete) {
            isIncomplete = true;
            return;
        }
        for (Statement statement : body) {
            switch (statement) {
                case Statement.Field field when field.name().isEmpty() -> {
                    if (!field.type().dimensions().isEmpty()) {
                        // Its keys have no name: they start with the index of the element, whatever the loop.
                        places.computeIfAbsent("", _ -> new ArrayList<>())
                                .addAll(Collections.nCopies(isRepeated ? 2 : 1, new Place(field.location(), true)));
                    }
                    TypeDefinition inside = types.resolve(field.type(), field.location()).definition().orElse(null);
                    if (field.type().dimensions().isEmpty() && inside instanceof TypeDefinition.Structure structure) {
                        place(structure.body(), isRepeated, depth + 1, places);
                    } else if (field.type().dimensions().isEmpty()
                            && inside instanceof TypeDefinition.Bitfield bitfield) {
                        place(bitfield.members(), isRepeated, depth + 1, places);
                    } else if (inside instanceof TypeDefinition.Switch choice) {
                        choice.cases().forEach(one -> place(one.body(), isRepeated, depth + 1, places));
                    }
                }
                case Statement.Field field -> places.computeIfAbsent(field.name().get(), _ -> new ArrayList<>())
                        .add(new Place(field.location(), isRepeated));
                case Statement.Variable variable -> places.computeIfAbsent(variable.name(), _ -> new ArrayList<>())
                        .add(new Place(variable.location(), isRepeated));
                case Statement.If choice -> {
                    choice.branches().forEach(one -> place(one.body(), isRepeated, depth, places));
                    place(choice.otherwise(), isRepeated, depth, places);
                }
                case Statement.ValueSwitch choice ->
                        choice.cases().forEach(one -> place(one.body(), isRepeated, depth, places));
                case Statement.ConditionSwitch choice ->
                        choice.cases().forEach(one -> place(one.body(), isRepeated, depth, places));
                case Statement.Loop loop -> place(loop.body(), true, depth, places);
                default -> { }
            }
        }
    }

    /**
     * Reads a content.
     *
     * @param body the content
     */
    private void statements(List<Statement> body) {
        for (Statement statement : body) {
            switch (statement) {
                case Statement.Field field -> {
                    type(field.type());
                    ResolvedType type = types.resolve(field.type(), field.location());
                    if (!type.isMadeOfBits() && type.basic().isEmpty()) {
                        // Its fields can have any name used until now.
                        known.clear();
                    }
                    field.name().ifPresent(name -> declare(new Declaration(name, field.location())));
                }
                case Statement.Variable variable -> {
                    type(variable.type());
                    Declaration one = new Declaration(variable.name(), variable.location());
                    comesFrom(one, variable.value());
                    declare(one);
                }
                case Statement.Assignment change -> assignment(change);
                case Statement.If choice -> {
                    choice.branches().forEach(branch -> branch(branch.body()));
                    branch(choice.otherwise());
                }
                case Statement.ValueSwitch choice -> cases(choice.cases());
                case Statement.ConditionSwitch choice -> cases(choice.cases());
                case Statement.Loop loop -> {
                    if (loop.hasSize()) {
                        size(loop.control());
                    }
                    // An iteration sees the fields of the one before it.
                    known.clear();
                    statements(loop.body());
                    known.clear();
                }
                default -> { }
            }
        }
    }

    /**
     * Notes a field or a variable.
     *
     * @param one the field or the variable
     */
    private void declare(Declaration one) {
        declared.computeIfAbsent(one.name(), _ -> new HashSet<>()).add(one);
        known.put(one.name(), one);
        changed.add(one.name());
    }

    /**
     * Reads a command that changes a value.
     *
     * @param change the command
     */
    private void assignment(Statement.Assignment change) {
        Object target = designated(change.target());
        if (target instanceof Declaration one) {
            comesFrom(one, change.value());
        } else {
            // Read before every field is known: this one stands for all those that have the name.
            Declaration any = new Declaration((String) target, change.location());
            declared.computeIfAbsent(any.name(), _ -> new HashSet<>()).add(any);
            comesFrom(any, change.value());
            known.remove(any.name());
        }
    }

    /**
     * Reads a content that a message may not have. What it declares may not be there after it.
     *
     * @param body the content
     */
    private void branch(List<Statement> body) {
        Set<String> outside = changed;
        changed = new HashSet<>();
        statements(body);
        // Nothing is copied: a description can have many branches, and many names before them.
        changed.forEach(known::remove);
        outside.addAll(changed);
        changed = outside;
    }

    /**
     * Reads the cases of a switch.
     *
     * @param cases the cases
     */
    private void cases(List<Statement.Case> cases) {
        cases.forEach(one -> branch(one.body()));
    }

    /**
     * Reads the sizes of a type.
     *
     * @param type the type
     */
    private void type(FieldType type) {
        type.dimensions().forEach(this::extent);
        switch (type) {
            // For another type, the argument is a value.
            case FieldType.Named named -> named.argument().filter(_ -> types.find(named.name()).basic().isPresent())
                    .ifPresent(this::extent);
            case FieldType.InlineStruct struct -> structure(struct.body());
            case FieldType.InlineBitfield bitfield -> structure(bitfield.members());
        }
    }

    /**
     * Reads a size.
     *
     * @param extent the size
     */
    private void extent(Extent extent) {
        Optional<Expression> value = extent.value();
        if (value.isPresent()) {
            size(value.get());
        } else {
            hasSizesToFind = true;
        }
    }

    /**
     * Reads a size that is not open.
     *
     * @param value the size
     */
    private void size(Expression value) {
        if (!(value instanceof Expression.IntegerValue)) {
            hasSizesToFind = true;
            FieldNames.in(value).forEach(one -> direct.add(designated(one)));
        }
    }

    /**
     * Finds what a name designates.
     *
     * @param reference the name
     * @return a {@link Declaration}, or the last part of the name if only a message tells it
     */
    private Object designated(Expression.Reference reference) {
        String name = reference.segments().getLast().name();
        Declaration one = reference.segments().size() == 1 ? known.get(name) : null;
        return one == null ? name : one;
    }

    /**
     * Notes where a value comes from.
     *
     * @param one the field or the variable that receives it
     * @param value the expression that gives it
     */
    private void comesFrom(Declaration one, Expression value) {
        Set<Object> found = sources.computeIfAbsent(one, _ -> new HashSet<>());
        FieldNames.in(value).forEach(name -> found.add(designated(name)));
    }
}
