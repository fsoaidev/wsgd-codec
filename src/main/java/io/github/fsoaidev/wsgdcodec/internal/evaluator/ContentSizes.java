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
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.UnaryOperator;

/**
 * Finds the sizes of a message that is being written, from its content (ADR 0033).
 */
public interface ContentSizes {

    /** Size that goes up to the end of the message. */
    long ANY = -1;

    /** The same, but with one element at least. */
    long AT_LEAST_ONE = -2;

    /** Size that is negative, or that is not an integer. */
    long INVALID = -3;

    /**
     * Field whose sizes are not all known.
     *
     * @param path its path
     * @param type type of one element, with its aliases followed
     * @param counts number of elements of each dimension, in the order of the text: a {@code Long}, which can be a
     *     constant of this interface, or a {@link Pending} value
     * @param bytes size of a text or of raw data, of the same kinds; empty if there is none to find
     */
    record Request(String path, ResolvedType type, List<Object> counts, Optional<Object> bytes) {

        /** Copies the list. */
        public Request {
            counts = List.copyOf(counts);
        }
    }

    /**
     * Sizes of a field.
     *
     * @param counts number of elements of each dimension
     * @param bytes size of a text or of raw data, if it was to be found
     */
    record Found(List<Long> counts, OptionalLong bytes) {

        /** Copies the list. */
        public Found {
            counts = List.copyOf(counts);
        }
    }

    /**
     * Finds the sizes of a field, and notes that the lengths must give them.
     *
     * @param field the field
     * @return its sizes, or empty to skip it
     */
    Optional<Found> field(Request field);

    /**
     * Finds the size of a text or of raw data that goes up to the end.
     *
     * @param type its type
     * @param path its path
     * @return the size in bytes
     */
    long openBytes(ResolvedType type, String path);

    /**
     * Notes that a content goes up to the end. A reader must stop at the same place.
     *
     * @param start offset of its first bit, or of the first bit of its last element
     * @param count number of its elements; {@link #ANY} for a text or raw data
     * @param isOneNeeded true if a first element is always read
     */
    void open(long start, long count, boolean isOneNeeded);

    /**
     * Finds the number of iterations of a loop that has a size.
     *
     * @param loop the loop
     * @param size its size, as the description states it
     * @param paths gives the path of a field of the loop, without the number of any iteration of this loop
     * @return the number, or empty to follow the size known at this point
     */
    OptionalLong iterations(Statement.Loop loop, Pending size, UnaryOperator<String> paths);

    /**
     * Notes the size of a loop once it is written.
     *
     * @param size its size, as the description states it
     * @param end what its iterations wrote
     * @param location place of the loop
     */
    void loop(Pending size, LoopEnd end, SourceLocation location);

    /**
     * What the iterations of a loop wrote.
     *
     * @param unitBits number of bits that the size counts at once
     * @param bits number of bits written
     * @param lastStart number of bits before the last iteration, or -1 if there was none
     * @param isLeft true if {@code break} left the loop
     */
    record LoopEnd(int unitBits, long bits, long lastStart, boolean isLeft) {
    }

    /**
     * Notes a calculation that a reader does too.
     *
     * @param value its result
     */
    void calculated(Pending value);
}
