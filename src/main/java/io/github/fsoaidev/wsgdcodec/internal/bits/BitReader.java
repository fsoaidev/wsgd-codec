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
package io.github.fsoaidev.wsgdcodec.internal.bits;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Reads one message, bit after bit. Used by one thread.
 *
 * <p>Bits are read in order, the highest of each byte first (AMB-04). A read that fails leaves the position where
 * it was, and gives this position in its failure.
 */
public final class BitReader {

    /** Largest number of bits read at once. */
    private static final int LARGEST_READ = Long.SIZE;

    /** Mask that turns a byte into a number that is never negative. */
    private static final int BYTE_MASK = 0xFF;

    /** The message. Its own position is never used. */
    private final ByteBuffer message;

    /** Number of bits of the message. */
    private final long end;

    /** Offset of the next bit. */
    private long position;

    /**
     * Creates a reader.
     *
     * @param message the message
     */
    private BitReader(ByteBuffer message) {
        this.message = message;
        this.end = (long) message.limit() * Byte.SIZE;
    }

    /**
     * Creates a reader for the bytes between the position and the limit of a buffer.
     *
     * @param buffer the buffer. It is never changed: the reader has its own position and byte order
     * @return a reader placed on the first bit
     */
    public static BitReader of(ByteBuffer buffer) {
        return new BitReader(buffer.slice());
    }

    /**
     * Offset of the next bit.
     *
     * @return the number of bits since the start of the message
     */
    public long position() {
        return position;
    }

    /**
     * Number of bits still to read.
     *
     * @return the number of bits before the end of the message
     */
    public long remaining() {
        return end - position;
    }

    /**
     * Reads an unsigned number. With 64 bits, the result is the one of these bits seen as a signed number.
     *
     * @param bits size, from 1 to 64
     * @param order order of the bytes. It has no effect inside one byte. On several
     *     bytes, little endian needs a whole number of them, wherever they start (AMB-04)
     * @return the number
     */
    public long read(int bits, ByteOrder order) {
        if (bits < 1 || bits > LARGEST_READ) {
            throw new IllegalArgumentException("cannot read " + bits + " bits at once");
        }
        boolean isInOneByte = position % Byte.SIZE + bits <= Byte.SIZE;
        boolean isLittle = order == ByteOrder.LITTLE_ENDIAN && !isInOneByte;
        if (isLittle && bits % Byte.SIZE != 0) {
            throw failure(ErrorCode.UNSUPPORTED_BYTE_ORDER,
                    "little endian needs a whole number of bytes, or bits of a single byte: "
                            + bits + " bits at bit " + position);
        }
        requireBits(bits);
        long value = 0;
        int missing = bits;
        while (missing > 0) {
            int used = (int) (position % Byte.SIZE);
            int taken = Math.min(Byte.SIZE - used, missing);
            int current = unsignedByte(position / Byte.SIZE);
            int part = current >> Byte.SIZE - used - taken & (1 << taken) - 1;
            value = value << taken | part;
            position += taken;
            missing -= taken;
        }
        return isLittle ? Long.reverseBytes(value) >>> LARGEST_READ - bits : value;
    }

    /**
     * Reads bytes as they are. Nothing is allocated before the size is checked (QR-SEC-003).
     *
     * @param count number of bytes, not negative
     * @return a new array
     */
    public byte[] readBytes(long count) {
        requireAligned();
        requireBytes(count);
        byte[] bytes = new byte[(int) count];
        message.get((int) (position / Byte.SIZE), bytes);
        position += count * Byte.SIZE;
        return bytes;
    }

    /**
     * Reads the bytes of a text, which can start inside a byte (AMB-04).
     *
     * @param count number of bytes, not negative
     * @return a new array
     */
    public byte[] readTextBytes(long count) {
        if (isAligned()) {
            return readBytes(count);
        }
        requireBytes(count);
        byte[] bytes = new byte[(int) count];
        for (int index = 0; index < bytes.length; index++) {
            bytes[index] = (byte) read(Byte.SIZE, ByteOrder.BIG_ENDIAN);
        }
        return bytes;
    }

    /**
     * Counts the bytes that precede one of two values, without moving.
     *
     * @param first a value that ends the search, from 0 to 255
     * @param second another one, which may be the same
     * @return the number of bytes before it, or before the end of the message if there is none
     */
    public long countBytesBefore(int first, int second) {
        long start = position;
        long count = 0;
        while (remaining() >= Byte.SIZE) {
            long current = read(Byte.SIZE, ByteOrder.BIG_ENDIAN);
            if (current == first || current == second) {
                break;
            }
            count++;
        }
        position = start;
        return count;
    }

    /**
     * Skips bits.
     *
     * @param bits their number, from 0 to 64
     * @return true if they were all 0
     */
    public boolean skip(int bits) {
        return bits == 0 || read(bits, ByteOrder.BIG_ENDIAN) == 0;
    }

    /**
     * Number of bits up to the next whole byte.
     *
     * @return the number, from 0 to 7
     */
    public int bitsToNextByte() {
        return (int) (-position & Byte.SIZE - 1);
    }

    /**
     * Tells whether the next bit is the first one of a byte.
     *
     * @return true if it is
     */
    private boolean isAligned() {
        return bitsToNextByte() == 0;
    }

    /**
     * Gives a byte of the message.
     *
     * @param index its number, already checked
     * @return its value, from 0 to 255
     */
    private int unsignedByte(long index) {
        return message.get((int) index) & BYTE_MASK;
    }

    /**
     * Refuses data that must start a byte, and does not (F-10).
     */
    private void requireAligned() {
        if (!isAligned()) {
            throw failure(ErrorCode.UNSUPPORTED_CONSTRUCT,
                    "raw data must start on a whole byte, not at bit " + position);
        }
    }

    /**
     * Refuses to read after the end.
     *
     * @param count number of bytes wanted
     */
    private void requireBytes(long count) {
        // Not compared in bits: the product could overflow.
        if (count > remaining() / Byte.SIZE) {
            throw truncated(count + " bytes");
        }
    }

    /**
     * Refuses to read after the end.
     *
     * @param bits number of bits wanted
     */
    private void requireBits(int bits) {
        if (bits > remaining()) {
            throw truncated(bits + " bits");
        }
    }

    /**
     * Creates the failure of a message that is too short.
     *
     * @param wanted what was to be read
     * @return the failure, to be thrown
     */
    private CodecFailure truncated(String wanted) {
        return failure(ErrorCode.TRUNCATED_MESSAGE,
                "the message ends too early: " + wanted + " needed, " + remaining() + " bits left");
    }

    /**
     * Creates a failure at the current position.
     *
     * @param code its code
     * @param text its text
     * @return the failure, to be thrown
     */
    private CodecFailure failure(ErrorCode code, String text) {
        return CodecFailure.because(code, text).bitOffset(position).build();
    }
}
