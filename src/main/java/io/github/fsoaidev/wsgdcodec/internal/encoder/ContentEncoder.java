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
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldValue;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.OrderChange;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Pending;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription.MainType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Seen;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.failure.SafeText;
import io.github.fsoaidev.wsgdcodec.internal.keys.ReservedKeys;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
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
            DiagnosticCode.LENGTH_REPLACED,
            "this value does not match the size of the content: the right one is written instead",
            DiagnosticCode.UNKNOWN_ENUM_VALUE, "the number is not a member of its enum");

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** Receives the message, from its position. */
    private final ByteBuffer buffer;

    /** Writes the message. */
    private final BitWriter writer;

    /** Values of the application. */
    private final Map<String, Object> values;

    /** Receives the diagnostics. */
    private final Consumer<Diagnostic> diagnostics;

    /** Finds the fields. */
    private final ContentWalker walker;

    /** Commands of the header that change the byte order, once the message is written. */
    private List<OrderChange> headerOrders;

    /** Converts the values. */
    private final ValueWriter converter;

    /** Content chosen, with its identifier, if the main type is a switch. */
    private final Optional<ContentChooser.Chosen> chosen;

    /** Key of the field that holds the identifier, or {@code null}. */
    private final String identifierKey;

    /** How the content gives the total length, if there is one. */
    private final Optional<LengthPlan> plan;

    /** Keys of the fields that give it. */
    private final Set<String> lengthKeys = new HashSet<>();

    /** Places of these fields, by key. They are 0 until the size is known. Also the place of the identifier. */
    private final Map<String, Reserved> reserved = new HashMap<>();

    /** Bits of the lengths on which the content depends, by key: those of the map, to be checked in the end. */
    private final Map<String, Long> supposed = new HashMap<>();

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
     * Place of a field to complete.
     *
     * @param start offset of its first bit, or of the first bit of its bitfield
     * @param size size of the field, or of its bitfield
     * @param shift number of bits of the bitfield that are lower than the field
     * @param order order of the bytes
     * @param location place in the description
     */
    private record Reserved(long start, int size, int shift, ByteOrder order, Optional<SourceLocation> location) {
    }

    /**
     * Prepares the encoding of a message.
     *
     * @param description what the messages of the description share
     * @param buffer receives the message, from its position to its limit
     * @param headerOrders commands of the header that change the byte order, as far as they are known
     * @param values values by key, never changed
     * @param chosen content chosen, or empty if the main type is not a switch
     * @param plan how the content gives the total length, or empty if the description states none
     * @param diagnostics receives the diagnostics
     */
    ContentEncoder(
            PreparedDescription description, ByteBuffer buffer, List<OrderChange> headerOrders,
            Map<String, Object> values,
            Optional<ContentChooser.Chosen> chosen, Optional<LengthPlan> plan, Consumer<Diagnostic> diagnostics) {
        this.description = description;
        this.chosen = chosen;
        this.identifierKey = chosen.map(one -> one.identifier().content().key()).orElse(null);
        this.plan = plan;
        plan.ifPresent(one -> one.fields().forEach(field -> lengthKeys.add(field.content().key())));
        // Another view, which has its own position.
        this.buffer = buffer.slice();
        this.writer = BitWriter.of(buffer);
        this.values = values;
        this.diagnostics = diagnostics;
        this.walker = new ContentWalker(description, this, headerOrders);
        this.converter = new ValueWriter(description, walker::countSteps);
    }

    /**
     * Encodes the message.
     *
     * @param main type applied from its first byte
     * @param headerBits smallest size of the header: a shorter message could not be read
     * @return the size of the message in bytes, or empty if a reader would apply other commands of the header than
     *     those given: see {@link #headerOrders()}
     */
    OptionalInt encode(MainType main, long headerBits) {
        try {
            if (chosen.isPresent()) {
                walker.walk(main.type(), chosen.get().choice().content());
            } else {
                walker.walk(main.type());
            }
            walker.finish();
            // The bits that complete the last byte are already 0 (FR-ENC-015).
            if (Math.ceilDiv(writer.position(), Byte.SIZE) * Byte.SIZE < headerBits) {
                throw CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT, "the content has " + writer.position()
                        + " bits, and a header has at least " + headerBits).build();
            }
            if (plan.isPresent()) {
                writeLength(plan.get());
            }
            int size = (int) Math.ceilDiv(writer.position(), Byte.SIZE);
            HeaderCheck check = new HeaderCheck(description, buffer.slice(0, size));
            headerOrders = check.read();
            if (!walker.isSameWith(headerOrders)) {
                return OptionalInt.empty();
            }
            if (chosen.isPresent()) {
                check.compare(main.selection().orElseThrow(), chosen.get());
            }
        } catch (CodecFailure failure) {
            if (failure.key().isPresent() && reserved.containsKey(failure.key().get())) {
                Reserved place = reserved.get(failure.key().get());
                throw failure.locatedAt(place.location(), failure.key(), place.start());
            }
            throw failure.locatedAt(failure.location().or(walker::location),
                    failure.key().or(() -> known(currentKey == null ? walker.path() : currentKey)),
                    writer.position());
        }
        reportUnusedKeys();
        return OptionalInt.of((int) Math.ceilDiv(writer.position(), Byte.SIZE));
    }

    /**
     * Commands of the header that change the byte order, as a reader of this message finds them (AMB-30).
     *
     * @return the commands, once the message is written
     */
    List<OrderChange> headerOrders() {
        return headerOrders;
    }

    /**
     * Writes the fields that give the total length, or completes a message whose length is constant.
     *
     * @param length how the content gives it
     */
    private void writeLength(LengthPlan length) {
        writer.skip(writer.bitsToNextByte());
        long size = writer.position() / Byte.SIZE;
        if (length.fields().isEmpty()) {
            complete(length, size);
            return;
        }
        LengthSolver.Solution solution = new LengthSolver(description, converter, length, values,
                chosen.map(one -> one.identifier().contentBits())).solve(size);
        for (int rank = 0; rank < length.fields().size(); rank++) {
            FieldPlace.Field field = length.fields().get(rank).content();
            if (length.fields().get(rank).isIdentifier()) {
                // Written already.
                continue;
            }
            Reserved place = reserved.get(field.key());
            long bits = solution.bits().get(rank) & -1L >>> Long.SIZE - field.type().bits();
            if (supposed.getOrDefault(field.key(), bits) != bits) {
                throw CodecFailure.because(ErrorCode.BRANCH_CHANGED_BY_LENGTH, "the content depends on this length, and"
                        + " with the value of the map its size does not match").key(field.key()).build();
            }
            writer.fill(place.start(), bits << place.shift(), place.size(), place.order());
            if (solution.replaced().equals(OptionalInt.of(rank))) {
                report(DiagnosticCode.LENGTH_REPLACED, field.key(), place);
            }
            if (field.type().isEnum() && !description.value(field.type(), bits).content().remarks().isEmpty()) {
                report(DiagnosticCode.UNKNOWN_ENUM_VALUE, field.key(), place);
            }
        }
    }

    /**
     * Completes a message whose length is constant.
     *
     * @param length the length
     * @param size size of the content in bytes
     */
    private void complete(LengthPlan length, long size) {
        long stated;
        try {
            stated = length.sum().calculate(_ -> 0);
        } catch (ArithmeticException _) {
            stated = -1;
        }
        if (stated < size) {
            throw CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT, "the content has " + size
                    + " bytes, and the total length of the message is always " + stated)
                    .location(length.expression().location()).build();
        }
        if (stated > size) {
            long start = writer.position();
            try {
                writer.writeZeroBytes(stated - size);
            } catch (CodecFailure failure) {
                throw failure.locatedAt(Optional.of(length.expression().location()), Optional.empty(), start);
            }
            diagnostics.accept(new Diagnostic(DiagnosticCode.REMAINING_BYTES,
                    "the content is shorter than the total length: bytes at 0 complete the message: "
                            + (stated - size), Optional.of(length.expression().location()), Optional.empty(),
                    OptionalLong.of(start)));
        }
    }

    /**
     * Reports what must be said about a field that gives the total length.
     *
     * @param code code of the diagnostic
     * @param key key of the field
     * @param place its place
     */
    private void report(DiagnosticCode code, String key, Reserved place) {
        diagnostics.accept(new Diagnostic(code, EXPLANATIONS.get(code), place.location(), known(key),
                OptionalLong.of(place.start())));
    }

    /** Reports the keys that match no field of the message (FR-ENC-012). */
    private void reportUnusedKeys() {
        for (String key : values.keySet()) {
            if (!written.contains(key) && !(chosen.isPresent() && key.equals(ReservedKeys.IDENTIFIER))) {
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
     * @return the value that a reader will see
     */
    @Override
    public Seen value(ResolvedType type, ByteOrder order) {
        Object value = open();
        String key = currentKey;
        long start = writer.position();
        Object seen;
        if (key.equals(identifierKey)) {
            noteIdentifier(new Reserved(start, type.bits(), 0, order, walker.location()));
            if (type.isMadeOfBits()) {
                Encoded encoded = identifierBits(type, value);
                writer.write(encoded.bits(), type.bits(), order);
                report(encoded, start);
                seen = converter.seen(type, value, encoded.bits());
            } else {
                Object text = identifierText(type, value);
                converter.writeText(type, text, writer);
                seen = converter.seen(type, text, 0);
            }
        } else if (lengthKeys.contains(key)) {
            reserved.put(key, new Reserved(start, type.bits(), 0, order, walker.location()));
            writer.write(0, type.bits(), order);
            seen = new SupposedLength(key, type);
        } else if (type.isMadeOfBits()) {
            Encoded encoded = converter.bits(type, value);
            writer.write(encoded.bits(), type.bits(), order);
            report(encoded, start);
            seen = seen(type, value, encoded);
        } else {
            converter.writeBytes(type, value, writer);
            seen = converter.seen(type, value, 0);
        }
        currentKey = null;
        return new Seen(key, seen, start);
    }

    /**
     * Notes the place of the identifier, for the failures that concern it.
     *
     * @param place its place
     */
    private void noteIdentifier(Reserved place) {
        reserved.put(ReservedKeys.IDENTIFIER, place);
    }

    /**
     * Gives the bits of the identifier (ADR 0032). The key {@code @id} gives them, and never the key of the field.
     *
     * @param type type of its field
     * @param value value of the map for this field, or {@code null}
     * @return the bits, with what must be said about them
     */
    private Encoded identifierBits(ResolvedType type, Object value) {
        long bits = chosen.orElseThrow().identifier().contentBits();
        if (value != null) {
            // A decoded value does not always tell all its bits: any number but 0 is a true boolean.
            refuseOther((converter.bits(type, value).bits() & -1L >>> Long.SIZE - type.bits()) == bits
                    || value.equals(description.value(type, bits).content().value()));
        } else if (converter.isOutOfRange(type, bits)) {
            throw CodecFailure.because(ErrorCode.VALUE_OUT_OF_RANGE,
                            "the field that holds the message identifier in this message does not accept it")
                    .key(ReservedKeys.IDENTIFIER).build();
        }
        boolean isUnknown = type.isEnum() && !description.value(type, bits).content().remarks().isEmpty();
        return new Encoded(bits, isUnknown ? List.of(DiagnosticCode.UNKNOWN_ENUM_VALUE) : List.of());
    }

    /**
     * Gives the text of the identifier.
     *
     * @param type type of its field
     * @param value value of the map for this field, or {@code null}
     * @return the text
     */
    private Object identifierText(ResolvedType type, Object value) {
        Object text = chosen.orElseThrow().identifier().value();
        if (value != null) {
            refuseOther(Arrays.equals(converter.providedBytes(type, value), converter.bytes(type, text)));
        }
        return text;
    }

    /**
     * Refuses another identifier under the key of the field: the map would name two messages.
     *
     * @param isSame true if both are the same
     */
    private static void refuseOther(boolean isSame) {
        if (!isSame) {
            throw CodecFailure.because(ErrorCode.IDENTIFIER_REQUIRED,
                    "this field holds the message identifier, and the key '@id' gives another one").build();
        }
    }

    /**
     * Gives the value that a reader will see.
     *
     * @param type its type, made of bits
     * @param value the value of the map, or {@code null} if it is missing
     * @param encoded what is written
     * @return the value
     */
    private Object seen(ResolvedType type, Object value, Encoded encoded) {
        Object seen = converter.seen(type, value, encoded.bits());
        return value == null ? new DefaultValue(currentKey, seen) : seen;
    }

    /**
     * Value written for one that the map does not give. A condition can use it, but not the size of a loop (ADR 0030).
     *
     * @param key key of the field
     * @param suppose the value
     */
    private record DefaultValue(String key, Object suppose) implements Pending {

        /** Has no effect: the value is written, so it is right. */
        @Override
        public void rely() {
            // Nothing to check in the end.
        }

        /** Fails: only the caller knows the size. */
        @Override
        public void relyForSize() {
            throw CodecFailure.because(ErrorCode.LENGTH_REQUIRED,
                    "the size of a loop depends on this value, and the map does not give it").key(key).build();
        }

        /**
         * Tells that this value replaces a missing one.
         *
         * @return true
         */
        @Override
        public boolean isDefault() {
            return true;
        }
    }

    /**
     * Total length, or a part of it, before the size of the content is known (ADR 0030).
     */
    private final class SupposedLength implements Pending {

        /** Key of the field. */
        private final String key;

        /** Its type. */
        private final ResolvedType type;

        /**
         * Notes a field.
         *
         * @param key its key
         * @param type its type
         */
        SupposedLength(String key, ResolvedType type) {
            this.key = key;
            this.type = type;
        }

        /**
         * Gives the value of the map.
         *
         * @return the value, as a reader would see it
         */
        @Override
        public Object suppose() {
            return converter.seen(type, null, bits());
        }

        /** Notes that this value must be right. */
        @Override
        public void rely() {
            supposed.put(key, bits());
        }

        /**
         * Gives the bits of the value of the map.
         *
         * @return the bits
         */
        private long bits() {
            Object value = values.get(key);
            if (value == null) {
                throw CodecFailure.because(ErrorCode.LENGTH_REQUIRED,
                        "the content depends on this length, and the map does not give it").key(key).build();
            }
            try {
                return converter.bits(type, value).bits() & -1L >>> Long.SIZE - type.bits();
            } catch (CodecFailure failure) {
                throw CodecFailure.because(failure.code(), failure.getMessage()).key(key).build();
            }
        }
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
     * @return the value that a reader will see
     */
    @Override
    public Seen member(ResolvedType type) {
        Object value = open();
        String key = currentKey;
        int size = type.bits();
        Object seen;
        if (key.equals(identifierKey)) {
            noteIdentifier(new Reserved(writer.position(), unitBits, usedBits, unitOrder, walker.location()));
            Encoded encoded = identifierBits(type, value);
            unit |= encoded.bits() << usedBits;
            report(encoded, writer.position());
            seen = converter.seen(type, value, encoded.bits());
        } else if (lengthKeys.contains(key)) {
            reserved.put(key, new Reserved(writer.position(), unitBits, usedBits, unitOrder, walker.location()));
            seen = new SupposedLength(key, type);
        } else {
            Encoded encoded = converter.bits(type, value);
            unit |= (encoded.bits() & -1L >>> Long.SIZE - size) << usedBits;
            report(encoded, writer.position());
            seen = seen(type, value, encoded);
        }
        usedBits += size;
        currentKey = null;
        return new Seen(key, seen, writer.position());
    }

    /**
     * Gives its key to a variable. It is calculated again: the value of the map has no effect (FR-ENC-013).
     *
     * @param type its type
     * @param value its value
     * @return its key and its place
     */
    @Override
    public Seen variable(ResolvedType type, FieldValue value) {
        open();
        String key = currentKey;
        currentKey = null;
        return new Seen(key, null, writer.position());
    }

    /** Reports a switch that has no case for its value. A reader will be told the same (AMB-15). */
    @Override
    public void noMatchingCase() {
        report(DiagnosticCode.NO_MATCHING_CASE, "no case of the switch matches, and there is no default",
                walker.path(), writer.position());
    }

    /**
     * Tells how much is written.
     *
     * @return the number of bits
     */
    @Override
    public long position() {
        return writer.position();
    }

    /** Refuses a content that does not end with the size of its loop (FR-ENC-023). */
    @Override
    public void loopSizeExceeded() {
        throw CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT,
                "the last iteration goes past the size of the loop").build();
    }

    /** Reports a loop whose size is negative. A reader will be told the same (AMB-50). */
    @Override
    public void negativeLoopSize() {
        report(DiagnosticCode.LOOP_SIZE_EXCEEDED, "the size of the loop is negative: the loop is skipped",
                walker.path(), writer.position());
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
