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
package io.github.fsoaidev.wsgdcodec.internal.encoder;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Inverse;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Pending;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Field of a message being written on which a size can depend. The contents that it measures decide of its value
 * (FR-ENC-004 to FR-ENC-007).
 *
 * <p>The value of the map is kept as long as it suits every content. Otherwise the only value that suits is taken.
 */
final class Length {

    /** Largest size of a field whose values are tried one after the other. */
    private static final int LARGEST_TRIED = 6;

    /** Lengths of the same message. */
    private final LengthTable table;

    /** Key of the field, or of the identifier. */
    private final String key;

    /** Its type in the content. */
    private final ResolvedType type;

    /** Its place in the message. */
    private final Place place;

    /** True for the identifier: it is never calculated, since another value could give another message. */
    private final boolean isIdentifier;

    /** Value of the map, or {@code null}. */
    private final Object value;

    /** Bits of the value of the map, or {@code null} if there is none, or none that the field can hold. */
    private final Long given;

    /** Failure of the value of the map, or {@code null}. */
    private final CodecFailure misfit;

    /** What the contents demand. */
    private final List<Measure> measures = new ArrayList<>();

    /** Measures that depend on several lengths which nothing decides yet. */
    private final Set<Measure> waiting = new LinkedHashSet<>();

    /** Those that the values of the map are enough to decide. */
    private final Deque<Measure> ready = new ArrayDeque<>();

    /** Values that suit every measure, or {@code null} if they are not all known. */
    private Set<Long> known;

    /** Value that suits every measure, or {@code null} if none is chosen. */
    private Long current;

    /** Value being tried, or {@code null}. */
    private Long tried;

    /** Value that the content of the message has used, or {@code null}. */
    private Long relied;

    /**
     * Place of a field in the message.
     *
     * @param start offset of its first bit, or of the first bit of its bitfield
     * @param size size of the field, or of its bitfield
     * @param shift number of bits of the bitfield that are lower than the field
     * @param order order of the bytes
     * @param location place in the description
     */
    record Place(long start, int size, int shift, ByteOrder order, Optional<SourceLocation> location) {
    }

    /**
     * Notes a field.
     *
     * @param table lengths of the same message
     * @param key its key
     * @param type its type
     * @param place its place
     * @param value value of the map, or {@code null}
     * @param given bits that the map gives, or {@code null}
     * @param misfit why the map gives none that suits the field, or {@code null}
     * @param isIdentifier true if it also chooses the content
     */
    Length(
            LengthTable table, String key, ResolvedType type, Place place, Object value, Long given,
            CodecFailure misfit, boolean isIdentifier) {
        this.table = table;
        this.key = key;
        this.type = type;
        this.place = place;
        this.value = value;
        this.given = given;
        this.misfit = misfit;
        this.isIdentifier = isIdentifier;
    }

    /**
     * Key of the field.
     *
     * @return the key
     */
    String key() {
        return key;
    }

    /**
     * Type of the field in the content.
     *
     * @return the type
     */
    ResolvedType type() {
        return type;
    }

    /**
     * Place of the field.
     *
     * @return the place
     */
    Place place() {
        return place;
    }

    /**
     * Value of the map.
     *
     * @return the value, or {@code null}
     */
    Object value() {
        return value;
    }

    /**
     * Tells whether the map gives another value than the one written.
     *
     * @param bits bits written
     * @return true if it does
     */
    boolean isReplaced(long bits) {
        return value != null && (given == null || given != bits);
    }

    /**
     * Tells whether this field is the identifier of the message.
     *
     * @return true if it is
     */
    boolean isIdentifier() {
        return isIdentifier;
    }

    /**
     * Tells whether a content decides of the value.
     *
     * @return true if the value is known
     */
    boolean isSettled() {
        return isIdentifier || current != null;
    }

    /**
     * Tells whether a content is measured by this field alone, or together with values that are known.
     *
     * @return true if one is
     */
    boolean isMeasured() {
        return !measures.isEmpty();
    }

    /**
     * Tells whether the map gives a value that the field can hold.
     *
     * @return true if it does
     */
    boolean isGiven() {
        return given != null;
    }

    /**
     * Fails if the map gives a value that the field cannot hold: with several lengths, it is not only a wrong length.
     */
    void refuseMisfit() {
        if (misfit != null) {
            throw misfit;
        }
    }

    /**
     * Measures that wait for another length.
     *
     * @return the measures, which the caller can change
     */
    Set<Measure> waiting() {
        return waiting;
    }

    /**
     * Measures that this length can decide alone, if the others keep the value of the map.
     *
     * @return the measures, which the caller can change
     */
    Deque<Measure> ready() {
        return ready;
    }

    /**
     * Tells when a length of the message changed for the last time.
     *
     * @return a number that grows
     */
    long version() {
        return table.version();
    }

    /**
     * Gives the value known at this point. Fails if there is none.
     *
     * @return its bits
     */
    long bits() {
        if (tried != null) {
            return tried;
        }
        if (current == null && !isMeasured() && given == null) {
            table.settle(this);
        }
        if (current != null) {
            return current;
        }
        if (isMeasured()) {
            throw undecided();
        }
        if (given != null) {
            return given;
        }
        if (misfit != null) {
            throw misfit;
        }
        throw CodecFailure.because(ErrorCode.LENGTH_REQUIRED,
                "the content depends on this length, and the map does not give it").key(key).build();
    }

