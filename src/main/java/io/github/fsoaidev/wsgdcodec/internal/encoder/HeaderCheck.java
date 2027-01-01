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
import io.github.fsoaidev.wsgdcodec.internal.bits.BitReader;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ContentWalker;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldHandler;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldValue;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.OrderChange;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Seen;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Selection;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.SwitchTable;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ValueReader;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.keys.ReservedKeys;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;

/**
 * Checks that a reader finds a whole header in a message that was just written. A reader starts with the header, even
 * if the main type does not hold it: a text of the header could then have no end. The reader must also find the
 * identifier of this very message (FR-ENC-014). Used once.
 */
final class HeaderCheck implements FieldHandler {

    /** Reads the message. */
    private final BitReader reader;

    /** Reads the values outside the bitfields. */
    private final ValueReader fields;

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** Bits of the current bitfield that no member has taken yet. */
    private long unit;

    /** Offset of the current bitfield. */
    private long unitStart;

    /** Size of the current bitfield. */
    private int unitBits;

    /** Number of bits that the members of the current bitfield have used. */
    private int usedBits;

    /** Order of the bytes of the current bitfield. */
    private ByteOrder unitOrder = ByteOrder.BIG_ENDIAN;

    /** Gives the length found at a place, as the header sees it, if there is one. */
    private final BiFunction<ResolvedType, Length.Place, Optional<Object>> lengths;

    /** Finds the fields of the header. */
    private final ContentWalker walker;

    /** Type of the header. */
    private final ResolvedType header;

    /**
     * Prepares the check.
     *
     * @param description what the messages of the description share
     * @param message the message, from its position to its limit; never changed
     */
    HeaderCheck(PreparedDescription description, ByteBuffer message) {
        this(description, message, (_, _) -> Optional.empty());
    }

    /**
     * Prepares a reading before the lengths are written.
     *
     * @param description what the messages of the description share
     * @param message the message, from its position to its limit; never changed
     * @param lengths gives the length found at a place, as the header sees it, if there is one
     */
    HeaderCheck(
            PreparedDescription description, ByteBuffer message,
            BiFunction<ResolvedType, Length.Place, Optional<Object>> lengths) {
        this.lengths = lengths;
        this.reader = BitReader.of(message);
        this.description = description;
        this.fields = new ValueReader(description, reader);
        this.walker = new ContentWalker(description, this);
        this.header = description.header();
    }

