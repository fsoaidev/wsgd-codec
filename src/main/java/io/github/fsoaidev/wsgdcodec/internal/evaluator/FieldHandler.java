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
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.nio.ByteOrder;
import java.util.Optional;

/**
 * Does something with each field that {@link ContentWalker} meets. It asks the walker for the key and the place.
 */
public interface FieldHandler {

    /**
     * Handles a value, outside a bitfield.
     *
     * @param type its type: never a structure, a bitfield, nor a type that is skipped
     * @param order order of its bytes
     * @return the value, as a reader of the message sees it; {@code null} without any message
     */
    Seen value(ResolvedType type, ByteOrder order);

    /**
     * Handles bits that are not in the map.
     *
     * @param bits their number, or 0 for those that remain in the current byte
     */
    void skip(int bits);

    /**
     * Starts a bitfield.
     *
     * @param bits its size
     * @param order order of its bytes
     */
    void openBitfield(int bits, ByteOrder order);

    /**
     * Handles a member of the current bitfield. The first one has the lowest bits (FR-DEC-011).
     *
     * @param type its type, made of bits
     * @return the value, as a reader of the message sees it; {@code null} without any message
     */
    Seen member(ResolvedType type);

    /** Ends the current bitfield. */
    void closeBitfield();

    /**
     * Handles a variable, or an element of it (FR-MAP-007).
     *
     * @param type its type
     * @param value its value; {@code null} if it is not known
     * @return its key and its place; what they hold is not used
     */
    Seen variable(ResolvedType type, FieldValue value);

    /** Handles a problem that the description reports. */
    void reportedProblem();

    /** Handles a switch inside the content that has no case for its value (AMB-15). */
    void noMatchingCase();

    /**
     * Tells whether there is a message. Otherwise nothing can be calculated, and the walk goes through every content
     * that a message could have.
     *
     * @return true if there is one
     */
    default boolean hasMessage() {
        return true;
    }

    /**
     * Tells how much of the message is processed.
     *
     * @return the number of bits since its start
     */
    default long position() {
        throw new IllegalStateException("there is no message");
    }

    /**
     * Without any message, tells what precedes the current place and has no fixed size.
     *
     * @return a text that is the same for the same contents; empty if every size is known
     */
    default String texts() {
        return "";
    }

    /**
     * Gives what finds the sizes of the message from its content, if it is being written.
     *
     * @return the finder, or empty if the message or the description gives the sizes
     */
    default Optional<ContentSizes> contentSizes() {
        return Optional.empty();
    }

    /**
     * Tells how much of the message is left. Asked only while a message is read.
     *
     * @return the number of bits before its end
     */
    default long remaining() {
        throw new IllegalStateException("the end of the message is not known");
    }

    /** Notes that a size is negative, or is not an integer: its field is skipped (FR-DEC-028). */
    default void invalidSize() {
        // Only what the caller sees must tell it.
    }

    /** Notes that the size of a loop is negative: the loop is skipped (AMB-50). */
    default void negativeLoopSize() {
        // Nothing to do, unless the caller reports it.
    }

    /** Notes that the last iteration of a loop went past the size of this loop (AMB-50). */
    default void loopSizeExceeded() {
        // Only what the caller sees must tell it.
    }

    /**
     * Notes that, without any message, contents follow of which a message holds one at most, or that it repeats.
     *
     * @param place statement that chooses between them, or that repeats them
     * @param isLoop true if they can be repeated
     */
    default void openBranches(Optional<SourceLocation> place, boolean isLoop) {
        throw new IllegalStateException("there is a message");
    }

    /**
     * Notes the end of these contents.
     *
     * @param isLoop true if they can be repeated
     */
    default void closeBranches(boolean isLoop) {
        throw new IllegalStateException("there is a message");
    }

    /**
     * Notes that, without any message, a value can be changed by {@code set}.
     *
     * @param target its name
     */
    default void loseValue(Expression.Reference target) {
        throw new IllegalStateException("there is a message");
    }

    /**
     * Tells whether the rest of the content is of no interest.
     *
     * @return true to stop
     */
    default boolean isDone() {
        return false;
    }
}
