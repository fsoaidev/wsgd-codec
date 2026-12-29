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

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.failure.SafeText;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Values met in one message, by the names that the expressions use. Used by one thread.
 *
 * <p>Only the names that the description uses are kept, each under the full name and under each end of it. So a value
 * is found at once, however many precede it (QR-PER-001). The last one met wins (F-45).
 */
final class MessageValues {

    /** First parts of names that the library does not know, or not yet (F-15, F-47, F-58, F-64). */
    private static final Set<String> UNSUPPORTED = Set.of("pinfo", "this_msg", "nil", "this", "internal_frame");

    /** Names used by the expressions: the last part, with the largest number of parts. */
    private final Map<String, Integer> usedNames;

    /** Last value of each name. */
    private final Map<String, Slot> slots = new HashMap<>();

    /** Counts the names copied. */
    private final LimitGuard limits;

    /** Uncertain values used by the current calculation, or {@code null} if its result decides of the content. */
    private Set<Pending> supposed;

    /**
     * Creates an empty message.
     *
     * @param usedNames last part of each name used, with the largest number of parts
     * @param limits counts the work
     */
    MessageValues(Map<String, Integer> usedNames, LimitGuard limits) {
        this.usedNames = usedNames;
        this.limits = limits;
    }

    /**
     * Value of a field or of a variable. {@code set} can change it.
     */
    static final class Slot {

        /** Its type. */
        private final ResolvedType type;

        /** True for a variable that the map holds. */
        private final boolean isVariable;

        /** Its key, and where it was found. */
        private Seen seen;

        /**
         * Creates a value.
         *
         * @param type its type
         * @param isVariable true for a variable that the map holds
         * @param seen the value
         */
        Slot(ResolvedType type, boolean isVariable, Seen seen) {
            this.type = type;
            this.isVariable = isVariable;
            this.seen = seen;
        }

        /**
         * Its type.
         *
         * @return the type
         */
        ResolvedType type() {
            return type;
        }

        /**
         * Tells whether this is a variable that the map holds.
         *
         * @return false for a field, and for global data
         */
        boolean isVariable() {
            return isVariable;
        }

        /**
         * The value, with its key and its place.
         *
         * @return the value
         */
        Seen seen() {
            return seen;
        }

        /**
         * Changes the value.
         *
         * @param content the new one
         */
        void change(Object content) {
            seen = new Seen(seen.key(), content, seen.bitOffset());
        }
    }

    /**
     * Result of a calculation that only a variable receives.
     *
     * @param value the result, or {@code null} after a failure
     * @param failure the failure, or {@code null}
     * @param supposed uncertain values that it used
     * @param <T> type of the result
     */
    record Supposition<T>(T value, CodecFailure failure, Set<Pending> supposed) {

        /** Copies the set. */
        Supposition {
            supposed = Set.copyOf(supposed);
        }

        /**
         * Gives what the expressions will see.
         *
         * @param content the value, if there is no failure
         * @return the same value, or an uncertain one
         */
        Object content(Object content) {
            if (failure == null && supposed.isEmpty()) {
                return content;
            }
            return new Pending() {
                /**
                 * Gives the value supposed.
                 *
                 * @return the value
                 */
                @Override
                public Object suppose() {
                    if (failure != null) {
                        throw failure;
                    }
                    return content;
                }

                /** Relies on every value used. */
                @Override
                public void rely() {
                    supposed.forEach(Pending::rely);
                }

                /**
                 * Gives the values used.
                 *
                 * @return the values
                 */
                @Override
                public Set<Pending> sources() {
                    return supposed;
                }
            };
        }
    }

    /**
     * Keeps the value of global data. It has its full name only.
     *
     * @param name its full name, with the indexes of its arrays
     * @param type its type
     * @param seen the value
     */
    void addGlobal(String name, ResolvedType type, Seen seen) {
        slots.put(name, new Slot(type, false, seen));
    }

    /**
     * Keeps the value of a field, if an expression can use it.
     *
     * @param name its full name, with the indexes of its arrays
     * @param type its type
     * @param seen the value
     */
    void add(String name, ResolvedType type, Seen seen) {
        add(name, new Slot(type, false, seen));
    }

