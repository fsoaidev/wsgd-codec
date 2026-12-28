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
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.bits.BitWriter;
import io.github.fsoaidev.wsgdcodec.internal.converter.Encoded;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ContentWalker;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldHandler;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.SwitchTable;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.failure.SafeText;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Encodes the content of one message. Used once, by one thread.
 *
 * <p>As for decoding, a failure takes the place, the key and the position where it is caught.
 */
final class ContentEncoder implements FieldHandler {

    /** Explanation of the remarks made on a value. */
    private static final Map<DiagnosticCode, String> EXPLANATIONS = Map.of(
            DiagnosticCode.INVALID_DEFAULT,
            "the value is missing, and the 0 written instead is not a valid value of the field",
            DiagnosticCode.UNKNOWN_ENUM_VALUE, "the number is not a member of its enum");

    /** Writes the message. */
    private final BitWriter writer;

    /** Values of the application. */
    private final Map<String, Object> values;

    /** Receives the diagnostics. */
    private final Consumer<Diagnostic> diagnostics;

    /** Finds the fields. */
    private final ContentWalker walker;

    /** Converts the values. */
    private final ValueWriter converter;

    /** Keys of the fields written. */
    private final Set<String> written = new HashSet<>();

    /** Key of the value being written, or {@code null}. It is not always the path (ADR 0015). */
    private String currentKey;

    /** Order of the bytes of the current bitfield. */
    private ByteOrder unitOrder = ByteOrder.BIG_ENDIAN;

    /** Bits of the current bitfield. */
    private long unit;

    /** Number of bits that the members of the current bitfield have used. */
    private int usedBits;

    /** Size of the current bitfield. */
    private int unitBits;

    /**
     * Prepares the encoding of a message.
     *
     * @param description what the messages of the description share
     * @param buffer receives the message, from its position to its limit
     * @param values values by key, never changed
     * @param diagnostics receives the diagnostics
     */
    ContentEncoder(
            PreparedDescription description, ByteBuffer buffer, Map<String, Object> values,
            Consumer<Diagnostic> diagnostics) {
        this.writer = BitWriter.of(buffer);
        this.values = values;
        this.diagnostics = diagnostics;
        this.walker = new ContentWalker(description, this);
        this.converter = new ValueWriter(description, walker::countSteps);
    }

    /**
     * Encodes the message.
     *
     * @param mainType type applied from its first byte
     * @param choice case of this type, if it is a switch on a value
     * @param headerBits smallest size of the header: a shorter message could not be read
     * @return the size of the message in bytes
     */
    int encode(ResolvedType mainType, Optional<SwitchTable.Choice> choice, long headerBits) {
        try {
            if (choice.isPresent()) {
                walker.walk(mainType, choice.get().content());
            } else {
                walker.walk(mainType);
            }
            walker.finish();
            // The bits that complete the last byte are already 0 (FR-ENC-015).
            if (Math.ceilDiv(writer.position(), Byte.SIZE) * Byte.SIZE < headerBits) {
                throw CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT, "the content has " + writer.position()
                        + " bits, and a header has at least " + headerBits).build();
            }
        } catch (CodecFailure failure) {
            throw failure.locatedAt(walker.location(), known(currentKey == null ? walker.path() : currentKey),
                    writer.position());
        }
        reportUnusedKeys();
        return (int) Math.ceilDiv(writer.position(), Byte.SIZE);
    }

    /** Reports the keys that match no field of the message (FR-ENC-012). */
    private void reportUnusedKeys() {
        for (String key : values.keySet()) {
            if (!written.contains(key)) {
                diagnostics.accept(new Diagnostic(DiagnosticCode.UNUSED_KEY,
                        "the key '" + SafeText.of(key) + "' matches no field of the message", Optional.empty(),
                        Optional.of(key), OptionalLong.empty()));
            }
        }
    }

    /**
     * Writes a value outside a bitfield.
     *
     * @param type its type
     * @param order order of its bytes
     */
    @Override
    public void value(ResolvedType type, ByteOrder order) {
        Object value = open();
        if (type.isMadeOfBits()) {
            long start = writer.position();
            Encoded encoded = converter.bits(type, value);
            writer.write(encoded.bits(), type.bits(), order);
            report(encoded, start);
        } else {
            converter.writeBytes(type, value, writer);
        }
        currentKey = null;
    }

    /**
     * Writes 0 for what is not in the map (FR-ENC-015).
     *
     * @param bits number of bits, or 0 for those that remain in the current byte
     */
    @Override
    public void skip(int bits) {
        writer.skip(bits == 0 ? writer.bitsToNextByte() : bits);
    }

    /**
     * Starts a bitfield. It is written once its members are known.
     *
     * @param bits its size
     * @param order order of its bytes
     */
    @Override
    public void openBitfield(int bits, ByteOrder order) {
        unit = 0;
        usedBits = 0;
        unitBits = bits;
        unitOrder = order;
    }

    /**
     * Adds a member to the current bitfield.
     *
     * @param type its type
     */
    @Override
    public void member(ResolvedType type) {
        Encoded encoded = converter.bits(type, open());
        int size = type.bits();
        unit |= (encoded.bits() & -1L >>> Long.SIZE - size) << usedBits;
        usedBits += size;
        report(encoded, writer.position());
        currentKey = null;
    }

    /** Writes the current bitfield. */
    @Override
    public void closeBitfield() {
        writer.write(unit, unitBits, unitOrder);
    }

    /** Reports what the description asks to report. A reader will be told the same. */
    @Override
    public void reportedProblem() {
        report(DiagnosticCode.REPORTED_BY_DESCRIPTION, "the description reports a problem", walker.path(),
                writer.position());
    }

    /**
     * Starts a value.
     *
     * @return the value of the map, or {@code null} if it is missing
     */
    private Object open() {
        String key = walker.newKey(written);
        written.add(key);
        currentKey = key;
        return values.get(key);
    }

    /**
     * Reports what must be said about the current value.
     *
     * @param encoded the value
     * @param start offset of its first bit, or of the first bit of its bitfield
     */
    private void report(Encoded encoded, long start) {
        for (DiagnosticCode code : encoded.remarks()) {
            report(code, EXPLANATIONS.get(code), currentKey, start);
        }
    }

    /**
     * Emits a diagnostic at the current place.
     *
     * @param code its code
     * @param text its text, without any value of the map
     * @param key key of the field, empty if it has none
     * @param bitOffset offset of the bit concerned
     */
    private void report(DiagnosticCode code, String text, String key, long bitOffset) {
        walker.countCopy(key.length());
        Optional<SourceLocation> location = walker.location();
        diagnostics.accept(new Diagnostic(code, text, location, known(key), OptionalLong.of(bitOffset)));
    }

    /**
     * Leaves out the key of a content that has none.
     *
     * @param key a key, which may be empty
     * @return the key, or empty
     */
    private static Optional<String> known(String key) {
        return key.isEmpty() ? Optional.empty() : Optional.of(key);
    }
}
