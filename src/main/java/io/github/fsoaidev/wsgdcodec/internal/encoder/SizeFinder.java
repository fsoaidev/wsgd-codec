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
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ContentSizes;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldValue;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Pending;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Unsupported;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Finds the sizes of a message being written from the keys and the values of its map (FR-ENC-016, FR-ENC-023 to
 * FR-ENC-025). Used once, by one thread.
 */
final class SizeFinder implements ContentSizes {

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** Values of the application. */
    private final Map<String, Object> values;

    /** Converts the values. */
    private final ValueWriter converter;

    /** Indexes of the keys. */
    private final KeyIndex keys;

    /** The lengths. */
    private final LengthTable lengths;

    /** Is called for each field that is skipped. */
    private final Runnable skipped;

    /** Contents that go up to the end. */
    private final List<OpenContent> openContents = new ArrayList<>();

    /** Tells where the message being written ends. */
    private final Position position;

    /**
     * Place where the message is being written.
     */
    interface Position {

        /**
         * Number of bits written.
         *
         * @return the number
         */
        long bits();

        /**
         * Path of the current field.
         *
         * @return the path
         */
        String path();

        /**
         * Place of the current statement.
         *
         * @return the place, or empty
         */
        Optional<SourceLocation> location();
    }

    /**
     * Content that a reader takes up to the end.
     *
     * @param key its path
     * @param location its place in the description
     * @param start offset of its first bit, or of the first bit of its last element
     * @param end offset of what follows it
     * @param count number of its elements, or {@link ContentSizes#ANY} for a text or raw data
     * @param isOneNeeded true if a first element is always read
     */
    private record OpenContent(
            String key, Optional<SourceLocation> location, long start, long end, long count, boolean isOneNeeded) {
    }

    /**
     * Prepares the search.
     *
     * @param description what the messages of the description share
     * @param values values by key, never changed
     * @param converter converts the values
     * @param lengths the lengths
     * @param position tells where the message is being written
     * @param skipped is called for each field that is skipped
     */
    SizeFinder(
            PreparedDescription description, Map<String, Object> values, ValueWriter converter, LengthTable lengths,
            Position position, Runnable skipped) {
        this.description = description;
        this.values = values;
        this.converter = converter;
        this.lengths = lengths;
        this.position = position;
        this.skipped = skipped;
        this.keys = new KeyIndex(description.hasSizesToFind() ? values.keySet() : List.of(), description.options(),
                converter.counter());
    }

    /**
     * Elements of the field being written.
     *
     * @param field the field
     * @param fromKeys number of elements of each dimension that the keys give
     * @param isKnown true if the keys can tell this number
     */
    private record Elements(Request field, long[] fromKeys, boolean isKnown) {

        /**
         * Tells whether the map holds no key of this field.
         *
         * @return true if there is none
         */
        boolean areMissing() {
            return fromKeys.length > 0 && fromKeys[0] == 0;
        }
    }

    /**
     * Finds the sizes of a field, and notes that the lengths must give them.
     *
     * @param field the field
     * @return its sizes, or empty to skip it
     */
    @Override
    public Optional<Found> field(Request field) {
        boolean isRepeated = position.location().filter(description::isConfusable).isPresent();
        if (isRepeated && isOpen(field) && keys.counts(field.path(), 1)[0] > 0) {
            // No length of the map can tell it, and a guess could give another message.
            throw Unsupported.because("an open array whose keys can also be those of another field").build();
        }
        Elements elements = new Elements(field,
                isRepeated ? new long[field.counts().size()]
                        : keys.counts(field.path(), field.counts().size()),
                !isRepeated && description.steadyKeys().isSteady(field.type()));
        if (isSkipped(elements, isRepeated)) {
            skipped.run();
            return Optional.empty();
        }
        List<Long> counts = elements.areMissing() ? withoutKeys(elements) : withKeys(elements);
        OptionalLong bytes = OptionalLong.empty();
        if (field.bytes().isPresent()) {
            bytes = OptionalLong.of(field.bytes().get() instanceof Pending size
                    ? bytes(field, counts, size, isRepeated) : (Long) field.bytes().get());
        }
        return Optional.of(new Found(counts, bytes));
    }

