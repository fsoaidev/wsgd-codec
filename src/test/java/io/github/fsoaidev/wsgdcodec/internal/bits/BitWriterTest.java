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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.testing.Generators;
import io.github.fsoaidev.wsgdcodec.testing.PropertyRunner;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link BitWriter} (FR-ENC-001, FR-ENC-015, FR-ENC-019, QR-SEC-001, QR-SEC-003, AMB-04).
 */
class BitWriterTest {

    /**
     * Sizes to write one after the other.
     *
     * @param values the numbers
     * @param sizes their sizes in bits
     * @param isLittle true for little endian
     */
    private record Writing(long[] values, int[] sizes, boolean isLittle) {

        /**
         * Text shown by a failure.
         *
         * @return the numbers and the sizes
         */
        @Override
        public String toString() {
            return Arrays.toString(values) + " " + Arrays.toString(sizes) + (isLittle ? " little" : " big");
        }

        /**
         * Byte order.
         *
         * @return the order, as the JDK names it
         */
        ByteOrder order() {
            return isLittle ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN;
        }
    }

    /**
     * Writes some bits in a buffer of FF. Expected bytes worked out by hand.
     *
     * @param skipped number of bits before
     * @param value the number, in hexadecimal
     * @param bits its size
     * @param order first letter of the byte order
     * @param expected content of the buffer
     */
    @ParameterizedTest
    @CsvSource({
        "0, 1, 1, B, 80FFFFFFFFFFFFFFFF", "7, 1, 1, B, 01FFFFFFFFFFFFFFFF", "7, 1, 1, L, 01FFFFFFFFFFFFFFFF",
        "0, A, 4, L, A0FFFFFFFFFFFFFFFF", "4, A5, 4, B, 05FFFFFFFFFFFFFFFF", "1, 25, 7, L, 25FFFFFFFFFFFFFFFF",
        "0, A5, 8, B, A5FFFFFFFFFFFFFFFF", "0, A5, 8, L, A5FFFFFFFFFFFFFFFF", "4, A5, 8, B, 0A50FFFFFFFFFFFFFF",
        "7, 3, 2, B, 0180FFFFFFFFFFFFFF", "0, A53, 12, B, A530FFFFFFFFFFFFFF", "4, 53C, 12, B, 053CFFFFFFFFFFFFFF",
        "0, 1234, 16, B, 1234FFFFFFFFFFFFFF", "0, 1234, 16, L, 3412FFFFFFFFFFFFFF",
        "8, 1234, 16, L, 003412FFFFFFFFFFFF",
        "0, 123456, 24, L, 563412FFFFFFFFFFFF", "0, 12345678, 32, L, 78563412FFFFFFFFFF",
        "0, 123456789A, 40, L, 9A78563412FFFFFFFF", "3, 1FFFFF, 21, B, 1FFFFFFFFFFFFFFFFF",
        "0, 123456789ABCDEF0, 64, B, 123456789ABCDEF0FF", "0, 123456789ABCDEF0, 64, L, F0DEBC9A78563412FF",
        "4, 123456789ABCDEF0, 64, B, 0123456789ABCDEF00", "0, FFFFFFFFFFFFFFFF, 5, B, F8FFFFFFFFFFFFFFFF"})
    void writesBits(int skipped, String value, int bits, String order, String expected) {
        byte[] content = filled(9);
        BitWriter writer = BitWriter.of(ByteBuffer.wrap(content));
        writer.skip(skipped);
        writer.write(Long.parseUnsignedLong(value, 16), bits,
                "L".equals(order) ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        assertEquals(expected, HexFormat.of().withUpperCase().formatHex(content));
        assertEquals(skipped + bits, writer.position());
        assertEquals((8 - (skipped + bits) % 8) % 8, writer.bitsToNextByte());
    }

    /** What is written is read again, at any position, and the bits that end the last byte are 0. */
    @Test
    void agreesWithTheReader() {
        PropertyRunner.forAll(random -> {
            boolean isLittle = random.nextBoolean();
            int[] sizes = new int[1 + random.nextInt(12)];
            for (int i = 0; i < sizes.length; i++) {
                sizes[i] = isLittle ? 8 * (1 + random.nextInt(8)) : 1 + random.nextInt(64);
            }
            return new Writing(random.longs(sizes.length).toArray(), sizes, isLittle);
        }, writing -> {
            int total = Arrays.stream(writing.sizes()).sum();
            byte[] content = filled((total + 7) / 8);
            BitWriter writer = BitWriter.of(ByteBuffer.wrap(content));
            for (int i = 0; i < writing.sizes().length; i++) {
                writer.write(writing.values()[i], writing.sizes()[i], writing.order());
            }
            assertEquals(total, writer.position());
            BitReader reader = BitReader.of(ByteBuffer.wrap(content));
            for (int i = 0; i < writing.sizes().length; i++) {
                assertEquals(writing.values()[i] << -writing.sizes()[i] >>> -writing.sizes()[i],
                        reader.read(writing.sizes()[i], writing.order()));
            }
            assertEquals(true, reader.skip(reader.bitsToNextByte()));
        });
    }

    /** What is read is written again with the same bytes. */
    @Test
    void writesWhatWasRead() {
        PropertyRunner.forAll(Generators.bytes(40), message -> {
            BitReader reader = BitReader.of(ByteBuffer.wrap(message));
            byte[] copy = filled(message.length);
            BitWriter writer = BitWriter.of(ByteBuffer.wrap(copy));
            int size = 1;
            while (reader.remaining() > 0) {
                int bits = (int) Math.min(size, reader.remaining());
                writer.write(reader.read(bits, ByteOrder.BIG_ENDIAN), bits, ByteOrder.BIG_ENDIAN);
                size = size % 64 + 5;
                size = Math.min(size, 64);
            }
            assertArrayEquals(message, copy);
        });
    }

    /** Only the bytes between the position and the limit change, and the buffer keeps its state. */
    @Test
    void staysInsideTheBuffer() {
        PropertyRunner.forAll(Generators.bytes(20), message -> {
            // Guard bytes on both sides.
            ByteBuffer buffer = ByteBuffer.allocateDirect(message.length + 8);
            for (int i = 0; i < buffer.capacity(); i++) {
                buffer.put(i, (byte) 0x55);
            }
            buffer.position(2).mark().position(4).limit(message.length + 4).order(ByteOrder.LITTLE_ENDIAN);
            BitWriter writer = BitWriter.of(buffer);
            writer.writeBytes(message);
            assertFull(writer);
            assertEquals(4, buffer.position());
            assertEquals(message.length + 4, buffer.limit());
            assertEquals(ByteOrder.LITTLE_ENDIAN, buffer.order());
            assertEquals(2, buffer.reset().position());
            buffer.clear();
            byte[] after = new byte[buffer.capacity()];
            buffer.get(after);
            byte[] expected = new byte[after.length];
            Arrays.fill(expected, (byte) 0x55);
            System.arraycopy(message, 0, expected, 4, message.length);
            assertArrayEquals(expected, after);
        });
    }

    /** Bytes that are 0 replace what the buffer held, one after the other. */
    @Test
    void writesZeroBytes() {
        byte[] content = filled(6);
        BitWriter writer = BitWriter.of(ByteBuffer.wrap(content));
        writer.writeBytes(new byte[] {1});
        writer.writeZeroBytes(0);
        writer.writeZeroBytes(3);
        assertEquals(32, writer.position());
        assertArrayEquals(new byte[] {1, 0, 0, 0, -1, -1}, content);
        writer.writeBytes(new byte[] {2});
        assertArrayEquals(new byte[] {1, 0, 0, 0, 2, -1}, content);
    }

    /** Skipping writes 0, up to the end of the byte. */
    @Test
    void skipsBits() {
        byte[] content = filled(3);
        BitWriter writer = BitWriter.of(ByteBuffer.wrap(content));
        writer.skip(0);
        assertArrayEquals(filled(3), content);
        writer.write(7, 3, ByteOrder.BIG_ENDIAN);
        writer.skip(writer.bitsToNextByte());
        assertEquals(8, writer.position());
        writer.skip(9);
        assertArrayEquals(new byte[] {(byte) 0xE0, 0, 0}, content);
    }

    /**
     * Little endian is refused on several bytes when their number is not whole, as when reading.
     *
     * @param skipped number of bits before
     * @param bits number of bits written
     */
    @ParameterizedTest
    @CsvSource({"0, 12", "0, 9", "4, 15", "1, 9", "7, 2"})
    void refusesLittleEndianOnPartialBytes(int skipped, int bits) {
        byte[] content = filled(8);
        BitWriter writer = BitWriter.of(ByteBuffer.wrap(content));
        writer.skip(skipped);
        assertUnchanged(ErrorCode.UNSUPPORTED_BYTE_ORDER, content, writer,
                () -> writer.write(0, bits, ByteOrder.LITTLE_ENDIAN));
    }

    /** Whole bytes and texts can start anywhere, as when reading (AMB-04). */
    @Test
    void writesFromAnyBit() {
        byte[] content = new byte[4];
        BitWriter writer = BitWriter.of(ByteBuffer.wrap(content));
        writer.write(1, 4, ByteOrder.BIG_ENDIAN);
        writer.write(0x4523, 16, ByteOrder.LITTLE_ENDIAN);
        writer.writeText(new byte[] {'A'}, 1);
        writer.write(5, 4, ByteOrder.BIG_ENDIAN);
        assertArrayEquals(new byte[] {0x12, 0x34, 0x54, 0x15}, content);
    }

    /** One bit too many is refused, and changes nothing. */
    @Test
    void refusesToWriteAfterTheEnd() {
        for (int skipped : new int[] {0, 5, 8, 15}) {
            byte[] content = filled(2);
            BitWriter writer = BitWriter.of(ByteBuffer.wrap(content));
            writer.skip(skipped);
            CodecFailure failure = assertUnchanged(ErrorCode.BUFFER_TOO_SMALL, content, writer,
                    () -> writer.write(0, 17 - skipped, ByteOrder.BIG_ENDIAN));
            assertEquals("the buffer is too small: " + (17 - skipped) + " bits needed, " + (16 - skipped)
                    + " bits left", failure.getMessage());
            writer.write(0, 16 - skipped, ByteOrder.BIG_ENDIAN);
            assertFull(writer);
        }
    }

    /**
     * A huge size fails at once.
     *
     * @param count number of bytes wanted, in a buffer of 3 bytes
     */
    @ParameterizedTest
    @ValueSource(longs = {4, 2_000_000_000, 1L << 61, Long.MAX_VALUE})
    void refusesTooManyBytes(long count) {
        byte[] content = filled(3);
        BitWriter writer = BitWriter.of(ByteBuffer.wrap(content));
        assertUnchanged(ErrorCode.BUFFER_TOO_SMALL, content, writer, () -> writer.writeZeroBytes(count));
        CodecFailure failure = assertUnchanged(ErrorCode.BUFFER_TOO_SMALL, content, writer,
                () -> writer.requireBytes(count));
        assertEquals("the buffer is too small: " + count + " bytes needed, 24 bits left", failure.getMessage());
        assertUnchanged(ErrorCode.BUFFER_TOO_SMALL, content, writer, () -> writer.writeBytes(new byte[4]));
        writer.requireBytes(3);
    }

    /** A value written as 0 is completed later, without any effect on its neighbours nor on the position. */
    @Test
    void fillsAValueLater() {
        byte[] content = filled(6);
        BitWriter writer = BitWriter.of(ByteBuffer.wrap(content));
        writer.write(0xA, 4, ByteOrder.BIG_ENDIAN);
        writer.write(0, 12, ByteOrder.BIG_ENDIAN);
        writer.write(0, 4, ByteOrder.BIG_ENDIAN);
        writer.write(0xB, 4, ByteOrder.BIG_ENDIAN);
        writer.write(0, 16, ByteOrder.LITTLE_ENDIAN);
        writer.fill(4, 0x123, 12, ByteOrder.BIG_ENDIAN);
        writer.fill(16, 0xC, 4, ByteOrder.BIG_ENDIAN);
        writer.fill(24, 0x4567, 16, ByteOrder.LITTLE_ENDIAN);
        assertEquals(40, writer.position());
        assertArrayEquals(new byte[] {(byte) 0xA1, 0x23, (byte) 0xCB, 0x67, 0x45, -1}, content);
    }

    /** What is already written leaves less space. */
    @Test
    void countsTheSpaceLeft() {
        byte[] content = filled(3);
        BitWriter writer = BitWriter.of(ByteBuffer.wrap(content));
        writer.writeBytes(new byte[2]);
        writer.requireBytes(1);
        assertUnchanged(ErrorCode.BUFFER_TOO_SMALL, content, writer, () -> writer.requireBytes(2));
        assertUnchanged(ErrorCode.BUFFER_TOO_SMALL, content, writer, () -> writer.writeBytes(new byte[2]));
        assertUnchanged(ErrorCode.BUFFER_TOO_SMALL, content, writer, () -> writer.writeZeroBytes(2));
    }

    /** Bytes and texts start on a whole byte (F-10). */
    @Test
    void refusesBytesInTheMiddleOfAByte() {
        byte[] content = filled(3);
        BitWriter writer = BitWriter.of(ByteBuffer.wrap(content));
        writer.skip(1);
        assertUnchanged(ErrorCode.UNSUPPORTED_CONSTRUCT, content, writer, () -> writer.writeBytes(new byte[1]));
        assertUnchanged(ErrorCode.UNSUPPORTED_CONSTRUCT, content, writer, () -> writer.writeZeroBytes(1));
    }

    /** A size that no type has is a fault of the caller. */
    @Test
    void refusesImpossibleSizes() {
        BitWriter writer = BitWriter.of(ByteBuffer.allocate(20));
        assertThrows(IllegalArgumentException.class, () -> writer.write(0, 0, ByteOrder.BIG_ENDIAN));
        assertThrows(IllegalArgumentException.class, () -> writer.write(0, 65, ByteOrder.BIG_ENDIAN));
    }

    /**
     * Checks that a writer has no space left.
     *
     * @param writer the writer
     */
    private static void assertFull(BitWriter writer) {
        assertEquals(ErrorCode.BUFFER_TOO_SMALL, assertThrows(CodecFailure.class,
                () -> writer.write(0, 1, ByteOrder.BIG_ENDIAN)).code());
    }

    /**
     * Checks that a write fails, gives its position, and changes nothing.
     *
     * @param code code expected
     * @param content content of the buffer
     * @param writer the writer
     * @param write the write
     * @return the failure
     */
    private static CodecFailure assertUnchanged(
            ErrorCode code, byte[] content, BitWriter writer, Executable write) {
        byte[] before = content.clone();
        long position = writer.position();
        CodecFailure failure = assertThrows(CodecFailure.class, write);
        assertEquals(code, failure.code());
        assertEquals(OptionalLong.of(position), failure.bitOffset());
        assertEquals(position, writer.position());
        assertArrayEquals(before, content);
        return failure;
    }

    /**
     * Creates bytes whose bits are all 1, as an earlier use of the buffer could leave them.
     *
     * @param size their number
     * @return the bytes
     */
    private static byte[] filled(int size) {
        byte[] bytes = new byte[size];
        Arrays.fill(bytes, (byte) 0xFF);
        return bytes;
    }
}
