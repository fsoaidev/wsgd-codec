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

import java.nio.ByteOrder;

/**
 * Does something with each field that {@link ContentWalker} meets. It asks the walker for the key and the place.
 */
public interface FieldHandler {

    /**
     * Handles a value, outside a bitfield.
     *
     * @param type its type: never a structure, a bitfield, nor a type that is skipped
     * @param order order of its bytes
     */
    void value(ResolvedType type, ByteOrder order);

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
     */
    void member(ResolvedType type);

    /** Ends the current bitfield. */
    void closeBitfield();

    /** Handles a problem that the description reports. */
    void reportedProblem();

    /**
     * Tells whether the rest of the content is of no interest.
     *
     * @return true to stop
     */
    default boolean isDone() {
        return false;
    }
}
