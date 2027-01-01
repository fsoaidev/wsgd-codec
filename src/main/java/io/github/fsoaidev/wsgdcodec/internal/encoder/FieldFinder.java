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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ContentWalker;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldHandler;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldNames;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldValue;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.OrderChange;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Seen;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Finds fields in a type without any message. Used once.
 */
final class FieldFinder implements FieldHandler {

    /** Largest size counted. A larger field fits in no buffer, and the sum could overflow. */
    private static final long LARGEST_SIZE = Integer.MAX_VALUE;

    /** Tells each field wanted. */
    private final List<Predicate<FieldPlace.Field>> wanted;

    /** Places after which nothing is searched, if there are any. */
    private final List<FieldPlace> last;

    /** Number of these places, from the first one, that are passed. */
    private int passed;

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

    /** Place that no field has: that of a variable. */
    private static final FieldPlace NO_PLACE = new FieldPlace("", -1, 0, 0);

    /** True once a condition was met: nothing is sure to be there any more. */
    private boolean isConditional;

    /** Number of conditions whose contents are being searched. */
    private int openBranches;

    /** Number of loops whose contents are being searched. */
    private int openLoops;

    /** Ranks of the fields wanted that were met. */
    private final Set<Integer> met = new HashSet<>();

    /** Ranks of those that were met inside a condition. */
    private final Set<Integer> metInBranch = new HashSet<>();

    /** Last field met for each one wanted. */
    private final Map<Integer, FieldPlace.Field> found = new HashMap<>();

    /**
     * Prepares a search in the header.
     *
     * @param description what the messages of the description share
     * @param wanted tells each field wanted. If several fields suit, the last one is kept
     */
    FieldFinder(PreparedDescription description, List<Predicate<FieldPlace.Field>> wanted) {
        this.wanted = List.copyOf(wanted);
        this.last = List.of();
        this.walker = new ContentWalker(description, this);
    }

