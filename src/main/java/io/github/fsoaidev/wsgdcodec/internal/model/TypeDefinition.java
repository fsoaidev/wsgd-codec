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
package io.github.fsoaidev.wsgdcodec.internal.model;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import java.util.List;
import java.util.Optional;

/**
 * Type defined by the description.
 */
public sealed interface TypeDefinition {

    /**
     * Name of the type.
     *
     * @return the name
     */
    String name();

    /**
     * Place of the definition.
     *
     * @return the location
     */
    SourceLocation location();

    /**
     * Named integers.
     *
     * <p>An enum that copies or expands another refers to it: copying the members would let a short text
     * use a lot of memory.
     *
     * @param name the name
     * @param bits size
     * @param base enum whose members also belong to this one
     * @param members members added by this one, in the order of the text
     * @param location place of the first word
     */
    record Enumeration(
            String name, int bits, Optional<Enumeration> base, List<Member> members, SourceLocation location)
            implements TypeDefinition {

        /** Copies the list. */
        public Enumeration {
            members = List.copyOf(members);
        }
    }

    /**
     * Member of an enum.
     *
     * @param name the name
     * @param value its value
     */
    record Member(String name, long value) {
    }

    /**
     * Members packed into one unit.
     *
     * @param name the name
     * @param bits size
     * @param members the members, from the lowest bits up
     * @param location place of the first word
     */
    record Bitfield(
            String name, int bits, List<Statement> members, SourceLocation location)
            implements TypeDefinition {

        /** Copies the list. */
        public Bitfield {
            members = List.copyOf(members);
        }
    }

    /**
     * Sequence of fields and commands.
     *
     * @param name the name
     * @param body the content
     * @param location place of the first word
     */
    record Structure(String name, List<Statement> body, SourceLocation location) implements TypeDefinition {

        /** Copies the list. */
        public Structure {
            body = List.copyOf(body);
        }
    }

    /**
     * Choice of content.
     *
     * @param name the name
     * @param onValue true if it compares a value, false if its cases are conditions
     * @param cases the cases
     * @param location place of the first word
     */
    record Switch(
            String name, boolean onValue, List<Statement.Case> cases, SourceLocation location)
            implements TypeDefinition {

        /** Copies the list. */
        public Switch {
            cases = List.copyOf(cases);
        }
    }

    /**
     * Other name of a type.
     *
     * @param name the name
     * @param target the type, with its specifications
     * @param location place of the first word
     */
    record Alias(String name, FieldType.Named target, SourceLocation location) implements TypeDefinition {
    }
}
