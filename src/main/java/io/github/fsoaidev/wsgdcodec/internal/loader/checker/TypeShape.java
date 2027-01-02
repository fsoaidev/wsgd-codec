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

import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * What the checks need to know about a type, once its aliases are followed.
 *
 * @param category kind of type
 * @param root name of the type behind the aliases
 * @param basic the basic type, if it is one
 * @param bits size, or 0 if it is not fixed
 * @param hasArgument true if an alias already gives the size, or the value of the switch
 * @param dimensions dimensions of the array that an alias names, none otherwise (AMB-34)
 * @param transformations specifications that already transform the values of an alias: {@code q}, {@code o},
 *     {@code tei} or {@code tef}
 */
record TypeShape(
        Category category, String root, Optional<BasicType> basic, int bits, boolean hasArgument,
        List<Extent> dimensions, Set<String> transformations) {

    /** Copies the lists. */
    TypeShape {
        dimensions = List.copyOf(dimensions);
        transformations = Set.copyOf(transformations);
    }

    /**
     * Kind of type.
     */
    enum Category {

        /** Built into the language. */
        BASIC,

        /** Defined by {@code enum}. */
        ENUM,

        /** Defined by {@code bitfield}. */
        BITFIELD,

        /** Defined by {@code struct}. */
        STRUCT,

        /** Defined by {@code switch} or {@code switch_expr}. */
        SWITCH,

        /** Accepts several types: only for parameters. */
        OPEN
    }

    /**
     * Describes a basic type.
     *
     * @param name its name
     * @param type the type
     * @return its shape
     */
    static TypeShape of(String name, BasicType type) {
        return new TypeShape(Category.BASIC, name, Optional.of(type), type.bits(), false, List.of(), Set.of());
    }

    /**
     * Describes a type of the description.
     *
     * @param category kind of type
     * @param name its name
     * @param bits size, or 0 if it is not fixed
     * @return its shape
     */
    static TypeShape of(Category category, String name, int bits) {
        return new TypeShape(category, name, Optional.empty(), bits, false, List.of(), Set.of());
    }

    /**
     * Describes an alias of this type that also gives the argument.
     *
     * @return the shape of the alias
     */
    TypeShape withArgument() {
        return new TypeShape(category, root, basic, bits, true, dimensions, transformations);
    }

    /**
     * Describes an alias of an array of this type (AMB-34).
     *
     * @param all dimensions of the array, those of this type included
     * @return the shape of the alias
     */
    TypeShape withDimensions(List<Extent> all) {
        return new TypeShape(category, root, basic, bits, hasArgument, all, transformations);
    }

    /**
     * Describes an alias that transforms the values of this type.
     *
     * @param all specifications that transform them, those of this type included
     * @return the shape of the alias
     */
    TypeShape withTransformations(Set<String> all) {
        return new TypeShape(category, root, basic, bits, hasArgument, dimensions, all);
    }

    /**
     * Tells whether the type is an alias of an array.
     *
     * @return true if it is
     */
    boolean isArray() {
        return !dimensions.isEmpty();
    }

    /**
     * Tells whether the type is one of some basic kinds.
     *
     * @param kinds the kinds
     * @return true if it is a basic type of one of these kinds
     */
    boolean isBasic(BasicType.Kind... kinds) {
        return basic.isPresent() && List.of(kinds).contains(basic.get().kind());
    }

    /**
     * Tells whether the type holds integers or floats, which {@code ns} and transformations need.
     *
     * @return true if it does
     */
    boolean isNumber() {
        return basic.isPresent() && basic.get().isNumber();
    }

    /**
     * Tells whether a variable can have this type.
     *
     * @return true for an enum, and for a basic type that expressions can use
     */
    boolean isSimple() {
        return category == Category.ENUM
                || category == Category.BASIC && !isBasic(BasicType.Kind.BYTES, BasicType.Kind.SKIPPED);
    }

    /**
     * Tells whether the type accepts a size, or a value to compare.
     *
     * @return true if parentheses may follow its name
     */
    boolean acceptsArgument() {
        return !hasArgument
                && (category == Category.SWITCH || isBasic(BasicType.Kind.TEXT, BasicType.Kind.BYTES));
    }
}
