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
import io.github.fsoaidev.wsgdcodec.testing.Generator;
import io.github.fsoaidev.wsgdcodec.testing.Generators;
import io.github.fsoaidev.wsgdcodec.testing.PropertyRunner;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link BitReader} (FR-DEC-002, FR-DEC-003, FR-DEC-020, QR-SEC-001, QR-SEC-003, AMB-04).
 */
class BitReaderTest {

    /** Message with the sizes to read in it. */
    private record Reading(byte[] message, int[] sizes, boolean isLittle) {

        /**
         * Text shown by a failure.
         *
         * @return the message and the sizes
         */
        @Override
        public String toString() {
            return HexFormat.of().formatHex(message) + " " + Arrays.toString(sizes) + (isLittle ? " little" : " big");
        }
    }

    /**
     * Reads some bits at a place of the message A5 3C 0F F0 81 7E 12 34. Expected values worked out by hand.
     *
     * @param skipped number of bits before
     * @param bits number of bits read
     * @param order first letter of the byte order
     * @param expected value, in hexadecimal
     */
    @ParameterizedTest
    @CsvSource({
        "0, 1, B, 1", "1, 1, B, 0", "0, 4, B, A", "4, 4, B, 5", "0, 8, B, A5", "0, 8, L, A5", "3, 5, B, 5",
        "4, 8, B, 53", "6, 4, B, 4", "7, 2, B, 2", "0, 12, B, A53", "4, 12, B, 53C", "0, 16, B, A53C", "0, 16, L, 3CA5",
        "8, 16, L, 0F3C", "0, 24, B, A53C0F", "0, 24, L, 0F3CA5", "0, 32, B, A53C0FF0", "0, 32, L, F00F3CA5",
        "0, 40, L, 81F00F3CA5", "0, 48, B, A53C0FF0817E", "16, 48, L, 34127E81F00F", "0, 64, B, A53C0FF0817E1234",
        "0, 64, L, 34127E81F00F3CA5", "1, 63, B, 253C0FF0817E1234", "63, 1, B, 0", "61, 3, B, 4"})
    void readsBits(int skipped, int bits, String order, String expected) {
        BitReader reader = readerOf("A53C0FF0817E1234");
        reader.skip(skipped);
        ByteOrder wanted = "L".equals(order) ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN;
        assertEquals(expected.replaceFirst("^0+(?=.)", ""), Long.toHexString(reader.read(bits, wanted)).toUpperCase());
        assertEquals(skipped + bits, reader.position());
        assertEquals(64 - skipped - bits, reader.remaining());
    }

    /** Any sequence of reads gives the same values as a slow reading on a text of 0 and 1. */
    @Test
    void agreesWithNaiveReading() {
        Generator<Long> bits = Generators.longs(1, 64);
        Generator<Long> bytes = Generators.longs(1, 8);
        PropertyRunner.forAll(random -> {
            boolean isLittle = random.nextBoolean();
            int[] sizes = random.ints(1 + random.nextInt(12), 0, 1).toArray();
            for (int i = 0; i < sizes.length; i++) {
                sizes[i] = Math.toIntExact(isLittle ? 8 * bytes.generate(random) : bits.generate(random));
            }
            return new Reading(Generators.bytes(40).generate(random), sizes, isLittle);
        }, reading -> {
            String digits = toBinary(reading.message());
            BitReader reader = BitReader.of(ByteBuffer.wrap(reading.message()));
            int position = 0;
            for (int size : reading.sizes()) {
                ByteOrder order = reading.isLittle() ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN;
                if (position + size > digits.length()) {
                    CodecFailure failure = assertThrows(CodecFailure.class, () -> reader.read(size, order));
                    assertEquals(ErrorCode.TRUNCATED_MESSAGE, failure.code());
                    assertEquals(OptionalLong.of(position), failure.bitOffset());
                    assertEquals(position, reader.position());
                } else {
                    String part = digits.substring(position, position + size);
                    String ordered = reading.isLittle() ? reverseBytes(part) : part;
                    assertEquals(new BigInteger(ordered, 2).longValue(), reader.read(size, order));
                    position += size;
                }
            }
        });
    }