    /** Notes that the content of the message depends on the value known at this point. */
    void rely() {
        long bits = bits();
        if (relied == null) {
            relied = bits;
        }
        check(bits);
    }

    /**
     * Checks that the content was chosen with the right value (FR-ENC-014).
     *
     * @param bits the value
     */
    void check(long bits) {
        if (relied != null && relied != bits) {
            throw CodecFailure.because(ErrorCode.BRANCH_CHANGED_BY_LENGTH, "the content depends on this length, and"
                    + " with the value of the map its size does not match").key(key).build();
        }
    }

    /**
     * Notes what a content demands. The other lengths that it depends on have a value.
     *
     * @param measure the content
     */
    void add(Measure measure) {
        boolean isFirst = measures.isEmpty();
        measures.add(measure);
        if (isFirst) {
            choose(given);
        }
        if (current != null && isMet(measure, current)) {
            return;
        }
        if (isIdentifier) {
            throw impossible();
        }
        // A value that suited until now is refused: every content counts again.
        boolean isRefused = current != null;
        choose(null);
        if (isRefused || known == null) {
            known = isRefused ? null : solve(measure);
            if (known == null && isRefused) {
                known = solveAll();
            } else if (known != null) {
                keepOnly(known);
            }
        } else {
            known.removeIf(bits -> !isMet(measure, bits));
            if (known.isEmpty()) {
                known = solveAll();
            }
        }
        if (known != null) {
            if (known.isEmpty()) {
                throw impossible();
            }
            if (known.size() == 1) {
                choose(known.iterator().next());
            }
        }
    }

    /**
     * Finds the values that suit every measure.
     *
     * @return the values, or {@code null} if they cannot be listed
     */
    private Set<Long> solveAll() {
        table.count(measures.size());
        // A content of one size comes first: the others only have a size that they prefer.
        for (boolean isExact : List.of(true, false)) {
            for (Measure one : measures) {
                Set<Long> found = one.isExact() == isExact ? solve(one) : null;
                if (found != null) {
                    keepOnly(found);
                    return found;
                }
            }
        }
        return null;
    }

    /**
     * Leaves out the values that a measure refuses.
     *
     * @param found the values
     */
    private void keepOnly(Set<Long> found) {
        for (Measure one : measures) {
            found.removeIf(bits -> !isMet(one, bits));
            if (found.isEmpty()) {
                return;
            }
        }
        if (found.size() > 1) {
            // Written only for a value that the map gives, or if nothing else suits.
            found.removeIf(bits -> table.isNoStatement(type, bits));
        }
    }

    /**
     * Finds the values that give the size that a content prefers.
     *
     * @param measure the content
     * @return the values, some of which may not suit; {@code null} if they cannot be listed
     */
    private Set<Long> solve(Measure measure) {
        LengthValue view = null;
        for (Pending one : measure.size().lengths()) {
            if (((LengthValue) one).length() == this) {
                view = (LengthValue) one;
            }
        }
        Set<Long> found = new LinkedHashSet<>();
        Inverse.Solutions solutions = Inverse.solve(measure.size(), view, measure.preferred());
        boolean isComplete = solutions.isComplete();
        for (Object value : solutions.values()) {
            LengthValue.Found some = view.bitsOf(value);
            found.addAll(some.bits());
            isComplete = isComplete && some.isComplete();
        }
        if (isComplete) {
            return found;
        }
        found.clear();
        if (type.bits() > LARGEST_TRIED) {
            return null;
        }
        for (long bits = 0; bits < 1L << type.bits(); bits++) {
            if (canBe(bits)) {
                found.add(bits);
            }
        }
        return found;
    }

    /**
     * Tells whether a reader of the content accepts a value.
     *
     * @param bits its bits
     * @return true if it does
     */
    boolean canBe(long bits) {
        return table.isReadable(type, bits);
    }

    /**
     * Tells whether a value suits a content.
     *
     * @param measure the content
     * @param bits the value
     * @return true if it does
     */
    private boolean isMet(Measure measure, long bits) {
        if (current != null && current == bits) {
            return measure.isMet();
        }
        tried = bits;
        table.change();
        try {
            return measure.isMet();
        } finally {
            tried = null;
            table.change();
        }
    }

    /**
     * Takes a value.
     *
     * @param bits its bits, or {@code null} for none
     */
    private void choose(Long bits) {
        current = bits;
        table.change();
    }

    /**
     * Notes the value that is written: nothing changes it any more.
     *
     * @param bits its bits
     */
    void end(long bits) {
        choose(bits);
    }

    /**
     * Creates the failure of a length that no value suits.
     *
     * @return the failure, to be thrown
     */
    private CodecFailure impossible() {
        return CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT,
                "no value of this field gives the size of every content that depends on it").key(key).build();
    }

    /**
     * Creates the failure of a length that several values suit.
     *
     * @return the failure, to be thrown
     */
    CodecFailure undecided() {
        return given == null && misfit == null
                ? CodecFailure.because(ErrorCode.LENGTH_REQUIRED, "several values of this length may suit the content,"
                        + " and the map gives none").key(key).build()
                : CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT, "the value of the map does not match the size of"
                        + " the content, and several others may").key(key).build();
    }
}
