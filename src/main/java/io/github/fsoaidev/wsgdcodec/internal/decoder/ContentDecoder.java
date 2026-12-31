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
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ContentWalker;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldHandler;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldValue;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.OrderChange;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Ranges;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Seen;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Selection;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.SwitchTable;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ValueReader;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.keys.ReservedKeys;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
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
            DiagnosticCode.UNTERMINATED_TEXT, "the message ends before the end mark of the text",
            DiagnosticCode.UNKNOWN_ENUM_VALUE, "the number is not a member of its enum",
            DiagnosticCode.UNUSUAL_BOOLEAN, "the boolean is neither 0 nor 1: it is taken as true");

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** Reads the message. */
    private final BitReader reader;

    /** Receives the values. */
    private final Map<String, Object> values;

    /** Receives the diagnostics. */
    private final Consumer<Diagnostic> diagnostics;

    /** Finds the fields. */
    private final ContentWalker walker;

    /** Reads the values outside the bitfields. */
    private final ValueReader fields;

    /** Keys of the variables: they are not fields. */
    private final Set<String> variables = new HashSet<>();

    /** Offset of the first bit of the current bitfield. */
    private long unitStart;

    /** Bits of the current bitfield that no member has taken yet. */
    private long unit;

    /**
     * Prepares the decoding of a message.
     *
     * @param description what the messages of the description share
     * @param buffer holds the message, from its position to its limit; never changed
     * @param headerOrders commands of the header that change the byte order, or empty to decode the header alone
     * @param values receives the values, in the order of the message
     * @param diagnostics receives the diagnostics
     */
    ContentDecoder(
            PreparedDescription description, ByteBuffer buffer, Optional<List<OrderChange>> headerOrders,
            Map<String, Object> values, Consumer<Diagnostic> diagnostics) {
        this.description = description;
        this.reader = BitReader.of(buffer);
        this.values = values;
        this.diagnostics = diagnostics;
        this.walker = headerOrders.map(orders -> new ContentWalker(description, this, orders))
                .orElseGet(() -> new ContentWalker(description, this));
        this.fields = new ValueReader(description, reader);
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
     * Commands of the header that change the byte order, once it is decoded (AMB-30).
     *
     * @return the commands
     */
    List<OrderChange> headerOrders() {
        return walker.headerOrders();
    }

    /**
     * Finds a value met so far, for a setting of the protocol file.
     *
     * @param reference the name
     * @return the value
     */
    Seen find(Expression.Reference reference) {
        return walker.find(reference);
    }

    /**
     * Calculates an expression for a setting of the protocol file, once the header is decoded.
     *
     * @param expression the expression
     * @return a {@code Long}, a {@code Double} or a {@code String}
     */
    Object calculate(Expression expression) {
        return walker.calculate(expression);
    }

    /**
     * Chooses the content of the message, once the header is decoded.
     *
     * @param selection the choice
     * @return the case, or empty if no case matches
     */
    Optional<SwitchTable.Choice> choose(Selection selection) {
        return selection.choose(walker.evaluator());
    }

    /**
     * Finds the field of the header that chooses the content, once the header is decoded (FR-MAP-009).
     *
     * @param selection the choice
     * @return its key in the header, or empty if the choice uses no field, or several
     */
    Optional<String> identifier(Selection selection) {
        Set<String> keys = new HashSet<>();
        try {
            for (Expression.Reference name : selection.fields()) {
                keys.add(walker.find(name).key());
            }
        } catch (CodecFailure _) {
            // A name without a value here, or a calculated one: this choice does not depend on one field alone.
            return Optional.empty();
        }
        return keys.size() == 1 ? keys.stream().filter(key -> !variables.contains(key)).findFirst() : Optional.empty();
    }

    /**
     * Puts the message identifier in the map, before any field (FR-MAP-009).
     *
     * @param value its value, or {@code null} for the no-statement value
     */
    void giveIdentifier(Object value) {
        process(() -> walker.countEntry(ReservedKeys.IDENTIFIER));
        values.put(ReservedKeys.IDENTIFIER, value);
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
                noMatchingCase();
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
            throw failure.locatedAt(
                    failure.location().or(walker::location), known(walker.path()), reader.position());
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
     * @return the value
     */
    @Override
    public Seen value(ResolvedType type, ByteOrder order) {
        long start = reader.position();
        return store(type, fields.read(type, order), start);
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
     * @return the value
     */
    @Override
    public Seen member(ResolvedType type) {
        int size = type.bits();
        long bits = unit & (1L << size) - 1;
        unit >>>= size;
        return store(type, description.value(type, bits), unitStart);
    }

    /**
     * Puts a variable in the map.
     *
     * @param type its type
     * @param value its value
     * @return its key and its place
     */
    @Override
    public Seen variable(ResolvedType type, FieldValue value) {
        Seen seen = store(type, value, reader.position());
        variables.add(seen.key());
        return seen;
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
     * Tells how much is read.
     *
     * @return the number of bits
     */
    @Override
    public long position() {
        return reader.position();
    }

    /**
     * Tells that sizes can come from the message.
     *
     * @return true
     */
    @Override
    public boolean readsSizes() {
        return true;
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

    /** Reports a field that is skipped because of its size (FR-DEC-028). */
    @Override
    public void invalidSize() {
        report(DiagnosticCode.INVALID_SIZE, "the size is negative or is not an integer: the field is skipped",
                walker.path(), reader.position());
    }

    /** Reports a loop whose last iteration went past its size (AMB-50). */
    @Override
    public void loopSizeExceeded() {
        report(DiagnosticCode.LOOP_SIZE_EXCEEDED, "the last iteration goes past the size of the loop",
                walker.path(), reader.position());
    }

    /** Reports a loop whose size is negative (AMB-50). */
    @Override
    public void negativeLoopSize() {
        report(DiagnosticCode.LOOP_SIZE_EXCEEDED, "the size of the loop is negative: the loop is skipped",
                walker.path(), reader.position());
    }

    /** Reports a switch that has no case for its value (AMB-15). */
    @Override
    public void noMatchingCase() {
        report(DiagnosticCode.NO_MATCHING_CASE, "no case of the switch matches, and there is no default",
                walker.path(), reader.position());
    }

    /**
     * Puts a value in the map, and reports what must be said about it: if it is a number, that it is outside its
     * ranges (FR-DEC-009).
     *
     * @param type its type
     * @param value the value
     * @param start offset of its first bit, or of the first bit of its bitfield
     * @return the value, as the expressions see it
     */
    private Seen store(ResolvedType type, FieldValue value, long start) {
        String key = walker.newKey(values.keySet());
        values.put(key, value.content().value());
        reportRemarks(value.content(), key, start);
        List<Specifications.Bound> bounds = type.specifications().bounds();
        if (!bounds.isEmpty() && value.content().value() != null
                && Ranges.exclude((Number) value.inExpressions(), bounds, walker::countSteps)) {
            report(DiagnosticCode.VALUE_OUT_OF_RANGE, "the value is outside its bounds: " + Ranges.show(bounds), key,
                    start);
        }
        return new Seen(key, value.seen(), start);
    }

    /**
     * Reports what must be said about a value.
     *
     * @param value the value
     * @param key its key
     * @param start offset of its first bit
     */
    private void reportRemarks(Converted value, String key, long start) {
        for (DiagnosticCode code : value.remarks()) {
            report(code, EXPLANATIONS.get(code), key, start);
        }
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