    /** Only the bytes between the position and the limit are read, and the buffer does not change. */
    @Test
    void staysInsideTheBuffer() {
        PropertyRunner.forAll(Generators.bytes(20), message -> {
            // Guard bytes on both sides.
            ByteBuffer buffer = ByteBuffer.allocateDirect(message.length + 8);
            buffer.put(0, new byte[] {-1, -1, -1, -1}).put(4, message);
            buffer.put(message.length + 4, new byte[] {-1, -1, -1, -1});
            buffer.position(2).mark().position(4).limit(message.length + 4).order(ByteOrder.LITTLE_ENDIAN);
            BitReader reader = BitReader.of(buffer.asReadOnlyBuffer());
            assertArrayEquals(message, reader.readBytes(message.length));
            assertEquals(0, reader.remaining());
            assertThrows(CodecFailure.class, () -> reader.read(1, ByteOrder.BIG_ENDIAN));
            assertEquals(0, reader.countBytesBefore(255, 255));
            BitReader.of(buffer).readBytes(message.length);
            assertEquals(4, buffer.position());
            assertEquals(message.length + 4, buffer.limit());
            assertEquals(ByteOrder.LITTLE_ENDIAN, buffer.order());
            assertEquals(2, buffer.reset().position());
        });
    }

    /**
     * Inside one byte, both orders give the same value (AMB-04).
     *
     * @param skipped number of bits before
     * @param bits number of bits read
     * @param expected value worked out by hand
     */
    @ParameterizedTest
    @CsvSource({"0, 1, 1", "7, 1, 1", "0, 4, 10", "1, 7, 37", "4, 4, 5", "0, 8, 165", "10, 3, 7"})
    void ignoresTheOrderInsideOneByte(int skipped, int bits, long expected) {
        for (ByteOrder order : new ByteOrder[] {ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN}) {
            // 1010 0101 0011 1100
            BitReader reader = readerOf("A53C");
            reader.skip(skipped);
            assertEquals(expected, reader.read(bits, order));
        }
    }

    /**
     * Little endian is refused on several bytes when their number is not whole (AMB-04).
     *
     * @param skipped number of bits before
     * @param bits number of bits read
     */
    @ParameterizedTest
    @CsvSource({"0, 12", "0, 9", "4, 15", "1, 9", "7, 2"})
    void refusesLittleEndianOnPartialBytes(int skipped, int bits) {
        BitReader reader = readerOf("A53C0FF0817E1234");
        reader.skip(skipped);
        CodecFailure failure = assertThrows(CodecFailure.class, () -> reader.read(bits, ByteOrder.LITTLE_ENDIAN));
        assertEquals(ErrorCode.UNSUPPORTED_BYTE_ORDER, failure.code());
        assertEquals(OptionalLong.of(skipped), failure.bitOffset());
        assertEquals(skipped, reader.position());
    }

    /**
     * A huge size fails at once, without memory for it.
     *
     * @param count number of bytes wanted, in a message of 3 bytes
     */
    @ParameterizedTest
    @ValueSource(longs = {4, 2_000_000_000, 1L << 61, Long.MAX_VALUE})
    void checksSizeBeforeAllocation(long count) {
        BitReader reader = readerOf("010203");
        CodecFailure failure = assertThrows(CodecFailure.class, () -> reader.readBytes(count));
        assertEquals(ErrorCode.TRUNCATED_MESSAGE, failure.code());
        assertEquals("the message ends too early: " + count + " bytes needed, 24 bits left", failure.getMessage());
        assertEquals(0, reader.position());
    }

    /** Bytes are copied, and read one after the other. */
    @Test
    void readsBytes() {
        byte[] message = {1, 2, 3, 4};
        BitReader reader = BitReader.of(ByteBuffer.wrap(message));
        assertArrayEquals(new byte[0], reader.readBytes(0));
        byte[] first = reader.readBytes(3);
        first[0] = 9;
        assertEquals(1, message[0]);
        assertEquals(24, reader.position());
        assertArrayEquals(new byte[] {4}, reader.readBytes(1));
    }

