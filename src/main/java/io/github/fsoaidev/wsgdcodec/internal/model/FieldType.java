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

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * Type given to a field.
 */
public sealed interface FieldType {

    /**
     * Dimensions, if the field is an array.
     *
     * @return the dimensions, in the order of the text; empty for a single value
     */
    List<Extent> dimensions();

    /**
     * Order of the dimensions in the message (AMB-60). The first index written changes the fastest.
     *
     * @return the ranks of the dimensions, the one that changes the slowest first
     */
    default List<Integer> order() {
        return IntStream.range(0, dimensions().size()).boxed().toList().reversed();
    }

    /**
     * Type called by its name.
     *
     * @param name a basic type, or a type of the description
     * @param argument size, or value given to a switch
     * @param specifications specifications added here; those of an alias are in its definition
     * @param dimensions dimensions of the array, then those of the array that an alias names
     * @param order order of the dimensions: the array of the alias is read whole for each element
     */
    record Named(
            String name, Optional<Extent> argument, Specifications specifications, List<Extent> dimensions,
            List<Integer> order) implements FieldType {

        /** Copies the lists. */
        public Named {
            dimensions = List.copyOf(dimensions);
            order = List.copyOf(order);
        }
    }

    /**
     * Structure written in place.
     *
     * @param body content
     * @param dimensions dimensions of the array
     */
    record InlineStruct(List<Statement> body, List<Extent> dimensions) implements FieldType {

        /** Copies the lists. */
        public InlineStruct {
            body = List.copyOf(body);
            dimensions = List.copyOf(dimensions);
        }
    }

    /**
     * Bitfield written in place.
     *
     * @param bits size
     * @param members members, from the lowest bits up
     * @param dimensions dimensions of the array
     */
    record InlineBitfield(int bits, List<Statement> members, List<Extent> dimensions) implements FieldType {

        /** Copies the lists. */
        public InlineBitfield {
            members = List.copyOf(members);
            dimensions = List.copyOf(dimensions);
        }
    }
}
