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
package io.github.fsoaidev.wsgdcodec.internal.decoder;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.internal.bits.BitReader;
import io.github.fsoaidev.wsgdcodec.internal.converter.Converted;
import io.github.fsoaidev.wsgdcodec.internal.converter.TextConverter;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ContentWalker;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldHandler;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldValue;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PlainValues;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Ranges;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.SwitchTable;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ValueObserver;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Consumer;

/**
 * Decodes the content of one message. Used once, by one thread.
 *
 * <p>The place in the description, the key and the position are always those of the content being read. A failure
 * takes them where it is caught, so the code that detects it does not have to know them (FR-DEC-020).
 */
final class ContentDecoder implements FieldHandler {

    /** Explanation of the remarks made on a value. */
    private static final Map<DiagnosticCode, String> EXPLANATIONS = Map.of(
            DiagnosticCode.DISCARDED_BITS, "bits that are not 0 are discarded",
            DiagnosticCode.MALFORMED_TEXT, "some bytes do not suit the charset: they are replaced",
            DiagnosticCode.UNKNOWN_ENUM_VALUE, "the number is not a member of its enum",
            DiagnosticCode.UNUSUAL_BOOLEAN, "the boolean is neither 0 nor 1: it is taken as true");

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** Reads the message. */
    private final BitReader reader;

    /** Receives the values. */
    private final Map<String, Object> values;

    /** Receives the values as the expressions see them. */
    private final ValueObserver observer;

    /** Receives the diagnostics. */
    private final Consumer<Diagnostic> diagnostics;

    /** Finds the fields. */
    private final ContentWalker walker;

    /** Offset of the first bit of the current bitfield. */
    private long unitStart;

    /** Bits of the current bitfield that no member has taken yet. */
    private long unit;

    /**
     * Prepares the decoding of a message.
     *
     * @param description what the messages of the description share
     * @param buffer holds the message, from its position to its limit; never changed
     * @param values receives the values, in the order of the message
     * @param observer receives them as the expressions see them
     * @param diagnostics receives the diagnostics
     */
    ContentDecoder(
            PreparedDescription description, ByteBuffer buffer, Map<String, Object> values, ValueObserver observer,
            Consumer<Diagnostic> diagnostics) {
        this.description = description;
        this.reader = BitReader.of(buffer);
        this.values = values;
        this.observer = observer;
        this.diagnostics = diagnostics;
        this.walker = new ContentWalker(description, this);
    }

    /**
     * Decodes the header alone.
     *
     * @param type its type
     * @return its size in bits
     */
    long decodeHeader(ResolvedType type) {
        process(() -> walker.walk(type));
        return reader.position();
    }

    /**
     * Decodes the message.
     *
     * @param mainType type applied from its first byte
     */
    void decode(ResolvedType mainType) {
        process(() -> {
            walker.walk(mainType);
            checkEnd();
        });
    }

    /**
     * Decodes the message with the content that a switch has chosen (FR-DEC-013).
     *
     * @param mainType the switch
     * @param choice the case, or empty if no case matches: nothing is read then (AMB-15)
     */
    void decode(ResolvedType mainType, Optional<SwitchTable.Choice> choice) {
        process(() -> {
            if (choice.isPresent()) {
                walker.walk(mainType, choice.get().content());
            } else {
                walker.start(mainType);
                report(DiagnosticCode.NO_MATCHING_CASE, "no case of the switch matches, and there is no default",
                        "", 0);
            }
            checkEnd();
        });
    }

    /**
     * Runs a decoding, and completes its failure.
     *
     * @param work the decoding
     */
    private void process(Runnable work) {
        try {
            work.run();
        } catch (CodecFailure failure) {
            throw failure.locatedAt(walker.location(), known(walker.path()), reader.position());
        }
    }

    /**
     * Checks what follows the content (FR-DEC-021).
     */
    private void checkEnd() {
        walker.finish();
        skip(0);
        long remaining = reader.remaining() / Byte.SIZE;
        if (remaining > 0) {
            report(DiagnosticCode.REMAINING_BYTES, "bytes remain after the content of the message: " + remaining,
                    walker.path(), reader.position());
        }
    }

