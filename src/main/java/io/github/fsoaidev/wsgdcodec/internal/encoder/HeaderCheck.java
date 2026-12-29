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
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.OptionalLong;

/**
 * Checks that a reader finds a whole header in a message that was just written. A reader starts with the header, even
 * if the main type does not hold it: a text of the header could then have no end (FR-ENC-014). Used once.
 */
final class HeaderCheck implements FieldHandler {

    /** Reads the message. */
    private final BitReader reader;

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
        this.reader = BitReader.of(message);
        this.walker = new ContentWalker(description, this);
        this.header = description.header();
    }

    /** Reads the header, and fails if the message does not hold all of it. */
    void run() {
        try {
            walker.walk(header);
        } catch (CodecFailure failure) {
            if (failure.code() != ErrorCode.TRUNCATED_MESSAGE) {
                throw failure;
            }
            throw CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT,
                    "the message does not hold a whole header, so nobody could read it").build();
        }
    }

    /**
     * Goes after a value.
     *
     * @param type its type
     * @param order order of its bytes
     */
    @Override
    public void value(ResolvedType type, ByteOrder order) {
        if (type.isMadeOfBits()) {
            reader.read(type.bits(), order);
            return;
        }
        OptionalLong size = ValueWriter.size(type);
        if (size.isPresent()) {
            reader.readBytes(size.getAsLong());
        } else {
            reader.readBytes(reader.countBytesBefore(0, type.endsAtLine() ? '\n' : 0));
            reader.skip(Byte.SIZE);
        }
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
     * Goes after a bitfield.
     *
     * @param bits its size
     * @param order order of its bytes
     */
    @Override
    public void openBitfield(int bits, ByteOrder order) {
        reader.read(bits, order);
    }

    /**
     * Has no effect: the bitfield is already read.
     *
     * @param type its type
     */
    @Override
    public void member(ResolvedType type) {
        // Nothing to read.
    }

    /** Has no effect: the bitfield is already read. */
    @Override
    public void closeBitfield() {
        // Nothing to read.
    }

    /** Has no effect: the content reports its own problems. */
    @Override
    public void reportedProblem() {
        // Nothing to read.
    }
}
