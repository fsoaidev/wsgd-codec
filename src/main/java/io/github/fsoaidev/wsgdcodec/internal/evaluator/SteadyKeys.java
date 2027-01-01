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
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tells which contents give a key in every message, whatever it holds: only then do the keys tell how many elements
 * there are (ADR 0033). Threads can share it.
 *
 * <p>The types are searched once, when the description is loaded, and in a time in proportion to it.
 */
public final class SteadyKeys {

    /** Finds the types. */
    private final TypeResolver types;

    /** Finds the fields whose keys can be taken for those of another one. */
    private final SizeNames names;

    /** Names of the structures and of the bitfields that always give a key. */
    private final Set<String> steady = new HashSet<>();

    /** Fields of the loops, by the place of the loop. */
    private final Map<SourceLocation, Set<String>> loops = new ConcurrentHashMap<>();

    /**
     * Searches the types.
     *
     * @param types finds the types
     * @param definitions the types of the description
     * @param names finds the fields whose keys can be taken for those of another one
     */
    SteadyKeys(TypeResolver types, Collection<TypeDefinition> definitions, SizeNames names) {
        this.types = types;
        this.names = names;
        Map<String, List<String>> holders = new HashMap<>();
        Deque<String> open = new ArrayDeque<>();
        for (TypeDefinition one : definitions) {
            List<String> held = new ArrayList<>();
            if (isSteady(bodyOf(one), held) && steady.add(one.name())) {
                open.add(one.name());
            }
            held.forEach(name -> holders.computeIfAbsent(name, _ -> new ArrayList<>()).add(one.name()));
        }
        while (!open.isEmpty()) {
            for (String holder : holders.getOrDefault(open.remove(), List.of())) {
                if (steady.add(holder)) {
                    open.add(holder);
                }
            }
        }
    }

    /**
     * Gives the content of a structure or of a bitfield.
     *
     * @param type the type
     * @return its content, or nothing for another type
     */
    private static List<Statement> bodyOf(TypeDefinition type) {
        return switch (type) {
            case TypeDefinition.Structure structure -> structure.body();
            case TypeDefinition.Bitfield bitfield -> bitfield.members();
            default -> List.of();
        };
    }

    /**
     * Tells whether each value of a type gives a key.
     *
     * @param type the type
     * @return true if it is certain
     */
    public boolean isSteady(ResolvedType type) {
        return isSteady(type, new ArrayList<>());
    }

    /**
     * Tells whether each value of a type gives a key.
     *
     * @param type the type
     * @param held receives the names of the types that can make it certain
     * @return true if it is already certain
     */
    private boolean isSteady(ResolvedType type, List<String> held) {
        if (type.basic().isPresent()) {
            return type.basic().get().kind() != BasicType.Kind.SKIPPED;
        }
        TypeDefinition definition = type.definition().orElseThrow();
        if (definition.name().isEmpty()) {
            return isSteady(bodyOf(definition), held);
        }
        held.add(definition.name());
        return definition instanceof TypeDefinition.Enumeration || steady.contains(definition.name());
    }

    /**
     * Tells whether a content gives a key each time.
     *
     * @param body the content
     * @param held receives the names of the types that can make it certain
     * @return true if it is already certain
     */
    private boolean isSteady(List<Statement> body, List<String> held) {
        for (Statement statement : body) {
            if (statement instanceof Statement.Field field && isSteady(field, held)) {
                return true;
            }
            if (canJump(statement)) {
                return false;
            }
        }
        return false;
    }

    /**
     * Tells whether a field gives a key each time.
     *
     * @param field the field
     * @param held receives the names of the types that can make it certain
     * @return true if it is already certain
     */
    private boolean isSteady(Statement.Field field, List<String> held) {
        for (Extent dimension : field.type().dimensions()) {
            if (dimension.kind() != Extent.Kind.AT_LEAST_ONE && !(dimension.value().orElse(null)
                    instanceof Expression.IntegerValue size && size.value() > 0)) {
                return false;
            }
        }
        ResolvedType type = types.resolve(field.type(), field.location());
        // A size that is not one skips the field.
        return type.argument().flatMap(Extent::value).filter(one -> !(one instanceof Expression.IntegerValue))
                .isEmpty() && isSteady(type, held);
    }

    /**
     * Tells whether a statement can end the iteration that holds it.
     *
     * @param statement the statement
     * @return true if it can
     */
    private static boolean canJump(Statement statement) {
        return switch (statement) {
            case Statement.Jump _, Statement.If _, Statement.ValueSwitch _, Statement.ConditionSwitch _ -> true;
            default -> false;
        };
    }

    /**
     * Gives the names of the fields of a loop, if one of them at least gives a key in every iteration.
     *
     * @param loop the loop
     * @return the names; empty if the keys do not tell the number of iterations
     */
    public Set<String> fields(Statement.Loop loop) {
        return loops.computeIfAbsent(loop.location(), _ -> {
            Set<String> found = new LinkedHashSet<>();
            if (isSteadyLoop(loop.body())) {
                collect(loop.body(), found);
            }
            return Set.copyOf(found);
        });
    }

    /**
     * Tells whether every iteration of a loop gives a key that belongs to this loop.
     *
     * @param body content of the loop
     * @return true if it is certain
     */
    private boolean isSteadyLoop(List<Statement> body) {
        for (Statement statement : body) {
            if (statement instanceof Statement.Field field && nameOf(field).isPresent()
                    && isSteady(field, new ArrayList<>())) {
                return true;
            }
            if (canJump(statement)) {
                return false;
            }
        }
        return false;
    }

    /**
     * Gives the name of a field, if its keys belong to no other one.
     *
     * @param field the field
     * @return the name, or empty
     */
    private Optional<String> nameOf(Statement.Field field) {
        return field.name().filter(_ -> !names.isConfusable(field.location()));
    }

    /**
     * Collects the fields of a loop.
     *
     * @param body a content
     * @param found receives the names
     */
    private void collect(List<Statement> body, Set<String> found) {
        for (Statement statement : body) {
            switch (statement) {
                case Statement.Field field -> nameOf(field).ifPresent(found::add);
                case Statement.If choice -> {
                    choice.branches().forEach(one -> collect(one.body(), found));
                    collect(choice.otherwise(), found);
                }
                case Statement.ValueSwitch choice -> choice.cases().forEach(one -> collect(one.body(), found));
                case Statement.ConditionSwitch choice -> choice.cases().forEach(one -> collect(one.body(), found));
                case Statement.Loop loop -> collect(loop.body(), found);
                default -> { }
            }
        }
    }
}