    /**
     * Tells whether an array goes up to the end of the message.
     *
     * @param field the array
     * @return true if it does
     */
    private static boolean isOpen(Request field) {
        return field.counts().contains(Extent.Kind.ANY) || field.counts().contains(Extent.Kind.AT_LEAST_ONE);
    }

    /**
     * Tells whether a reader would skip a field, because a size is not one. This is the case with a length of the map
     * only if there is no key for the content: the content decides otherwise.
     *
     * @param elements the field
     * @param isRepeated true if its keys are not known
     * @return true if it is skipped
     */
    private boolean isSkipped(Elements elements, boolean isRepeated) {
        Request field = elements.field();
        List<Object> sizes = new ArrayList<>(field.counts());
        field.bytes().ifPresent(sizes::add);
        if (sizes.contains(INVALID)) {
            return true;
        }
        boolean hasKeys = field.counts().isEmpty() ? keys.holds(field.path()) : !elements.areMissing();
        if (hasKeys && !isRepeated) {
            return false;
        }
        List<Pending> refused = new ArrayList<>();
        for (Object size : sizes) {
            if (size instanceof Pending pending && now(pending).filter(one -> one == INVALID).isPresent()) {
                refused.add(pending);
            }
        }
        refused.forEach(one -> lengths.measure(Measure.anySize(one)));
        return !refused.isEmpty();
    }

    /**
     * Gives a size, as far as the lengths are known.
     *
     * @param size the size
     * @return its value, which can be {@link ContentSizes#INVALID}; empty if it is not known
     */
    private static Optional<Long> now(Pending size) {
        try {
            return Optional.of(FieldValue.raw(size.suppose()) instanceof Long number && number >= 0
                    ? number : (Long) INVALID);
        } catch (CodecFailure failure) {
            return switch (failure.code()) {
                // A wrong length can also stop a calculation.
                case LENGTH_REQUIRED, LENGTH_INCONSISTENT, VALUE_DOES_NOT_FIT, VALUE_OUT_OF_RANGE, EVALUATION_FAILED,
                        ARITHMETIC_OVERFLOW -> Optional.empty();
                default -> throw failure;
            };
        }
    }

    /**
     * Fails if the map gives a length that its field cannot hold: this is the cause of what follows.
     *
     * @param size what depends on the length
     */
    private static void refuseMisfit(Pending size) {
        try {
            size.suppose();
        } catch (CodecFailure failure) {
            if (failure.code() == ErrorCode.VALUE_DOES_NOT_FIT || failure.code() == ErrorCode.VALUE_OUT_OF_RANGE) {
                throw failure;
            }
        }
    }

    /**
     * Uses a size as it is now: the keys do not tell it.
     *
     * @param size the size
     * @return its value
     */
    private long needed(Pending size) {
        // A value that is no size was refused before: see isSkipped.
        long wanted = (Long) FieldValue.raw(size.suppose());
        lengths.measure(Measure.exactly(size, wanted));
        return wanted;
    }

    /**
     * Finds the number of elements from the keys.
     *
     * @param elements the field, whose map holds one key at least
     * @return the number of elements of each dimension
     */
    private List<Long> withKeys(Elements elements) {
        List<Long> counts = new ArrayList<>();
        int rank = 0;
        for (Object stated : elements.field().counts()) {
            long found = elements.fromKeys()[rank++];
            if (stated instanceof Long number) {
                found = number;
            } else if (stated instanceof Pending size) {
                if (!elements.isKnown()) {
                    // The last elements may have no key: the map tells how many there are.
                    found = Math.max(found, now(size).orElse(0L));
                }
                lengths.measure(Measure.exactly(size, found));
            }
            counts.add(found);
        }
        return counts;
    }