    /**
     * Reads a value outside a bitfield (FR-DEC-002).
     *
     * @param type its type
     * @param order order of its bytes
     */
    @Override
    public void value(ResolvedType type, ByteOrder order) {
        long start = reader.position();
        if (type.isMadeOfBits()) {
            storeBits(type, reader.read(type.bits(), order), start);
            return;
        }
        BasicType.Kind kind = type.basic().orElseThrow().kind();
        Converted value;
        if (kind == BasicType.Kind.CHARACTER) {
            value = description.texts().text(reader.readBytes(1));
        } else if (kind == BasicType.Kind.TEXT) {
            value = text(type);
        } else {
            value = new Converted(reader.readBytes(PlainValues.size(type.argument().orElseThrow())), List.of());
        }
        store(value, value.value(), start);
    }

    /**
     * Skips bits, and reports them if they are not all 0 (FR-DEC-023).
     *
     * @param bits their number, or 0 for those that remain in the current byte
     */
    @Override
    public void skip(int bits) {
        long start = reader.position();
        if (!reader.skip(bits == 0 ? reader.bitsToNextByte() : bits)) {
            discarded(start);
        }
    }

    /**
     * Reads a bitfield: one unit, then its members from the lowest bits up (FR-DEC-011).
     *
     * @param bits its size
     * @param order order of its bytes
     */
    @Override
    public void openBitfield(int bits, ByteOrder order) {
        unitStart = reader.position();
        unit = reader.read(bits, order);
    }

    /**
     * Reads a member of the current bitfield.
     *
     * @param type its type
     */
    @Override
    public void member(ResolvedType type) {
        int size = type.bits();
        long bits = unit & (1L << size) - 1;
        unit >>>= size;
        storeBits(type, bits, unitStart);
    }

    /** Reports the bits of the current bitfield that have no member. */
    @Override
    public void closeBitfield() {
        if (unit != 0) {
            discarded(unitStart);
        }
    }

    /** Reports what the description asks to report. */
    @Override
    public void reportedProblem() {
        report(DiagnosticCode.REPORTED_BY_DESCRIPTION, "the description reports a problem", walker.path(),
                reader.position());
    }

    /**
     * Reads a text (F-07 to F-09).
     *
     * @param type its type
     * @return the text
     */
    private Converted text(ResolvedType type) {
        boolean endsAtLine = type.endsAtLine();
        if (type.argument().isPresent()) {
            return description.texts().fixedSizeText(
                    reader.readBytes(PlainValues.size(type.argument().get())), endsAtLine);
        }
        byte[] bytes = reader.readBytes(reader.countBytesBefore(0, endsAtLine ? '\n' : 0));
        boolean endsWithLine = !reader.skip(Byte.SIZE);
        return description.texts().text(endsWithLine ? TextConverter.withoutCarriageReturn(bytes) : bytes);
    }

    /**
     * Stores a value made of bits, and reports it if it is outside its ranges (FR-DEC-009).
     *
     * @param type its type
     * @param bits its bits, as an unsigned number
     * @param start offset of its first bit, or of the first bit of its bitfield
     */
    private void storeBits(ResolvedType type, long bits, long start) {
        FieldValue value = description.value(type, bits);
        String key = store(value.content(), value.inExpressions(), start);
        List<Specifications.Range> ranges = type.specifications().ranges();
        if (value.content().value() != null && type.basic().filter(BasicType::isNumber).isPresent()
                && Ranges.exclude(value.inExpressions(), ranges, walker::countSteps)) {
            report(DiagnosticCode.VALUE_OUT_OF_RANGE, "the value is outside " + Ranges.show(ranges), key, start);
        }
    }

    /**
     * Puts a value in the map, and reports what must be said about it.
     *
     * @param value the value
     * @param inExpressions the value that the expressions see
     * @param start offset of its first bit
     * @return its key
     */
    private String store(Converted value, Object inExpressions, long start) {
        String key = walker.newKey(values.keySet());
        values.put(key, value.value());
        observer.accept(key, inExpressions, start);
        for (DiagnosticCode code : value.remarks()) {
            report(code, EXPLANATIONS.get(code), key, start);
        }
        return key;
    }

    /**
     * Reports bits that are not in the map.
     *
     * @param start offset of the first one
     */
    private void discarded(long start) {
        report(DiagnosticCode.DISCARDED_BITS, EXPLANATIONS.get(DiagnosticCode.DISCARDED_BITS), walker.path(), start);
    }

    /**
     * Emits a diagnostic at the current place.
     *
     * @param code its code
     * @param text its text, without any content of the message
     * @param key key of the field, empty if it has none
     * @param bitOffset offset of the bit concerned
     */
    private void report(DiagnosticCode code, String text, String key, long bitOffset) {
        walker.countCopy(key.length());
        diagnostics.accept(new Diagnostic(code, text, walker.location(), known(key), OptionalLong.of(bitOffset)));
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