    /**
     * Whole bytes can start anywhere: they are cut from the bits that follow, then put in order (AMB-04).
     *
     * @param skipped number of bits before
     * @param bits number of bits read
     * @param expected value worked out by hand
     */
    @ParameterizedTest
    @CsvSource({"4, 16, 0xC053", "1, 8, 0x4A", "4, 24, 0xFFC053", "8, 16, 0x0F3C"})
    void readsLittleEndianFromAnyBit(int skipped, int bits, String expected) {
        BitReader reader = readerOf("A53C0FF0817E1234");
        reader.skip(skipped);
        assertEquals(Long.decode(expected), reader.read(bits, ByteOrder.LITTLE_ENDIAN));
        assertEquals(skipped + bits, reader.position());
    }

    /** Raw data starts on a whole byte (F-10). A text can start anywhere (AMB-04). */
    @Test
    void refusesBytesInTheMiddleOfAByte() {
        BitReader reader = readerOf("0102");
        reader.skip(1);
        CodecFailure bytes = assertThrows(CodecFailure.class, () -> reader.readBytes(1));
        assertEquals(ErrorCode.UNSUPPORTED_CONSTRUCT, bytes.code());
        assertEquals(OptionalLong.of(1), bytes.bitOffset());
        // 0000 0001 0000 0010, from the second bit: 00000010, then seven bits that make no byte.
        assertEquals(0, reader.countBytesBefore(2, 2));
        assertEquals(1, reader.countBytesBefore(3, 3));
        assertArrayEquals(new byte[] {2}, reader.readTextBytes(1));
        assertEquals(9, reader.position());
        assertEquals(ErrorCode.TRUNCATED_MESSAGE,
                assertThrows(CodecFailure.class, () -> reader.readTextBytes(1)).code());
    }

    /** The end of a text is searched from the current byte, without moving. */
    @Test
    void countsBytesBeforeAMark() {
        BitReader reader = readerOf("00414280FF");
        assertEquals(0, reader.countBytesBefore(0, 0));
        reader.skip(8);
        assertEquals(1, reader.countBytesBefore(0x41 + 1, 0));
        assertEquals(2, reader.countBytesBefore(0, 0x80));
        assertEquals(3, reader.countBytesBefore(0xFF, 0xFF));
        assertEquals(8, reader.position());
        // Without any mark, all the bytes that remain are counted.
        assertEquals(4, reader.countBytesBefore(0, 0));
    }

    /** Skipped bits that are not 0 are noticed, up to the next whole byte. */
    @Test
    void skipsBits() {
        BitReader reader = readerOf("E00100");
        assertEquals(0, reader.bitsToNextByte());
        assertEquals(true, reader.skip(0));
        assertEquals(false, reader.skip(3));
        assertEquals(5, reader.bitsToNextByte());
        assertEquals(true, reader.skip(5));
        assertEquals(false, reader.skip(8));
        assertEquals(true, reader.skip(7));
        assertEquals(1, reader.bitsToNextByte());
    }

    /** A size that no type has is a fault of the caller. */
    @Test
    void refusesImpossibleSizes() {
        BitReader reader = readerOf("0102");
        assertThrows(IllegalArgumentException.class, () -> reader.read(0, ByteOrder.BIG_ENDIAN));
        assertThrows(IllegalArgumentException.class, () -> reader.read(65, ByteOrder.BIG_ENDIAN));
    }

    /**
     * Creates a reader.
     *
     * @param message the message, in hexadecimal
     * @return the reader
     */
    private static BitReader readerOf(String message) {
        return BitReader.of(ByteBuffer.wrap(HexFormat.of().parseHex(message)));
    }

    /**
     * Writes bytes in base 2.
     *
     * @param bytes the bytes
     * @return eight digits for each byte
     */
    private static String toBinary(byte[] bytes) {
        StringBuilder digits = new StringBuilder();
        for (byte one : bytes) {
            digits.append(Integer.toBinaryString(one & 0xFF | 0x100).substring(1));
        }
        return digits.toString();
    }

    /**
     * Reverses the order of the bytes written in base 2.
     *
     * @param digits eight digits for each byte
     * @return the last byte first
     */
    private static String reverseBytes(String digits) {
        StringBuilder reversed = new StringBuilder();
        for (int i = digits.length() - 8; i >= 0; i -= 8) {
            reversed.append(digits, i, i + 8);
        }
        return reversed.toString();
    }
}