    /**
     * Finds the number of elements of an array that has no key: one of its dimensions is 0.
     *
     * @param elements the field
     * @return the number of elements of each dimension
     */
    private List<Long> withoutKeys(Elements elements) {
        List<Object> stated = elements.field().counts();
        List<Pending> sizes = stated.stream().filter(Pending.class::isInstance).map(Pending.class::cast).toList();
        // An element that gives no key, such as padding, can be there.
        if (elements.isKnown() && stated.contains(Extent.Kind.AT_LEAST_ONE) && !stated.contains(0L)
                && sizes.stream().noneMatch(one -> now(one).equals(Optional.of(0L)))) {
            sizes.forEach(SizeFinder::refuseMisfit);
            elements.field().bytes().filter(Pending.class::isInstance).map(Pending.class::cast)
                    .ifPresent(SizeFinder::refuseMisfit);
            throw CodecFailure.because(ErrorCode.EMPTY_ARRAY,
                    "the map holds no element of an array that needs one").build();
        }
        // The dimension [*] is 0, as a constant one can be: the others are free then.
        boolean isEmpty = stated.contains(Extent.Kind.ANY) || stated.contains(0L);
        if (!isEmpty && !elements.isKnown()) {
            return stated.stream().map(one -> one instanceof Pending size ? (Long) needed(size)
                    : one instanceof Long number ? number : (Long) 1L).toList();
        }
        List<Pending> zeros = isEmpty ? List.of()
                : sizes.stream().filter(one -> now(one).equals(Optional.of(0L))).limit(1).toList();
        if (!isEmpty && zeros.isEmpty()) {
            zeros = sizes.stream().filter(one -> now(one).isEmpty()).toList();
            zeros = zeros.isEmpty() ? sizes : zeros;
        }
        List<Long> counts = new ArrayList<>();
        for (Object one : stated) {
            if (one instanceof Pending size) {
                boolean isZero = zeros.contains(size);
                lengths.measure(isZero ? Measure.exactly(size, 0) : Measure.anySize(size));
                counts.add(0L);
            } else {
                // A reader always takes one element of [+], which holds nothing here.
                counts.add(one instanceof Long number ? number : one == Extent.Kind.AT_LEAST_ONE ? 1L : 0L);
            }
        }
        return counts;
    }

    /**
     * Finds the size of a text or of raw data.
     *
     * @param field the field
     * @param counts number of its elements
     * @param size its size, as the description states it
     * @param isRepeated true if its keys are not known
     * @return the size in bytes
     */
    private long bytes(Request field, List<Long> counts, Pending size, boolean isRepeated) {
        if (counts.contains(0L)) {
            lengths.measure(Measure.anySize(size));
            return 0;
        }
        if (isRepeated) {
            return needed(size);
        }
        boolean isText = field.type().basic().orElseThrow().kind() == BasicType.Kind.TEXT;
        long largest = largest(field, counts, isText);
        // A text can be padded. Raw data cannot.
        long wanted = isText ? now(size).filter(one -> one >= largest).orElse(largest) : largest;
        lengths.measure(Measure.exactly(size, wanted));
        return wanted;
    }

    /**
     * Finds the largest size of the elements of a field.
     *
     * @param field the field
     * @param counts number of its elements
     * @param isText true for a text, false for raw data
     * @return the size in bytes
     */
    private long largest(Request field, List<Long> counts, boolean isText) {
        long largest = 0;
        long[] indexes = new long[counts.size()];
        int rank = 0;
        while (rank < indexes.length || indexes.length == 0) {
            StringBuilder key = new StringBuilder(field.path());
            for (long index : indexes) {
                key.append('[').append(index).append(']');
            }
            converter.counter().accept(1);
            largest = Math.max(largest, converter.neededBytes(field.type(), values.get(key.toString()), isText));
            if (indexes.length == 0) {
                break;
            }
            // Goes to the next element.
            rank = 0;
            while (rank < indexes.length && ++indexes[rank] == counts.get(rank)) {
                indexes[rank++] = 0;
            }
        }
        return largest;
    }