    /**
     * Prepares a search in the main type.
     *
     * @param description what the messages of the description share
     * @param wanted tells each field wanted, by its place
     * @param last these places, after which nothing is searched
     * @param headerOrders commands of the header that change the byte order
     */
    FieldFinder(
            PreparedDescription description, List<Predicate<FieldPlace.Field>> wanted, List<FieldPlace> last,
            List<OrderChange> headerOrders) {
        this.wanted = List.copyOf(wanted);
        this.last = List.copyOf(last);
        this.walker = new ContentWalker(description, this, headerOrders);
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
     * @param index rank of the field in the list of those wanted
     * @return the field, or empty
     */
    Optional<FieldPlace.Field> found(int index) {
        return Optional.ofNullable(found.get(index));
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
     * Compares a value with the fields wanted, and goes after it.
     *
     * @param type its type
     * @param order order of its bytes
     * @return nothing
     */
    @Override
    public Seen value(ResolvedType type, ByteOrder order) {
        int size = type.isMadeOfBits() ? type.bits() : 0;
        compare(type, order, new FieldPlace(texts.toString(), bits, size, 0));
        if (size > 0) {
            advance(size);
            return null;
        }
        Optional<Extent> bytes = type.argument();
        if (bytes.isPresent() && bytes.get().value().orElse(null) instanceof Expression.IntegerValue number) {
            advance(Math.min(number.value(), LARGEST_SIZE) * Byte.SIZE);
        } else if (bytes.isPresent()) {
            // Only a message tells this size: the place in the description names it.
            texts.append(bits).append('=').append(walker.location());
            bits = 0;
        } else {
            texts.append(bits).append(type.endsAtLine() ? 'n' : 'z');
            bits = 0;
        }
        return null;
    }

    /**
     * Compares a field with those wanted.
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
        compare(field, true);
    }

    /**
     * Compares a field with those wanted. It hides those that precede it: a reader would take it instead of them.
     *
     * <p>If a condition decides whether one of several fields is there, only a message tells which one a reader takes,
     * and which key it has: none is kept. The same holds for a field in a loop.
     *
     * @param field the field
     * @param isPlaced true if it is in the message, false for a variable
     */
    private void compare(FieldPlace.Field field, boolean isPlaced) {
        walker.countSteps(wanted.size());
        for (int index = 0; index < wanted.size(); index++) {
            if (wanted.get(index).test(field)) {
                boolean isFirst = met.add(index);
                if (openBranches > 0) {
                    metInBranch.add(index);
                }
                if (isPlaced && openLoops == 0 && (isFirst || !metInBranch.contains(index))) {
                    found.put(index, field);
                } else {
                    found.remove(index);
                }
            }
        }
    }

    /**
     * Compares a variable with the fields wanted. It takes no bit of the message.
     *
     * @param type its type
     * @param value not used: there is no message
     * @return nothing
     */
    @Override
    public Seen variable(ResolvedType type, FieldValue value) {
        String key = walker.newKey(keys);
        keys.add(key);
        compare(new FieldPlace.Field(key, type, ByteOrder.BIG_ENDIAN, NO_PLACE), false);
        return null;
    }

    /**
     * Compares the target of {@code set} with the fields wanted: the value in the message is not the one that a
     * reader uses.
     *
     * @param target its name
     */
    @Override
    public void loseValue(Expression.Reference target) {
        if (!last.isEmpty()) {
            // The fields are wanted for their bits, which do not change.
            return;
        }
        String name = target.segments().getLast().name();
        walker.countSteps(wanted.size());
        for (FieldPlace.Field field : List.copyOf(found.values())) {
            String key = field.key();
            if (FieldNames.isNamed(key.replaceAll("\\[\\d+]", ""), name)) {
                found.values().remove(field);
            }
        }
    }

    /**
     * Goes after a condition or a loop: from here on, the places depend on it.
     *
     * @param place its statement
     * @param isLoop true for a loop
     */
    @Override
    public void openBranches(Optional<SourceLocation> place, boolean isLoop) {
        texts.append(bits).append(FieldPlace.CONDITION).append(place);
        bits = 0;
        isConditional = true;
        openBranches++;
        openLoops += isLoop ? 1 : 0;
    }

    /**
     * Notes the end of the contents of a condition or of a loop.
     *
     * @param isLoop true for a loop
     */
    @Override
    public void closeBranches(boolean isLoop) {
        openBranches--;
        openLoops -= isLoop ? 1 : 0;
    }

    /**
     * Tells that there is no message.
     *
     * @return false
     */
    @Override
    public boolean hasMessage() {
        return false;
    }

    /**
     * Number of bits since the last text without a fixed size.
     *
     * @return the number
     */
    @Override
    public long position() {
        return bits;
    }

    /**
     * Gives what has no fixed size.
     *
     * @return its description, as {@link FieldPlace} holds it
     */
    @Override
    public String texts() {
        return texts.toString();
    }

    /**
     * Goes after some bits.
     *
     * @param count their number
     */
    private void advance(long count) {
        bits += count;
        // Beyond a condition, nothing is sure to be there.
        fixedBits += isConditional ? 0 : count;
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
     * Compares a member of a bitfield with the fields wanted.
     *
     * @param type its type
     * @return nothing
     */
    @Override
    public Seen member(ResolvedType type) {
        compare(type, unitOrder, new FieldPlace(texts.toString(), bits, unitBits, usedBits));
        usedBits += type.bits();
        return null;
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

    /** Has no effect: there is no message yet. */
    @Override
    public void noMatchingCase() {
        // Nothing to find here.
    }

    /**
     * Tells whether every place wanted is passed.
     *
     * @return true to stop
     */
    @Override
    public boolean isDone() {
        if (last.isEmpty()) {
            return false;
        }
        walker.countCopy(texts.length());
        FieldPlace current = new FieldPlace(texts.toString(), bits, 0, 0);
        // A place that is passed stays so: each one is compared once more than needed at most.
        while (passed < last.size() && current.isAfter(last.get(passed))) {
            passed++;
        }
        return passed == last.size();
    }
}