    /**
     * Keeps the value of a variable, if an expression can use it.
     *
     * @param name its full name, with the indexes of its arrays
     * @param type its type
     * @param seen the value
     */
    void addVariable(String name, ResolvedType type, Seen seen) {
        add(name, new Slot(type, true, seen));
    }

    /**
     * Keeps a value under each name that can designate it.
     *
     * @param name its full name, with the indexes of its arrays
     * @param slot the value
     */
    private void add(String name, Slot slot) {
        int start = name.lastIndexOf('.') + 1;
        int index = name.indexOf('[', start);
        Integer parts = usedNames.get(name.substring(start, index < 0 ? name.length() : index));
        if (parts == null) {
            return;
        }
        for (int part = 1; part < parts && start > 0; part++) {
            limits.countStep(name.length() - start);
            slots.put(name.substring(start), slot);
            start = name.lastIndexOf('.', start - 2) + 1;
        }
        limits.countStep(name.length() - start);
        slots.put(name.substring(start), slot);
    }

    /**
     * Finds a value for a setting of the protocol file, and counts the search.
     *
     * @param reference the name, whose indexes are plain numbers
     * @return the value
     */
    Slot find(Expression.Reference reference) {
        // A setting can hold any number of names.
        limits.countStep(0);
        return find(reference, FieldNames.nameOf(reference));
    }

    /**
     * Finds a value.
     *
     * @param reference the name, as it is written
     * @param name the same, with its indexes calculated
     * @return the value
     */
    Slot find(Expression.Reference reference, String name) {
        Slot slot = slots.get(name);
        if (slot != null) {
            return slot;
        }
        if (UNSUPPORTED.contains(reference.segments().getFirst().name())) {
            throw Unsupported.because("this value").location(reference.location()).build();
        }
        // The indexes can come from the message: they are not shown (QR-SEC-006).
        String written = reference.segments().stream().map(Expression.Segment::name).collect(Collectors.joining("."));
        throw Operations.noResult("'" + SafeText.of(written) + "' has no value at this point of the message",
                reference.location());
    }

    /**
     * Gives a value to an expression.
     *
     * @param reference the name, as it is written
     * @param name the same, with its indexes calculated
     * @return a {@code Long}, a {@code Double} or a {@code String}
     */
    Object value(Expression.Reference reference, String name) {
        Object content = find(reference, name).seen().content();
        if (content instanceof byte[]) {
            throw Operations.noResult("raw data has no value in an expression", reference.location());
        }
        if (!(content instanceof Pending pending)) {
            return content;
        }
        Object value = pending.suppose();
        if (supposed == null) {
            pending.rely();
        } else {
            for (Pending source : pending.sources()) {
                // One default value is enough: a loop could add any number of them.
                if (!source.isDefault() || supposed.stream().noneMatch(Pending::isDefault)) {
                    supposed.add(source);
                }
            }
        }
        return value;
    }

    /**
     * Calculates the size of a loop. It cannot come from a missing value: the size would be 0 without a word.
     *
     * @param work the calculation
     * @return the result
     */
    Object size(Supplier<Object> work) {
        Supposition<Object> found = suppose(work, null);
        found.supposed().forEach(Pending::relyForSize);
        return found.value();
    }

    /**
     * Runs a calculation whose result goes to a variable. Nothing depends on it yet, so the total length may be
     * missing.
     *
     * @param work the calculation
     * @param accepted code of the failures that wait until the variable is used, or {@code null} for none
     * @param <T> type of the result
     * @return the result
     */
    <T> Supposition<T> suppose(Supplier<T> work, ErrorCode accepted) {
        supposed = new HashSet<>();
        try {
            return new Supposition<>(work.get(), null, supposed);
        } catch (CodecFailure failure) {
            if (failure.code() != accepted) {
                throw failure;
            }
            return new Supposition<>(null, failure, supposed);
        } finally {
            supposed = null;
        }
    }
}
