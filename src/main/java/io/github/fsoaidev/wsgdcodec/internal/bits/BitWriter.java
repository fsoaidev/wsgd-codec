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
 * Writes one message, bit after bit. Used by one thread.
 *
 * <p>Bits are written in order, the highest of each byte first (AMB-04), as {@link BitReader} reads them. The bits
 * that follow the last one, up to the end of its byte, are always 0, whatever the buffer held before (FR-ENC-015). A
 * write that fails changes neither the buffer nor the position, and gives this position in its failure.
 */
public final class BitWriter {

    /** Largest number of bits written at once. */
    private static final int LARGEST_WRITE = Long.SIZE;

    /** Space for the message. Its own position is never used. */
    private final ByteBuffer message;

    /** Number of bits of this space. */
    private final long end;

    /** Offset of the next bit. */
    private long position;

    /**
     * Creates a writer.
     *
     * @param message space for the message
     */
    private BitWriter(ByteBuffer message) {
        this.message = message;
        this.end = (long) message.limit() * Byte.SIZE;
    }

    /**
     * Creates a writer for the bytes between the position and the limit of a buffer.
     *
     * @param buffer the buffer, which is not read-only. Its position and its byte order are never changed: the writer
     *     has its own
     * @return a writer placed on the first bit
     */
    public static BitWriter of(ByteBuffer buffer) {
        return new BitWriter(buffer.slice());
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
     * Number of bits up to the next whole byte.
     *
     * @return the number, from 0 to 7
     */
    public int bitsToNextByte() {
        return (int) (-position & Byte.SIZE - 1);
    }

    /**
     * Writes the lowest bits of a number.
     *
     * @param value the number. Its other bits have no effect
     * @param bits size, from 1 to 64
     * @param order order of the bytes. It has no effect inside one byte. On several bytes, little endian needs whole
     *     ones (AMB-04)
     */
    public void write(long value, int bits, ByteOrder order) {
        put(value, bits, order, false);
    }

    /**
     * Completes a value that was written as 0 because it was not known yet. The position does not change.
     *
     * @param start offset of its first bit
     * @param value the number
     * @param bits size, as it was written
     * @param order order of the bytes, as it was written
     */
    public void fill(long start, long value, int bits, ByteOrder order) {
        long current = position;
        position = start;
        put(value, bits, order, true);
        position = current;
    }

    /**
     * Writes the lowest bits of a number.
     *
     * @param value the number
     * @param bits size, from 1 to 64
     * @param order order of the bytes
     * @param isKept true to add the bits to those of the message, false to start each new byte from 0
     */
    private void put(long value, int bits, ByteOrder order, boolean isKept) {
        if (bits < 1 || bits > LARGEST_WRITE) {
            throw new IllegalArgumentException("cannot write " + bits + " bits at once");
        }
        boolean isInOneByte = position % Byte.SIZE + bits <= Byte.SIZE;
        boolean isLittle = order == ByteOrder.LITTLE_ENDIAN && !isInOneByte;
        if (isLittle && (bits % Byte.SIZE != 0 || bitsToNextByte() != 0)) {
            throw failure(ErrorCode.UNSUPPORTED_BYTE_ORDER,
                    "little endian needs whole bytes, or bits of a single byte: "
                            + bits + " bits at bit " + position);
        }
        if (bits > end - position) {
            throw tooSmall(bits + " bits");
        }
        long ordered = isLittle ? Long.reverseBytes(value) >>> LARGEST_WRITE - bits : value;
        int missing = bits;
        while (missing > 0) {
            int used = (int) (position % Byte.SIZE);
            int given = Math.min(Byte.SIZE - used, missing);
            long part = ordered >>> missing - given & (1 << given) - 1;
            int index = (int) (position / Byte.SIZE);
            // A new byte starts from 0: what the buffer held must not go out with the message (CWE-226).
            int before = used == 0 && !isKept ? 0 : message.get(index);
            message.put(index, (byte) (before | part << Byte.SIZE - used - given));
            position += given;
            missing -= given;
        }
    }

    /**
     * Writes bytes as they are.
     *
     * @param bytes the bytes
     */
    public void writeBytes(byte[] bytes) {
        requireBytes(bytes.length);
        message.put((int) (position / Byte.SIZE), bytes);
        position += (long) bytes.length * Byte.SIZE;
    }

    /**
     * Writes bytes that are 0.
     *
     * @param count their number, not negative
     */
    public void writeZeroBytes(long count) {
        requireBytes(count);
        int start = (int) (position / Byte.SIZE);
        for (int index = start; index < start + count; index++) {
            message.put(index, (byte) 0);
        }
        position += count * Byte.SIZE;
    }

    /**
     * Writes bits that are 0, for what is not in the map.
     *
     * @param bits their number, from 0 to 64
     */
    public void skip(int bits) {
        if (bits > 0) {
            write(0, bits, ByteOrder.BIG_ENDIAN);
        }
    }

    /**
     * Refuses bytes that do not start a byte (F-10), or that exceed the space left.
     *
     * @param count their number
     */
    public void requireBytes(long count) {
        if (bitsToNextByte() != 0) {
            throw failure(ErrorCode.UNSUPPORTED_CONSTRUCT,
                    "bytes and texts must start on a whole byte, not at bit " + position);
        }
        // Not compared in bits: the product could overflow.
        if (count > (end - position) / Byte.SIZE) {
            throw tooSmall(count + " bytes");
        }
    }

    /**
     * Creates the failure of a buffer that is too small (FR-ENC-019).
     *
     * @param wanted what was to be written
     * @return the failure, to be thrown
     */
    private CodecFailure tooSmall(String wanted) {
        return failure(ErrorCode.BUFFER_TOO_SMALL,
                "the buffer is too small: " + wanted + " needed, " + (end - position) + " bits left");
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
