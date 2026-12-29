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

import java.util.Set;

/**
 * Value that the map does not give for certain while a message is written: the total length, a value written for a
 * missing one, or what is calculated from them (ADR 0030).
 */
public interface Pending {

    /**
     * Gives the value supposed. Fails if there is none.
     *
     * @return the value, as the expressions see it
     */
    Object suppose();

    /** Notes that the content of the message depends on this value: it must be right in the end. */
    void rely();

    /** Notes that this value gives the size of a loop. */
    default void relyForSize() {
        rely();
    }

    /**
     * Tells whether this value replaces one that is missing.
     *
     * @return true if it does
     */
    default boolean isDefault() {
        return false;
    }

    /**
     * Gives the values that this one comes from. They are never calculated from others: a variable changed many times
     * would otherwise form a very long chain.
     *
     * @return the values
     */
    default Set<Pending> sources() {
        return Set.of(this);
    }
}
