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
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.internal.bits.BitWriter;
import io.github.fsoaidev.wsgdcodec.internal.converter.Encoded;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Pending;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Unhandled;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Unsupported;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BiConsumer;

/**
 * Lengths of a message being written. It reserves their place, gathers what the contents demand, then writes them
 * (ADR 0033). Used once, by one thread.
 */
final class LengthTable {

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** Converts the values. */
    private final ValueWriter converter;

    /** The lengths, by key, in the order of the message. */
    private final Map<String, Length> lengths = new LinkedHashMap<>();

    /** The lengths, by the offset of their first bit, or of the first bit of their bitfield. */
    private final TreeMap<Long, List<Length>> places = new TreeMap<>();

    /** Measures that depend on several lengths. */
    private final List<Measure> shared = new ArrayList<>();

    /** Lengths that a content has just decided, and that others wait for. */
    private final Deque<Length> decided = new ArrayDeque<>();

    /** Results that a reader calculates too, in the order of the message. */
    private final List<Pending> calculations = new ArrayList<>();

    /** Number of changes of the lengths. */
    private long version;

    /**
     * Creates an empty table.
     *
     * @param description what the messages of the description share
     * @param converter converts the values
     */
    LengthTable(PreparedDescription description, ValueWriter converter) {
        this.description = description;
        this.converter = converter;
    }

    /**
     * Adds a length.
     *
     * @param key its key
     * @param type its type
     * @param place its place
     * @param value value of the map, or {@code null}
     * @param isPresent true if the map holds the key
     * @return the length, as the content sees it
     */
    LengthValue add(String key, ResolvedType type, Length.Place place, Object value, boolean isPresent) {
        Long given = null;
        CodecFailure misfit = null;
        if (value != null || isPresent && type.specifications().noStatement().isPresent()) {
            try {
                given = converter.bits(type, value).bits() & -1L >>> Long.SIZE - type.bits();
            } catch (CodecFailure failure) {
                if (failure.code() != ErrorCode.VALUE_DOES_NOT_FIT
                        && failure.code() != ErrorCode.VALUE_OUT_OF_RANGE) {
                    throw failure;
                }
                // Perhaps only a wrong length.
                misfit = CodecFailure.because(failure.code(), failure.getMessage()).key(key).build();
            }
        }
        return add(new Length(this, key, type, place, value, given, misfit, false));
    }

    /**
     * Adds the identifier of the message, whose value never changes.
     *
     * @param key key of the identifier
     * @param type type of its field
     * @param place its place
     * @param bits its bits
     * @return the identifier, as the content sees it
     */
    LengthValue addIdentifier(String key, ResolvedType type, Length.Place place, long bits) {
        Length identifier = new Length(this, key, type, place, null, bits, null, true);
        return add(identifier);
    }

    /**
     * Adds a length.
     *
     * @param length the length
     * @return the same, as the content sees it
     */
    private LengthValue add(Length length) {
        lengths.put(length.key(), length);
        places.computeIfAbsent(length.place().start(), _ -> new ArrayList<>(1)).add(length);
        return new LengthValue(length, description, length.type(), length.place().order());
    }

