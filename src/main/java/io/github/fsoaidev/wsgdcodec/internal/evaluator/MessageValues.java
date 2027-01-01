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

import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.failure.SafeText;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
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

    /** True while a calculation runs of which nothing depends yet on the result. */
    private boolean isDelayed;

    /** True if this calculation has used an uncertain value. */
    private boolean isUncertain;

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
     * Value of a field or of a variable. {@code set} can change it, for the expressions only.
     */
    static final class Slot {

        /** Its key, and where it was found. */
        private Seen seen;

        /**
         * Creates a value.
         *
         * @param seen the value
         */
        Slot(Seen seen) {
            this.seen = seen;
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
         * @param content the new one, of any kind (AMB-47)
         */
        void change(Object content) {
            seen = new Seen(seen.key(), content, seen.bitOffset());
        }
    }

    /**
     * Keeps the value of global data. It has its full name only.
     *
     * @param name its full name, with the indexes of its arrays
     * @param seen the value
     */
    void addGlobal(String name, Seen seen) {
        slots.put(name, new Slot(seen));
    }

    /**
     * Keeps the value of a field or of a variable, if an expression can use it, under each name that can designate it.
     * Without its indexes, the name of an array gives the last element met (AMB-12).
     *
     * @param name its full name, with the indexes of its arrays
     * @param seen the value
     */
    void add(String name, Seen seen) {
        int start = name.lastIndexOf('.') + 1;
        int index = name.indexOf('[', start);
        Integer parts = usedNames.get(name.substring(start, index < 0 ? name.length() : index));
        if (parts == null) {
            return;
        }
        Slot slot = new Slot(seen);
        add(name, parts, slot);
        if (name.indexOf('[') >= 0) {
            add(FieldNames.withoutIndexes(name), parts, slot);
        }
    }

    /**
     * Keeps a value under each end of a name.
     *
     * @param name the name
     * @param parts largest number of parts that an expression uses
     * @param slot the value
     */
    private void add(String name, int parts, Slot slot) {
        int start = name.lastIndexOf('.') + 1;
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
        throw missing(reference);
    }

    /**
     * Creates the failure of a name that has no value.
     *
     * @param reference the name, as it is written
     * @return the failure, to be thrown
     */
    static CodecFailure missing(Expression.Reference reference) {
        // The indexes can come from the message: they are not shown (QR-SEC-006).
        String written = reference.segments().stream().map(Expression.Segment::name).collect(Collectors.joining("."));
        return Operations.noResult("'" + SafeText.of(written) + "' has no value at this point of the message",
                reference.location());
    }

    /**
     * Refuses what no expression can use.
     *
     * @param content a certain value
     * @param reference its name, as it is written
     * @return the same value
     */
    static Object usable(Object content, Expression.Reference reference) {
        if (content instanceof byte[]) {
            throw Operations.noResult("raw data has no value in an expression", reference.location());
        }
        if (content instanceof Unhandled unhandled) {
            throw unhandled.failure().get();
        }
        return content;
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
        if (!(content instanceof Pending pending)) {
            return usable(content, reference);
        }
        if (isDelayed) {
            isUncertain = true;
            return pending.suppose();
        }
        // First, since this can calculate the value again.
        pending.rely();
        return pending.suppose();
    }

    /**
     * Runs a calculation of which nothing depends yet on the result.
     *
     * @param work the calculation
     * @return the result, or empty if it uses a value that is not certain yet. The calculation may then have failed
     */
    Optional<Object> delayed(Supplier<Object> work) {
        isDelayed = true;
        isUncertain = false;
        try {
            Object result = work.get();
            return isUncertain ? Optional.empty() : Optional.of(result);
        } catch (CodecFailure failure) {
            if (isUncertain) {
                return Optional.empty();
            }
            throw failure;
        } finally {
            isDelayed = false;
        }
    }
}
