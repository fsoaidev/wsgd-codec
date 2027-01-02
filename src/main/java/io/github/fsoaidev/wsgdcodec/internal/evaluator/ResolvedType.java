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

import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Type of a field, once its aliases are followed. Either the basic type or the definition is present.
 *
 * @param name name of the type behind the aliases, empty for a type written in place
 * @param basic the basic type
 * @param definition the type of the description; never an alias
 * @param argument size, or value given to a switch
 * @param specifications specifications of the field and of its aliases
 * @param isMember true for a member of a bitfield, where an enum has no sign (AMB-38)
 * @param transformation what {@code tei} or {@code tef} does at the place of the field, once a message reaches it
 */
public record ResolvedType(
        String name,
        Optional<BasicType> basic,
        Optional<TypeDefinition> definition,
        Optional<Extent> argument,
        Specifications specifications,
        boolean isMember,
        Optional<Transformation> transformation) {

    /** Basic type of the texts that also end with the line. */
    private static final String LINE_TYPE = "string_nl";

    /** No specification at all. */
    static final Specifications NONE = new Specifications(Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), List.of(), Optional.empty(), Optional.empty());

    /**
     * Creates a type without argument nor specification.
     *
     * @param name its name
     * @param basic the basic type, if it is one
     * @param definition its definition, if it has one
     * @return the type
     */
    public static ResolvedType of(String name, Optional<BasicType> basic, Optional<TypeDefinition> definition) {
        return new ResolvedType(name, basic, definition, Optional.empty(), NONE, false, Optional.empty());
    }

    /**
     * Tells whether a value of this type is made of bits.
     *
     * @return true for a number, a boolean and an enum
     */
    public boolean isMadeOfBits() {
        return isEnum() || basic.isPresent() && switch (basic.get().kind()) {
            case SIGNED, UNSIGNED, FLOAT, BOOLEAN -> true;
            case TEXT, BYTES, SKIPPED -> false;
        };
    }

    /**
     * Tells whether this type is an enum.
     *
     * @return true for an enum
     */
    public boolean isEnum() {
        return definition.orElse(null) instanceof TypeDefinition.Enumeration;
    }

    /**
     * Size of a value.
     *
     * @return the size in bits; 0 for a basic type without a size of its own
     */
    public int bits() {
        return definition.orElse(null) instanceof TypeDefinition.Enumeration enumeration
                ? enumeration.bits() : basic.orElseThrow().bits();
    }

    /**
     * Tells whether an end of line ends this text (F-09).
     *
     * @return true for {@code string_nl}
     */
    public boolean endsAtLine() {
        return LINE_TYPE.equals(name);
    }

    /**
     * Adds what stands where the type is used. A specification given there replaces the same one of an alias. The
     * bounds add up, those of the alias first (AMB-39).
     *
     * @param given argument given there, if any
     * @param added specifications given there
     * @return the new type
     */
    public ResolvedType with(Optional<Extent> given, Specifications added) {
        return new ResolvedType(name, basic, definition, given.or(() -> argument), new Specifications(
                added.noStatement().or(specifications::noStatement),
                added.quantum().or(specifications::quantum),
                added.offset().or(specifications::offset),
                added.integerExpression().or(specifications::integerExpression),
                added.floatExpression().or(specifications::floatExpression),
                Stream.concat(specifications.bounds().stream(), added.bounds().stream()).toList(),
                added.byteOrder().or(specifications::byteOrder),
                added.decoder().or(specifications::decoder)), isMember, Optional.empty());
    }

    /**
     * Gives this type to a member of a bitfield.
     *
     * @return the new type
     */
    ResolvedType asMember() {
        return new ResolvedType(name, basic, definition, argument, specifications, true, transformation);
    }

    /**
     * Gives to this type the transformation of one field, with what its expression sees there.
     *
     * @param one the transformation
     * @return the same type with it
     */
    ResolvedType transformedBy(Transformation one) {
        return new ResolvedType(name, basic, definition, argument, specifications, isMember, Optional.of(one));
    }
}