    /**
     * Finds the size of a text or of raw data that goes up to the end.
     *
     * @param type its type
     * @param path its path
     * @return the size in bytes
     */
    @Override
    public long openBytes(ResolvedType type, String path) {
        return converter.neededBytes(type, values.get(path), type.basic().orElseThrow().kind() == BasicType.Kind.TEXT);
    }

    /**
     * Notes that a content goes up to the end.
     *
     * @param start offset of its first bit, or of the first bit of its last element
     * @param count number of its elements, or {@link ContentSizes#ANY}
     * @param isOneNeeded true if a first element is always read
     */
    @Override
    public void open(long start, long count, boolean isOneNeeded) {
        openContents.add(new OpenContent(position.path(), position.location(), start, position.bits(), count,
                isOneNeeded));
    }

    /**
     * Checks that a reader stops each open content at the place where it was written (FR-ENC-025).
     *
     * @param size size of the message in bits
     */
    void checkOpenContents(long size) {
        long limit = size - Math.min(description.layout().trailerLength().orElse(0L), Integer.MAX_VALUE) * Byte.SIZE;
        for (OpenContent one : openContents) {
            boolean isSame;
            if (one.count() == ANY) {
                isSame = Math.max(0, limit - one.start()) / Byte.SIZE == (one.end() - one.start()) / Byte.SIZE;
            } else {
                // The first element of [+] can be in the trailer, but not after the message.
                boolean isStarted = one.count() == 0
                        || one.start() < (one.count() == 1 && one.isOneNeeded() ? size : limit);
                isSame = isStarted && one.end() >= limit;
            }
            if (!isSame) {
                throw CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT, "a reader takes this content up to the end of"
                        + " the message, and would not stop where it ends").location(one.location().orElse(null))
                        .key(one.key()).bitOffset(one.start()).build();
            }
        }
    }

    /**
     * Finds the number of iterations of a loop that has a size.
     *
     * @param body content of the loop
     * @param size its size, as the description states it
     * @param paths gives the paths of the fields of the loop
     * @return the number, or empty to follow the size known at this point
     */
    @Override
    public OptionalLong iterations(Statement.Loop loop, Pending size, UnaryOperator<String> paths) {
        Set<String> fields = description.steadyKeys().fields(loop);
        if (fields.isEmpty()) {
            // The last iterations may have no key: the map tells the size.
            return OptionalLong.empty();
        }
        long count = 0;
        for (String one : fields) {
            count = Math.max(count, keys.counts(paths.apply(one), 1)[0]);
        }
        // Without any key, a size that is negative skips the loop.
        boolean isSkipped = count == 0 && now(size).filter(one -> one <= 0).isPresent();
        return isSkipped ? OptionalLong.empty() : OptionalLong.of(count);
    }

    /**
     * Notes the size of a loop once it is written.
     *
     * @param size its size, as the description states it
     * @param end what its iterations wrote
     * @param location place of the loop
     */
    @Override
    public void loop(Pending size, LoopEnd end, SourceLocation location) {
        long written = end.bits();
        if (end.isLeft()) {
            // A reader leaves the loop at the same place, as long as the last iteration starts.
            long smallest = Math.floorDiv(end.lastStart(), end.unitBits()) + 1;
            lengths.measure(new Measure(size, smallest, Long.MAX_VALUE,
                    Math.max(smallest, Math.ceilDiv(written, end.unitBits())), false));
            return;
        }
        if (written % end.unitBits() != 0 || end.lastStart() >= written) {
            throw CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT,
                    "no size of this loop makes a reader find the same iterations").location(location).build();
        }
        lengths.measure(Measure.exactly(size, written / end.unitBits()));
    }

    /**
     * Notes a calculation that a reader does too.
     *
     * @param value its result
     */
    @Override
    public void calculated(Pending value) {
        lengths.calculated(value);
    }
}
