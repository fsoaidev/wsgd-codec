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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.FieldType;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Finds a field of several bytes that a message can hold before any byte order is stated (AMB-10). Used once.
 *
 * <p>Each type is studied alone, in the order of the text, where a type follows those that it uses. A type that is
 * only declared before its use needs a second round.
 */
final class OrderChecker {

    /** Number of rounds over the types. */
    private static final int ROUNDS = 2;

    /** What is known of a content without any field of several bytes, nor any order. */
    private static final Effect NONE = new Effect(Optional.empty(), false);

    /** What is known of each type, by its name. */
    private final Map<String, Effect> effects = new HashMap<>();

    /** Names of the types that give one value: the place to report is the one of their field. */
    private final Set<String> values = new HashSet<>();

    /**
     * What a content does.
     *
     * @param unordered its first field of several bytes that no order precedes in this content
     * @param states true if a byte order is always in effect after it
     */
    private record Effect(Optional<SourceLocation> unordered, boolean states) {
    }

    /**
     * Studies the types.
     *
     * @param types the types, in the order of the text
     */
    private OrderChecker(Iterable<TypeDefinition> types) {
        for (int round = 0; round < ROUNDS; round++) {
            for (TypeDefinition type : types) {
                effects.put(type.name(), effect(type));
            }
        }
    }

    /**
     * Finds the first field concerned: in the header, then in the main types, which start with the order that the
     * header leaves (AMB-30).
     *
     * @param types the types of the description, in the order of the text
     * @param layout settings of the protocol file
     * @return the place of the field, or empty if there is none
     */
    static Optional<SourceLocation> find(Iterable<TypeDefinition> types, MessageLayout layout) {
        OrderChecker checker = new OrderChecker(types);
        Effect header = checker.effects.getOrDefault(layout.headerType(), NONE);
        if (header.unordered().isPresent() || header.states()) {
            return header.unordered();
        }
        return checker.effects.getOrDefault(layout.fromSide().name(), NONE).unordered()
                .or(() -> checker.effects.getOrDefault(layout.toSide().name(), NONE).unordered());
    }

    /**
     * Studies a type.
     *
     * @param type the type
     * @return its effect
     */
    private Effect effect(TypeDefinition type) {
        return switch (type) {
            case TypeDefinition.Structure one -> sequence(one.body());
            case TypeDefinition.Bitfield one -> {
                values.add(one.name());
                yield value(one.bits(), one.location());
            }
            case TypeDefinition.Enumeration one -> {
                values.add(one.name());
                yield value(one.bits(), one.location());
            }
            case TypeDefinition.Switch one -> cases(one.cases());
            case TypeDefinition.Alias one -> {
                String target = one.target().name();
                if (values.contains(target) || BasicType.of(target).isPresent()) {
                    values.add(one.name());
                }
                yield field(one.target(), one.location());
            }
        };
    }

    /**
     * Studies a value.
     *
     * @param bits its size
     * @param location its place
     * @return its effect: the order matters beyond one byte
     */
    private static Effect value(int bits, SourceLocation location) {
        return bits > Byte.SIZE ? new Effect(Optional.of(location), false) : NONE;
    }

    /**
     * Studies the type of a field. An order given to it applies to all of it, and to nothing else (AMB-40).
     *
     * @param type the type
     * @param location place of the field
     * @return its effect
     */
    private Effect field(FieldType type, SourceLocation location) {
        return switch (type) {
            case FieldType.InlineStruct struct -> sequence(struct.body());
            case FieldType.InlineBitfield bitfield -> value(bitfield.bits(), location);
            case FieldType.Named named -> {
                if (named.specifications().byteOrder().isPresent()) {
                    yield NONE;
                }
                Optional<BasicType> basic = BasicType.of(named.name());
                if (basic.isPresent()) {
                    yield value(basic.get().bits(), location);
                }
                Effect effect = effects.getOrDefault(named.name(), NONE);
                yield effect.unordered().isPresent() && values.contains(named.name())
                        ? new Effect(Optional.of(location), false) : effect;
            }
        };
    }

    /**
     * Studies statements that follow one another.
     *
     * @param statements the statements
     * @return their effect
     */
    private Effect sequence(List<Statement> statements) {
        for (Statement statement : statements) {
            Effect effect = effect(statement);
            if (effect.unordered().isPresent() || effect.states()) {
                return effect;
            }
        }
        return NONE;
    }

    /**
     * Studies a statement.
     *
     * @param statement the statement
     * @return its effect
     */
    private Effect effect(Statement statement) {
        return switch (statement) {
            case Statement.ByteOrderChange _ -> new Effect(Optional.empty(), true);
            case Statement.Field one -> field(one.type(), one.location());
            case Statement.If one -> {
                Effect all = sequence(one.otherwise());
                for (Statement.Branch branch : one.branches().reversed()) {
                    all = either(sequence(branch.body()), all);
                }
                yield all;
            }
            // It may have no iteration, or leave the first one before its end.
            case Statement.Loop one -> new Effect(sequence(one.body()).unordered(), false);
            case Statement.ValueSwitch one -> cases(one.cases());
            case Statement.ConditionSwitch one -> cases(one.cases());
            default -> NONE;
        };
    }

    /**
     * Studies the cases of a switch.
     *
     * @param cases the cases
     * @return their effect
     */
    private Effect cases(List<Statement.Case> cases) {
        // Without a default, a message may hold nothing of it.
        boolean hasDefault = cases.stream().anyMatch(one -> one.label().isEmpty());
        Effect all = new Effect(Optional.empty(), hasDefault);
        for (Statement.Case one : cases.reversed()) {
            all = either(sequence(one.body()), all);
        }
        return all;
    }

    /**
     * Joins two contents of which a message holds one.
     *
     * @param first a content
     * @param second another one
     * @return the effect of both
     */
    private static Effect either(Effect first, Effect second) {
        return new Effect(first.unordered().or(second::unordered), first.states() && second.states());
    }
}