    /**
     * Finds the length that a reader of the header takes at a place.
     *
     * @param type type that it gives to the value
     * @param place the place
     * @return the length as this reader sees it, or a value that nothing can use if it has only some bits of a
     *     length; empty if the value is no length
     */
    Optional<Object> at(ResolvedType type, Length.Place place) {
        long end = place.start() + place.size();
        // No value has more than 64 bits.
        for (List<Length> some : places.subMap(place.start() - Long.SIZE, end).values()) {
            for (Length one : some) {
                Length.Place other = one.place();
                if (other.start() + other.size() <= place.start()) {
                    continue;
                }
                boolean isSameUnit = other.start() == place.start() && other.size() == place.size();
                boolean isWhole = isSameUnit && type.bits() == place.size() && one.type().bits() == place.size();
                boolean isComparable = isSameUnit && (isWhole || other.order() == place.order()
                        || place.size() <= Byte.SIZE);
                if (isComparable && other.shift() == place.shift() && one.type().bits() == type.bits()) {
                    return Optional.of(new LengthValue(one, description, type, place.order()));
                }
                boolean isApart = isComparable && (other.shift() >= place.shift() + type.bits()
                        || place.shift() >= other.shift() + one.type().bits());
                if (!isApart) {
                    return Optional.of(new Unhandled(() -> Unsupported.because(
                            "a message whose content does not hold a length as the header does").build()));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Finds a length.
     *
     * @param key its key
     * @return its place, or empty if there is no such length
     */
    Optional<Length.Place> place(String key) {
        return Optional.ofNullable(lengths.get(key)).map(Length::place);
    }

    /**
     * Tells when a length changed for the last time.
     *
     * @return a number that grows
     */
    long version() {
        return version;
    }

    /**
     * Counts work.
     *
     * @param steps number of steps
     */
    void count(long steps) {
        converter.counter().accept(steps);
    }

    /** Notes that a length changes. */
    void change() {
        version++;
    }

    /**
     * Notes a result that a reader calculates too: it must not fail in the end.
     *
     * @param value the result
     */
    void calculated(Pending value) {
        calculations.add(value);
    }

    /**
     * Notes what a content demands.
     *
     * @param measure the content
     */
    void measure(Measure measure) {
        List<Length> open = open(measure);
        if (measure.size().lengths().size() == 1) {
            add(((LengthValue) measure.size().lengths().iterator().next()).length(), measure);
        } else {
            shared.add(measure);
            if (open.size() == 1) {
                add(open.getFirst(), measure);
            } else {
                List<Length> missing = open.stream().filter(one -> !one.isGiven()).toList();
                open.forEach(one -> one.waiting().add(measure));
                if (missing.size() == 1) {
                    missing.getFirst().ready().add(measure);
                }
            }
        }
        settleOthers();
    }

    /**
     * Gives the lengths of which nothing decides yet.
     *
     * @param measure what depends on them
     * @return the lengths, in the order of the message
     */
    private static List<Length> open(Measure measure) {
        return measure.size().lengths().stream().map(one -> ((LengthValue) one).length())
                .filter(one -> !one.isSettled()).sorted((one, other) -> {
                    int byPlace = Long.compare(one.place().start(), other.place().start());
                    return byPlace != 0 ? byPlace : Integer.compare(one.place().shift(), other.place().shift());
                }).toList();
    }

    /**
     * Notes what a content demands from one length.
     *
     * @param length the length
     * @param measure the content
     */
    private void add(Length length, Measure measure) {
        length.add(measure);
        if (length.isSettled() && !length.waiting().isEmpty()) {
            decided.add(length);
        }
    }

    /** Uses the lengths that are decided to find those that depend on them. */
    private void settleOthers() {
        while (!decided.isEmpty()) {
            Length length = decided.remove();
            List<Measure> waiting = List.copyOf(length.waiting());
            length.waiting().clear();
            for (Measure one : waiting) {
                List<Length> open = open(one);
                if (open.size() == 1 && open.getFirst().waiting().remove(one)) {
                    add(open.getFirst(), one);
                }
            }
        }
    }

    /**
     * Finds a length that the content needs now, with the values that the map gives to the others.
     *
     * @param length the length, which the map does not give
     */
    void settle(Length length) {
        // Once it is decided, the measures that still wait for it are used too: see settleOthers.
        while (!length.isSettled() && !length.ready().isEmpty()) {
            Measure one = length.ready().remove();
            if (length.waiting().remove(one)) {
                add(length, one);
            }
        }
    }

    /**
     * Writes every length, once the whole content is known.
     *
     * @param writer writes the message
     * @param report receives each remark, with the key of the length
     */
    void write(BitWriter writer, BiConsumer<DiagnosticCode, Length> report) {
        settleLast();
        for (Measure one : shared) {
            if (!one.isMet()) {
                throw CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT,
                        "the lengths of the map do not give, together, the size of the content")
                        .key(((LengthValue) blamed(one)).length().key()).build();
            }
        }
        Map<Length, Encoded> last = new LinkedHashMap<>();
        for (Length one : lengths.values()) {
            if (!one.isIdentifier()) {
                last.put(one, last(one));
            }
        }
        // A reader would stop at the first one that fails.
        calculations.forEach(LengthTable::calculate);
        last.forEach((length, encoded) -> {
            Length.Place place = length.place();
            writer.fill(place.start(), encoded.bits() << place.shift(), place.size(), place.order());
            encoded.remarks().forEach(code -> report.accept(code, length));
        });
    }

    /**
     * Calculates a value again, with the right lengths.
     *
     * @param value the value
     */
    private static void calculate(Pending value) {
        try {
            value.suppose();
        } catch (CodecFailure failure) {
            if (failure.code() != ErrorCode.LENGTH_REQUIRED && failure.code() != ErrorCode.LENGTH_INCONSISTENT) {
                throw failure;
            }
            // An ordinary field, that the map does not give: see last.
        }
    }

    /** Decides of the lengths that depend on each other, with the values of the map. */
    private void settleLast() {
        boolean isGoingOn = true;
        while (isGoingOn) {
            isGoingOn = false;
            count(shared.size());
            for (Measure one : shared) {
                List<Length> open = open(one);
                if (open.size() > 1) {
                    open.forEach(Length::refuseMisfit);
                }
                List<Length> missing = open.stream().filter(other -> !other.isGiven()).toList();
                List<Length> candidates = open.size() == 1 ? open : missing;
                if (candidates.size() == 1 && candidates.getFirst().waiting().remove(one)) {
                    add(candidates.getFirst(), one);
                    settleOthers();
                    isGoingOn = true;
                }
            }
        }
        for (Measure one : shared) {
            List<Length> missing = open(one).stream().filter(other -> !other.isGiven()).toList();
            if (missing.size() > 1) {
                throw CodecFailure.because(ErrorCode.LENGTH_REQUIRED, "several fields give the size of a content, and"
                        + " the map gives neither this one nor another one").key(missing.getFirst().key()).build();
            }
        }
    }

    /**
     * Chooses the length that a failure names.
     *
     * @param measure what the lengths do not give
     * @return the first one that is not the identifier, if there is one
     */
    private static Pending blamed(Measure measure) {
        return measure.size().lengths().stream().min((one, other) -> {
            Length first = ((LengthValue) one).length();
            Length second = ((LengthValue) other).length();
            return first.isIdentifier() != second.isIdentifier() ? first.isIdentifier() ? 1 : -1
                    : Long.compare(first.place().start(), second.place().start());
        }).orElseThrow();
    }

    /**
     * Gives what is written for a length.
     *
     * @param length the length
     * @return its bits, with what must be said about them
     */
    private Encoded last(Length length) {
        if (!length.isMeasured() && length.waiting().isEmpty()) {
            // Nothing depends on it: it is an ordinary field.
            Encoded encoded;
            try {
                encoded = converter.bits(length.type(), length.value());
                // A reader must get a value: a transformation can fail.
                description.value(length.type(), encoded.bits() & -1L >>> Long.SIZE - length.type().bits());
            } catch (CodecFailure failure) {
                throw CodecFailure.because(failure.code(), failure.getMessage()).key(length.key()).build();
            }
            long bits = encoded.bits() & -1L >>> Long.SIZE - length.type().bits();
            length.check(bits);
            return new Encoded(bits, encoded.remarks());
        }
        long bits = length.bits();
        length.check(bits);
        List<DiagnosticCode> remarks = new ArrayList<>();
        if (length.isReplaced(bits)) {
            remarks.add(DiagnosticCode.LENGTH_REPLACED);
        }
        if (length.type().isEnum() && !description.value(length.type(), bits).content().remarks().isEmpty()) {
            remarks.add(DiagnosticCode.UNKNOWN_ENUM_VALUE);
        }
        return new Encoded(bits, remarks);
    }

    /**
     * Tells whether a reader of the content gets a value from some bits, inside the ranges of the field.
     *
     * @param type type of the field
     * @param bits the bits
     * @return false if the reader would refuse the message, or report the value
     */
    boolean isReadable(ResolvedType type, long bits) {
        try {
            description.value(type, bits);
        } catch (CodecFailure _) {
            return false;
        }
        return !converter.isOutOfRange(type, bits);
    }

    /**
     * Tells whether some bits are the no-statement value of a field.
     *
     * @param type type of the field
     * @param bits the bits
     * @return true if they are
     */
    boolean isNoStatement(ResolvedType type, long bits) {
        return type.specifications().noStatement().isPresent()
                && description.value(type, bits).content().value() == null;
    }
}
