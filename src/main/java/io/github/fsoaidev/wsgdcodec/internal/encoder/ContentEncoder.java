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
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ContentSizes;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ContentWalker;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldHandler;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldNames;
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
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

    /** Fields that give the total length. */
    private final Set<LengthFinder.Mark> marks;

    /** The lengths of the message. */
    private final LengthTable lengths;

    /** Finds the sizes from the content. */
    private final SizeFinder sizes;

    /** Place of the identifier, or {@code null}. */
    private Length.Place identifierPlace;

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
     * @param headerOrders commands of the header that change the byte order, as far as they are known
     * @param values values by key, never changed
     * @param chosen content chosen, or empty if the main type is not a switch
     * @param marks fields that give the total length
     * @param diagnostics receives the diagnostics
     */
    ContentEncoder(
            PreparedDescription description, ByteBuffer buffer, List<OrderChange> headerOrders,
            Map<String, Object> values,
            Optional<ContentChooser.Chosen> chosen, Set<LengthFinder.Mark> marks, Consumer<Diagnostic> diagnostics) {
        this.description = description;
        this.chosen = chosen;
        this.identifierKey = chosen.map(one -> one.identifier().content().key()).orElse(null);
        this.marks = marks;
        // Another view, which has its own position.
        this.buffer = buffer.slice();
        this.writer = BitWriter.of(buffer);
        this.values = values;
        this.diagnostics = diagnostics;
        this.walker = new ContentWalker(description, this, headerOrders);
        this.converter = new ValueWriter(description, walker::countSteps);
        this.lengths = new LengthTable(description, converter);
        this.sizes = new SizeFinder(description, values, converter, lengths, new SizeFinder.Position() {

            @Override
            public long bits() {
                return writer.position();
            }

            @Override
            public String path() {
                return walker.path();
            }

            @Override
            public Optional<SourceLocation> location() {
                return walker.location();
            }
        }, this::invalidSize);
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
            Optional<Expression> total = description.layout().totalLength();
            if (total.isPresent() && !measureMessage(total.get())) {
                return OptionalInt.empty();
            }
            lengths.write(writer, this::report);
            sizes.checkOpenContents(Math.ceilDiv(writer.position(), Byte.SIZE) * Byte.SIZE);
            int size = (int) Math.ceilDiv(writer.position(), Byte.SIZE);
            HeaderCheck check = new HeaderCheck(description, buffer.slice(0, size));
            headerOrders = check.read();
            if (!walker.isSameWith(headerOrders)) {
                return OptionalInt.empty();
            }
            if (chosen.isPresent()) {
                check.compare(main.selection().orElseThrow(), chosen.get());
            }
            if (total.isPresent() && !Objects.equals(check.totalLength(total.get()), (long) size)) {
                throw wrongTotal(total.get(), size);
            }
        } catch (CodecFailure failure) {
            Optional<Length.Place> place = failure.key().flatMap(key -> key.equals(ReservedKeys.IDENTIFIER)
                    ? Optional.ofNullable(identifierPlace) : lengths.place(key));
            if (place.isPresent()) {
                throw failure.locatedAt(place.get().location(), failure.key(), place.get().start());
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
     * Compares the size of the message with its total length, or completes a message whose length is constant.
     *
     * @param total the total length
     * @return false if a reader would apply other commands of the header than those given
     */
    private boolean measureMessage(Expression total) {
        writer.skip(writer.bitsToNextByte());
        long size = writer.position() / Byte.SIZE;
        if (FieldNames.in(total).isEmpty()) {
            complete(total, size);
            return true;
        }
        HeaderCheck header = new HeaderCheck(description, buffer.slice(0, (int) size), lengths::at);
        headerOrders = header.read();
        if (!walker.isSameWith(headerOrders)) {
            return false;
        }
        if (header.totalLength(total) instanceof Pending length) {
            lengths.measure(Measure.exactly(length, size));
        }
        // Otherwise a reader finds the length alone: it is compared once the message is written.
        return true;
    }

    /**
     * Creates the failure of a total length that does not match the message.
     *
     * @param total the total length
     * @param size size of the message in bytes
     * @return the failure, to be thrown
     */
    private CodecFailure wrongTotal(Expression total, long size) {
        return CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT,
                "the fields that give the total length do not match the content, which has " + size + " bytes")
                .location(total.location()).build();
    }

    /**
     * Completes a message whose length is constant.
     *
     * @param total the length
     * @param size size of the content in bytes
     */
    private void complete(Expression total, long size) {
        long stated = walker.calculate(total) instanceof Long number ? number : -1;
        if (stated < size) {
            throw CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT, "the content has " + size
                    + " bytes, and the total length of the message is always " + stated)
                    .location(total.location()).build();
        }
        if (stated > size) {
            long start = writer.position();
            try {
                writer.writeZeroBytes(stated - size);
            } catch (CodecFailure failure) {
                throw failure.locatedAt(Optional.of(total.location()), Optional.empty(), start);
            }
            diagnostics.accept(new Diagnostic(DiagnosticCode.REMAINING_BYTES,
                    "the content is shorter than the total length: bytes at 0 complete the message: "
                            + (stated - size), Optional.of(total.location()), Optional.empty(),
                    OptionalLong.of(start)));
        }
    }

    /**
     * Reports what must be said about a length.
     *
     * @param code code of the diagnostic
     * @param length the length
     */
    private void report(DiagnosticCode code, Length length) {
        diagnostics.accept(new Diagnostic(code, EXPLANATIONS.get(code), length.place().location(),
                known(length.key()), OptionalLong.of(length.place().start())));
    }

    /**
     * Tells whether a size can depend on the current field.
     *
     * @return true if it can
     */
    private boolean isLength() {
        Optional<SourceLocation> place = walker.location();
        if (place.isPresent() && description.lengthPlaces().contains(place.get())) {
            return true;
        }
        return !marks.isEmpty() && marks.contains(new LengthFinder.Mark(place, LengthFinder.nameOf(walker.path())));
    }

    /**
     * Finds the sizes of the message from its content.
     *
     * @return the finder
     */
    @Override
    public Optional<ContentSizes> contentSizes() {
        return Optional.of(sizes);
    }

    /** Reports a field that is skipped because of its size. A reader will be told the same (FR-DEC-028). */
    @Override
    public void invalidSize() {
        report(DiagnosticCode.INVALID_SIZE, "the size is negative or is not an integer: the field is skipped",
                walker.path(), writer.position());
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
            identifierPlace = new Length.Place(start, type.bits(), 0, order, walker.location());
            if (type.isMadeOfBits()) {
                Encoded encoded = identifierBits(type, value);
                writer.write(encoded.bits(), type.bits(), order);
                report(encoded, start);
                seen = seenIdentifier(type, value, encoded);
            } else {
                Object text = identifierText(type, value);
                converter.writeText(type, text, writer);
                seen = converter.seen(type, text, 0);
            }
        } else if (type.isMadeOfBits() && isLength()) {
            seen = lengths.add(key, type, new Length.Place(start, type.bits(), 0, order, walker.location()), value,
                    values.containsKey(key));
            writer.write(0, type.bits(), order);
        } else if (type.isMadeOfBits()) {
            Encoded encoded = converter.bits(type, value);
            writer.write(encoded.bits(), type.bits(), order);
            report(encoded, start);
            seen = converter.seen(type, value, encoded.bits());
        } else {
            converter.writeBytes(type, value, writer);
            seen = converter.seen(type, value, 0);
        }
        currentKey = null;
        return new Seen(key, seen, start);
    }

    /**
     * Gives the identifier as the content sees it.
     *
     * @param type type of its field
     * @param value value of the map for this field, or {@code null}
     * @param encoded its bits
     * @return the value, or the length if a size can depend on it
     */
    private Object seenIdentifier(ResolvedType type, Object value, Encoded encoded) {
        return isLength() ? lengths.addIdentifier(ReservedKeys.IDENTIFIER, type, identifierPlace,
                encoded.bits() & -1L >>> Long.SIZE - type.bits()) : converter.seen(type, value, encoded.bits());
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
            identifierPlace =
                    new Length.Place(writer.position(), unitBits, usedBits, unitOrder, walker.location());
            Encoded encoded = identifierBits(type, value);
            unit |= encoded.bits() << usedBits;
            report(encoded, writer.position());
            seen = seenIdentifier(type, value, encoded);
        } else if (isLength()) {
            seen = lengths.add(key, type,
                    new Length.Place(writer.position(), unitBits, usedBits, unitOrder, walker.location()), value,
                    values.containsKey(key));
        } else {
            Encoded encoded = converter.bits(type, value);
            unit |= (encoded.bits() & -1L >>> Long.SIZE - size) << usedBits;
            report(encoded, writer.position());
            seen = converter.seen(type, value, encoded.bits());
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