    /**
     * Reads the header, and fails if the message does not hold all of it.
     *
     * @return its commands that change the byte order, which a reader applies to the content too (AMB-30)
     */
    List<OrderChange> read() {
        try {
            walker.walk(header);
        } catch (CodecFailure failure) {
            if (failure.code() != ErrorCode.TRUNCATED_MESSAGE) {
                throw failure;
            }
            throw CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT,
                    "the message does not hold a whole header, so nobody could read it").build();
        }
        return walker.headerOrders();
    }

    /**
     * Calculates the total length as a reader does.
     *
     * @param expression the total length
     * @return the length, or a {@link io.github.fsoaidev.wsgdcodec.internal.evaluator.Pending} value if the lengths are
     *     not written yet
     */
    Object totalLength(Expression expression) {
        return walker.calculateLater(expression);
    }

    /**
     * Fails if the header, once read, designates another message.
     *
     * @param selection how a reader chooses the content
     * @param written the content that was written, with its identifier
     */
    void compare(Selection selection, ContentChooser.Chosen written) {
        if (!isFound(selection, written)) {
            throw CodecFailure.because(ErrorCode.IDENTIFIER_REQUIRED,
                    "a reader of the header would not find the identifier of this message")
                    .key(ReservedKeys.IDENTIFIER).build();
        }
    }

    /**
     * Tells whether a reader of the header finds the right identifier, and chooses the right content.
     *
     * @param selection how it chooses
     * @param written what was written
     * @return true if it does
     */
    private boolean isFound(Selection selection, ContentChooser.Chosen written) {
        try {
            for (Expression.Reference name : selection.fields()) {
                if (!written.identifier().seen().equals(walker.find(name).content())) {
                    return false;
                }
            }
            return selection.choose(walker.evaluator()).map(SwitchTable.Choice::rank)
                    .equals(Optional.of(written.choice().rank()));
        } catch (CodecFailure failure) {
            if (failure.code() != ErrorCode.EVALUATION_FAILED) {
                throw failure;
            }
            // The identifier is under a condition that does not hold.
            return false;
        }
    }

    /**
     * Chooses the content as a reader does, once it knows the identifier.
     *
     * @param description what the messages of the description share
     * @param selection the choice, which depends on one field
     * @param identifier value of this field, as the expressions see it
     * @return the case, or empty if none matches
     */
    static Optional<SwitchTable.Choice> choose(
            PreparedDescription description, Selection selection, Object identifier) {
        ContentWalker reader = new HeaderCheck(description, ByteBuffer.allocate(0)).walker;
        reader.start(description.header());
        selection.fields().forEach(name -> reader.suppose(name, identifier));
        return selection.choose(reader.evaluator());
    }

    /**
     * Reads a value, for the conditions that follow.
     *
     * @param type its type
     * @param order order of its bytes
     * @return the value
     */
    @Override
    public Seen value(ResolvedType type, ByteOrder order) {
        long start = reader.position();
        Object seen = fields.read(type, order).seen();
        return new Seen("", type.isMadeOfBits() ? length(type, start, type.bits(), 0, order).orElse(seen) : seen, 0);
    }

    /**
     * Finds the length that takes the place of a value.
     *
     * @param type type of the value
     * @param start offset of its first bit, or of the first bit of its bitfield
     * @param size its size, or the one of its bitfield
     * @param shift number of bits of the bitfield that are lower than the value
     * @param order order of the bytes
     * @return the length, or empty if the value is no length
     */
    private Optional<Object> length(ResolvedType type, long start, int size, int shift, ByteOrder order) {
        return lengths.apply(type, new Length.Place(start, size, shift, order, Optional.empty()));
    }

    /**
     * Goes after bits that are not in the map.
     *
     * @param bits their number, or 0 for those that remain in the current byte
     */
    @Override
    public void skip(int bits) {
        reader.skip(bits == 0 ? reader.bitsToNextByte() : bits);
    }

    /**
     * Reads a bitfield.
     *
     * @param bits its size
     * @param order order of its bytes
     */
    @Override
    public void openBitfield(int bits, ByteOrder order) {
        unitStart = reader.position();
        unitBits = bits;
        unitOrder = order;
        usedBits = 0;
        unit = reader.read(bits, order);
    }

    /**
     * Reads a member of the current bitfield.
     *
     * @param type its type
     * @return the value
     */
    @Override
    public Seen member(ResolvedType type) {
        int size = type.bits();
        long bits = unit & (1L << size) - 1;
        unit >>>= size;
        Object seen = description.value(type, bits).seen();
        Object found = length(type, unitStart, unitBits, usedBits, unitOrder).orElse(seen);
        usedBits += size;
        return new Seen("", found, 0);
    }

    /** Has no effect: the bitfield is already read. */
    @Override
    public void closeBitfield() {
        // Nothing to read.
    }

    /**
     * Gives no key to a variable: there is no map.
     *
     * @param type its type
     * @param value its value
     * @return nothing of use
     */
    @Override
    public Seen variable(ResolvedType type, FieldValue value) {
        return new Seen("", null, 0);
    }

    /**
     * Tells how much is read.
     *
     * @return the number of bits
     */
    @Override
    public long position() {
        return reader.position();
    }

    /**
     * Tells how much is left to read.
     *
     * @return the number of bits
     */
    @Override
    public long remaining() {
        return reader.remaining();
    }

    /** Has no effect: the content reports its own switches. */
    @Override
    public void noMatchingCase() {
        // Nothing to read.
    }

    /** Has no effect: the content reports its own problems. */
    @Override
    public void reportedProblem() {
        // Nothing to read.
    }
}
