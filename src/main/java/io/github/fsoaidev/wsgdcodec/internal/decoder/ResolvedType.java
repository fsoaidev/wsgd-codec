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
package io.github.fsoaidev.wsgdcodec.internal.decoder;

import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.List;
import java.util.Optional;

/**
 * Type of a field, once its aliases are followed. Either the basic type or the definition is present.
 *
 * @param name name of the type behind the aliases, empty for a type written in place
 * @param basic the basic type
 * @param definition the type of the description; never an alias
 * @param argument size, or value given to a switch
 * @param specifications specifications of the field and of its aliases
 */
record ResolvedType(
        String name,
        Optional<BasicType> basic,
        Optional<TypeDefinition> definition,
        Optional<Extent> argument,
        Specifications specifications) {

    /** No specification at all. */
    private static final Specifications NONE = new Specifications(Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), List.of(), Optional.empty(), Optional.empty());

    /**
     * Creates a type without argument nor specification.
     *
     * @param name its name
     * @param basic the basic type, if it is one
     * @param definition its definition, if it has one
     * @return the type
     */
    static ResolvedType of(String name, Optional<BasicType> basic, Optional<TypeDefinition> definition) {
        return new ResolvedType(name, basic, definition, Optional.empty(), NONE);
    }

    /**
     * Adds what stands where the type is used. A specification given there replaces the same one of an alias
     * (AMB-39).
     *
     * @param given argument given there, if any
     * @param added specifications given there
     * @return the new type
     */
    ResolvedType with(Optional<Extent> given, Specifications added) {
        return new ResolvedType(name, basic, definition, given.or(() -> argument), new Specifications(
                added.noStatement().or(specifications::noStatement),
                added.quantum().or(specifications::quantum),
                added.offset().or(specifications::offset),
                added.integerExpression().or(specifications::integerExpression),
                added.floatExpression().or(specifications::floatExpression),
                added.ranges().isEmpty() ? specifications.ranges() : added.ranges(),
                added.byteOrder().or(specifications::byteOrder),
                added.decoder().or(specifications::decoder)));
    }
}
