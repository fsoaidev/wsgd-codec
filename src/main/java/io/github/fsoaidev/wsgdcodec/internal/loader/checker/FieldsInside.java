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
package io.github.fsoaidev.wsgdcodec.internal.loader.checker;

import io.github.fsoaidev.wsgdcodec.internal.model.FieldType;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds the names of the fields and variables that a type holds, at any depth.
 */
final class FieldsInside {

    /** Names found so far. */
    private final Set<String> names = new HashSet<>();

    /** Names of the types already found. */
    private final Set<String> knownTypes = new HashSet<>();

    /** Names of the types still to visit. */
    private final Deque<String> pending = new ArrayDeque<>();

    /** Not used elsewhere: {@link #of} creates the only instances. */
    private FieldsInside() {
    }

    /**
     * Finds the fields of a type.
     *
     * @param type name of the type
     * @param registry knows the types
     * @return the names
     */
    static Set<String> of(String type, Registry registry) {
        FieldsInside found = new FieldsInside();
        found.addType(type);
        // A loop, since a description can hold a very long chain of types.
        while (!found.pending.isEmpty()) {
            registry.findType(found.pending.pop()).ifPresent(found::visit);
        }
        return found.names;
    }

    /**
     * Plans the visit of a type, once.
     *
     * @param name name of the type
     */
    private void addType(String name) {
        if (knownTypes.add(name)) {
            pending.push(name);
        }
    }

    /**
     * Visits a type.
     *
     * @param type the type
     */
    private void visit(TypeDefinition type) {
        switch (type) {
            case TypeDefinition.Structure structure -> visit(structure.body());
            case TypeDefinition.Bitfield bitfield -> visit(bitfield.members());
            case TypeDefinition.Switch one -> visitCases(one.cases());
            case TypeDefinition.Alias alias -> addType(alias.target().name());
            case TypeDefinition.Enumeration _ -> { }
        }
    }

    /**
     * Visits a content.
     *
     * @param statements the content
     */
    private void visit(List<Statement> statements) {
        for (Statement statement : statements) {
            switch (statement) {
                case Statement.Field field -> {
                    field.name().ifPresent(names::add);
                    visit(field.type());
                }
                case Statement.Variable variable -> names.add(variable.name());
                case Statement.If choice -> {
                    choice.branches().forEach(branch -> visit(branch.body()));
                    visit(choice.otherwise());
                }
                case Statement.Loop loop -> visit(loop.body());
                case Statement.ValueSwitch one -> visitCases(one.cases());
                case Statement.ConditionSwitch one -> visitCases(one.cases());
                default -> { }
            }
        }
    }

    /**
     * Visits the type of a field.
     *
     * @param type the type
     */
    private void visit(FieldType type) {
        switch (type) {
            case FieldType.Named named -> addType(named.name());
            case FieldType.InlineStruct struct -> visit(struct.body());
            case FieldType.InlineBitfield bitfield -> visit(bitfield.members());
        }
    }

    /**
     * Visits the cases of a switch.
     *
     * @param cases the cases
     */
    private void visitCases(List<Statement.Case> cases) {
        cases.forEach(one -> visit(one.body()));
    }
}
