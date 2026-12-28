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

import io.github.fsoaidev.wsgdcodec.internal.evaluator.ContentWalker;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldHandler;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import java.nio.ByteOrder;
import java.util.HashSet;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Finds a field in a type without any message. Used once.
 */
final class FieldFinder implements FieldHandler {

    /** Largest size counted. A larger field fits in no buffer, and the sum could overflow. */
    private static final long LARGEST_SIZE = Integer.MAX_VALUE;

    /** Tells the field wanted. */
    private final Predicate<FieldPlace.Field> wanted;

    /** Place after which nothing is searched, if there is one. */
    private final Optional<FieldPlace> last;

    /** Finds the fields. */
    private final ContentWalker walker;

    /** Keys already met. */
    private final Set<String> keys = new HashSet<>();

    /** Texts without a fixed size, as {@link FieldPlace} describes them. */
    private final StringBuilder texts = new StringBuilder();

    /** Number of bits since the last of these texts. */
    private long bits;

    /** Number of bits since the start, without the texts that have no fixed size. */
    private long fixedBits;

    /** Order of the bytes of the current bitfield. */
    private ByteOrder unitOrder = ByteOrder.BIG_ENDIAN;

    /** Size of the current bitfield. */
    private int unitBits;

    /** Number of bits that the members of the current bitfield have used. */
    private int usedBits;

    /** Last field that was wanted. */
    private Optional<FieldPlace.Field> found = Optional.empty();

    /**
     * Prepares a search.
     *
     * @param description what the messages of the description share
     * @param wanted tells the field wanted. If there are several, the last one is kept
     * @param last place after which nothing is searched, or empty to go through everything
     */
    FieldFinder(PreparedDescription description, Predicate<FieldPlace.Field> wanted, Optional<FieldPlace> last) {
        this.wanted = wanted;
        this.last = last;
        this.walker = new ContentWalker(description, this);
    }

    /**
     * Finds the fields.
     *
     * @return the walker that this search uses
     */
    ContentWalker walker() {
        return walker;
    }

    /**
     * Field found.
     *
     * @return the field, or empty
     */
    Optional<FieldPlace.Field> found() {
        return found;
    }

    /**
     * Smallest size of what was met.
     *
     * @return the size in bits
     */
    long smallestSize() {
        return fixedBits;
    }

    /**
     * Compares a value with the field wanted, and goes after it.
     *
     * @param type its type
     * @param order order of its bytes
     */
    @Override
    public void value(ResolvedType type, ByteOrder order) {
        int size = type.isMadeOfBits() ? type.bits() : 0;
        compare(type, order, new FieldPlace(texts.toString(), bits, size, 0));
        if (size > 0) {
            advance(size);
            return;
        }
        OptionalLong bytes = ValueWriter.size(type);
        if (bytes.isPresent()) {
            advance(Math.min(bytes.getAsLong(), LARGEST_SIZE) * Byte.SIZE);
        } else {
            texts.append(bits).append(type.endsAtLine() ? 'n' : 'z');
            bits = 0;
        }
    }

    /**
     * Compares a field with the one wanted.
     *
     * @param type its type
     * @param order order of its bytes
     * @param place its place
     */
    private void compare(ResolvedType type, ByteOrder order, FieldPlace place) {
        // Each place copies the list of the texts.
        walker.countCopy(texts.length());
        FieldPlace.Field field = new FieldPlace.Field(walker.newKey(keys), type, order, place);
        keys.add(field.key());
        if (wanted.test(field)) {
            found = Optional.of(field);
        }
    }

    /**
     * Goes after some bits.
     *
     * @param count their number
     */
    private void advance(long count) {
        bits += count;
        fixedBits += count;
    }

    /**
     * Goes after bits that are not in the map.
     *
     * @param count their number, or 0 for those that remain in the current byte
     */
    @Override
    public void skip(int count) {
        advance(count == 0 ? -bits & Byte.SIZE - 1 : count);
    }

    /**
     * Starts a bitfield.
     *
     * @param size its size
     * @param order order of its bytes
     */
    @Override
    public void openBitfield(int size, ByteOrder order) {
        unitBits = size;
        unitOrder = order;
        usedBits = 0;
    }

    /**
     * Compares a member of a bitfield with the field wanted.
     *
     * @param type its type
     */
    @Override
    public void member(ResolvedType type) {
        compare(type, unitOrder, new FieldPlace(texts.toString(), bits, unitBits, usedBits));
        usedBits += type.bits();
    }

    /** Goes after a bitfield. */
    @Override
    public void closeBitfield() {
        advance(unitBits);
    }

    /** Has no effect: there is no message yet. */
    @Override
    public void reportedProblem() {
        // Nothing to find here.
    }

    /**
     * Tells whether the place wanted is passed.
     *
     * @return true to stop
     */
    @Override
    public boolean isDone() {
        return last.isPresent() && new FieldPlace(texts.toString(), bits, 0, 0).isAfter(last.get());
    }
}
