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

import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.FieldType;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Refuses the names that nothing can define before the place that uses them (FR-DSC-004). Used once.
 *
 * <p>The check goes once through each type that a message can reach, in the order of the message. It never refuses a
 * name by mistake: a type used at several places, or in a loop, may use whatever the whole message can define, and the
 * contents of every branch count as read. What remains fails when a message needs it.
 */
final class ScopeChecker {

    /** Finds the types. */
    private final Registry registry;

    /** What remains to be done, the next task first. A stack of tasks, since types can form a very long chain. */
    private final Deque<Runnable> tasks = new ArrayDeque<>();

    /** Names that the message can have defined so far. */
    private final Set<String> defined = new HashSet<>();

    /** Types already visited. */
    private final Set<String> visited = new HashSet<>();

    /** Types met more than once. */
    private final Set<String> repeated = new HashSet<>();

    /** Uses of names that were not defined yet. */
    private final List<Unknown> unknown = new ArrayList<>();

    /** Type being visited, or {@code null}. */
    private Holder holder;

    /**
     * Type being visited, inside another one.
     *
     * @param name its name
     * @param parent the other one, or {@code null}
     */
    private record Holder(String name, Holder parent) {
    }

    /**
     * Name used before its definition.
     *
     * @param name the name
     * @param reference the whole name, with its place
     * @param holder type that uses it
     */
    private record Unknown(String name, Expression.Reference reference, Holder holder) {
    }

    /**
     * Prepares the check.
     *
     * @param registry finds the types
     */
    private ScopeChecker(Registry registry) {
        this.registry = registry;
    }

    /**
     * Checks the names used by the messages of a description.
     *
     * @param layout settings of the protocol file
     * @param registry finds the types
     */
    static void check(MessageLayout layout, Registry registry) {
        ScopeChecker checker = new ScopeChecker(registry);
        // The values of the header remain known, even if the main type does not hold it: only a message can tell.
        checker.defined.addAll(FieldsInside.of(layout.headerType(), registry));
        checker.run(layout.headerType());
        checker.run(layout.fromSide().name());
        if (!layout.toSide().name().equals(layout.fromSide().name())) {
            checker.run(layout.toSide().name());
        }
        checker.refuse();
    }

    /**
     * Goes through a type of the protocol file.
     *
     * @param type its name
     */
    private void run(String type) {
        enterType(type);
        while (!tasks.isEmpty()) {
            tasks.pop().run();
        }
    }

    /** Fails if a name used before its definition cannot be defined by another path. */
    private void refuse() {
        for (Unknown one : unknown) {
            boolean isPossible = false;
            for (Holder type = one.holder(); type != null; type = type.parent()) {
                isPossible |= repeated.contains(type.name());
            }
            if (!isPossible || !defined.contains(one.name())) {
                throw Problems.unreachable(one.name(), one.reference().location());
            }
        }
    }

    /**
     * Plans the visit of a type called by its name.
     *
     * @param name its name
     */
    private void enterType(String name) {
        TypeDefinition type = registry.findType(name).orElse(null);
        if (type == null) {
            return;
        }
        if (!visited.add(name)) {
            repeated.add(name);
            return;
        }
        Holder outside = holder;
        tasks.push(() -> holder = outside);
        switch (type) {
            case TypeDefinition.Structure one -> plan(one.body());
            case TypeDefinition.Bitfield one -> plan(one.members());
            case TypeDefinition.Switch one -> planCases(one.cases());
            case TypeDefinition.Alias one -> tasks.push(() -> planType(one.target()));
            case TypeDefinition.Enumeration _ -> { }
        }
        holder = new Holder(name, outside);
    }

    /**
     * Plans the visit of a content. The tasks are pushed from the last one, so that they run in order.
     *
     * @param statements the content
     */
    private void plan(List<Statement> statements) {
        for (Statement statement : statements.reversed()) {
            tasks.push(() -> visit(statement));
        }
    }

    /**
     * Plans the visit of the cases of a switch.
     *
     * @param cases the cases
     */
    private void planCases(List<Statement.Case> cases) {
        for (Statement.Case one : cases.reversed()) {
            plan(one.body());
            one.label().ifPresent(this::planUse);
        }
    }

    /**
     * Plans the check of an expression.
     *
     * @param expression the expression
     */
    private void planUse(Expression expression) {
        tasks.push(() -> use(expression));
    }

    /**
     * Visits a statement.
     *
     * @param statement the statement
     */
    private void visit(Statement statement) {
        switch (statement) {
            case Statement.Field field -> {
                field.name().ifPresent(defined::add);
                planType(field.type());
            }
            case Statement.Variable variable -> {
                use(variable.value());
                defined.add(variable.name());
            }
            case Statement.Assignment assignment -> {
                use(assignment.value());
                use(assignment.target());
            }
            case Statement.If choice -> {
                plan(choice.otherwise());
                for (Statement.Branch branch : choice.branches().reversed()) {
                    plan(branch.body());
                    planUse(branch.condition());
                }
            }
            case Statement.Loop loop -> {
                // An iteration can use what the previous one has read.
                int before = unknown.size();
                tasks.push(() -> unknown.subList(before, unknown.size())
                        .removeIf(one -> defined.contains(one.name())));
                planUse(loop.control());
                plan(loop.body());
            }
            case Statement.ValueSwitch one -> {
                planCases(one.cases());
                planUse(one.selector());
            }
            case Statement.ConditionSwitch one -> planCases(one.cases());
            case Statement.PositionMove move -> use(move.offset());
            // The arguments of a function can name what it gives back.
            case Statement.Invocation _, Statement.Jump _, Statement.Return _, Statement.DecoderChange _,
                    Statement.PositionMark _, Statement.ByteOrderChange _, Statement.ReportedProblem _ -> { }
        }
    }

    /**
     * Plans the visit of the type of a field.
     *
     * @param type the type
     */
    private void planType(FieldType type) {
        type.dimensions().forEach(this::use);
        switch (type) {
            case FieldType.Named named -> {
                named.argument().ifPresent(this::use);
                Specifications specifications = named.specifications();
                specifications.integerExpression().ifPresent(this::planUse);
                specifications.floatExpression().ifPresent(this::planUse);
                enterType(named.name());
            }
            case FieldType.InlineStruct struct -> plan(struct.body());
            case FieldType.InlineBitfield bitfield -> plan(bitfield.members());
        }
    }

    /**
     * Checks a size.
     *
     * @param extent the size
     */
    private void use(Extent extent) {
        extent.value().ifPresent(this::use);
    }

    /**
     * Checks the names of an expression.
     *
     * @param expression the expression
     */
    private void use(Expression expression) {
        for (Expression.Reference reference : NamesInside.of(expression).references()) {
            String first = reference.segments().getFirst().name();
            boolean isOther = BuiltIns.GLOBAL.equals(first) || BuiltIns.UNSUPPORTED_VALUES.contains(first)
                    || BuiltIns.LOCAL_VALUES.contains(first);
            Optional<String> missing = isOther ? Optional.empty() : reference.segments().stream()
                    .map(Expression.Segment::name).filter(name -> !defined.contains(name)).findFirst();
            missing.ifPresent(name -> unknown.add(new Unknown(name, reference, holder)));
        }
    }
}
