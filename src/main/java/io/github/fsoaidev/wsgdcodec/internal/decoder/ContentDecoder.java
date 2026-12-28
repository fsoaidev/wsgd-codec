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

import io.github.fsoaidev.wsgdcodec.Diagnostic;
import io.github.fsoaidev.wsgdcodec.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.ErrorCode;
import io.github.fsoaidev.wsgdcodec.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.bits.BitReader;
import io.github.fsoaidev.wsgdcodec.internal.converter.Converted;
import io.github.fsoaidev.wsgdcodec.internal.converter.NumberConverter;
import io.github.fsoaidev.wsgdcodec.internal.converter.TextConverter;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.keys.KeyBuilder;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.ByteOrder;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.nio.ByteBuffer;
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
final class ContentDecoder {

    /** Explanation of the remarks made on a value. */
    private static final Map<DiagnosticCode, String> EXPLANATIONS = Map.of(
            DiagnosticCode.DISCARDED_BITS, "bits that are not 0 are discarded",
            DiagnosticCode.MALFORMED_TEXT, "some bytes do not suit the charset: they are replaced",
            DiagnosticCode.UNKNOWN_ENUM_VALUE, "the number is not a member of its enum",
            DiagnosticCode.UNUSUAL_BOOLEAN, "the boolean is neither 0 nor 1: it is taken as true");

    /** Basic type of the texts that also end with the line. */
    private static final String LINE_TYPE = "string_nl";

    /** What the messages of the description share. */
    private final MessageDecoder.Shared shared;

    /** Reads the message. */
    private final BitReader reader;

    /** Receives the values. */
    private final Map<String, Object> values;

    /** Receives the diagnostics. */
    private final Consumer<Diagnostic> diagnostics;

    /** Counts the work. */
    private final LimitGuard limits;

    /** Gives the keys. */
    private final KeyBuilder keys = new KeyBuilder();

    /** Byte order in effect at this point of the message (AMB-30). */
    private ByteOrder order;

    /** Place of the statement being processed. */
    private Optional<SourceLocation> location = Optional.empty();

    /**
     * Prepares the decoding of a message.
     *
     * @param shared what the messages of the description share
     * @param buffer holds the message, from its position to its limit; never changed
     * @param values receives the values, in the order of the message
     * @param diagnostics receives the diagnostics
     */
    ContentDecoder(
            MessageDecoder.Shared shared, ByteBuffer buffer, Map<String, Object> values,
            Consumer<Diagnostic> diagnostics) {
        this.shared = shared;
        this.reader = BitReader.of(buffer);
        this.values = values;
        this.diagnostics = diagnostics;
        this.limits = new LimitGuard(shared.options());
        this.order = shared.firstOrder();
    }

    /**
     * Decodes the message.
     *
     * @param mainType type applied from its first byte
     */
    void decode(ResolvedType mainType) {
        try {
            location = mainType.definition().map(TypeDefinition::location);
            element(mainType);
            checkEnd();
        } catch (CodecFailure failure) {
            throw failure.locatedAt(location, currentKey(), reader.position());
        }
    }

    /**
     * Checks what follows the content. Without a stated length, the message ends at the limit of the buffer
     * (FR-DEC-006, FR-DEC-021).
     */
    private void checkEnd() {
        location = Optional.empty();
        skip(reader.bitsToNextByte());
        long remaining = reader.remaining() / Byte.SIZE;
        if (remaining > 0) {
            report(DiagnosticCode.REMAINING_BYTES, remaining + " bytes remain after the content of the message",
                    keys.path(), reader.position());
        }
    }

    /**
     * Processes the content of a structure.
     *
     * @param body the content
     */
    private void statements(List<Statement> body) {
        for (Statement statement : body) {
            begin(statement);
            switch (statement) {
                case Statement.Field field -> field(field);
                case Statement.ByteOrderChange change -> order = change.order();
                case Statement.ReportedProblem _ -> report(DiagnosticCode.REPORTED_BY_DESCRIPTION,
                        "the description reports a problem", keys.path(), reader.position());
                default -> throw unsupported("this command");
            }
        }
    }

    /**
     * Notes that a statement starts.
     *
     * @param statement the statement
     */
    private void begin(Statement statement) {
        location = Optional.of(statement.location());
        limits.countStep(0);
    }

    /**
     * Reads a field.
     *
     * @param field the field
     */
    private void field(Statement.Field field) {
        ResolvedType type = shared.types().resolve(field.type(), field.location());
        if (field.name().isEmpty()) {
            elements(type, field.type().dimensions(), 0);
            return;
        }
        int mark = enter(field.name().get());
        elements(type, field.type().dimensions(), 0);
        keys.leave(mark);
    }

    /**
     * Goes to a named field.
     *
     * @param name its name
     * @return the mark of the current place
     */
    private int enter(String name) {
        // The name is copied each time that the field is met, so a very long one is work too.
        limits.countStep(name.length());
        return keys.enterField(name);
    }

    /**
     * Reads the elements of an array, or a single value (FR-DEC-012).
     *
     * @param type type of each element
     * @param dimensions dimensions of the array, none for a single value
     * @param depth number of dimensions already entered
     */
    private void elements(ResolvedType type, List<Extent> dimensions, int depth) {
        if (depth == dimensions.size()) {
            element(type);
            return;
        }
        long count = plainSize(dimensions.get(depth));
        limits.countIterations(count);
        // A type can have any number of dimensions: they use the stack, as structures do.
        limits.enterStructure();
        for (long index = 0; index < count; index++) {
            int mark = keys.enterElement(index);
            elements(type, dimensions, depth + 1);
            keys.leave(mark);
        }
        limits.leaveStructure();
    }

    /**
     * Reads one value, or one structure. An order given to the field applies to all of it, and to nothing else.
     *
     * @param type its type
     */
    private void element(ResolvedType type) {
        Specifications specifications = type.specifications();
        if (specifications.quantum().isPresent() || specifications.offset().isPresent()
                || specifications.integerExpression().isPresent() || specifications.floatExpression().isPresent()
                || !specifications.ranges().isEmpty()) {
            throw unsupported("a transformation or a range");
        }
        if (specifications.decoder().isPresent()) {
            throw unsupported("a decoder");
        }
        ByteOrder outside = order;
        order = specifications.byteOrder().orElse(order);
        if (type.basic().isPresent()) {
            basic(type, type.basic().get());
        } else {
            defined(type, type.definition().orElseThrow());
        }
        if (specifications.byteOrder().isPresent()) {
            order = outside;
        }
    }

    /**
     * Reads a value whose type is defined by the description.
     *
     * @param type its type
     * @param definition definition of the type
     */
    private void defined(ResolvedType type, TypeDefinition definition) {
        switch (definition) {
            case TypeDefinition.Enumeration enumeration -> {
                long start = reader.position();
                number(type, reader.read(enumeration.bits(), javaOrder()), start);
            }
            case TypeDefinition.Bitfield bitfield -> bitfield(bitfield);
            case TypeDefinition.Structure structure -> {
                limits.enterStructure();
                statements(structure.body());
                limits.leaveStructure();
            }
            // An alias is never found here: the resolver follows them.
            case TypeDefinition.Switch _, TypeDefinition.Alias _ -> throw unsupported("a switch");
        }
    }

    /**
     * Reads a value of a basic type (FR-DEC-002).
     *
     * @param type its type
     * @param basic the basic type
     */
    private void basic(ResolvedType type, BasicType basic) {
        long start = reader.position();
        switch (basic.kind()) {
            case SIGNED, UNSIGNED, FLOAT, BOOLEAN -> number(type, reader.read(basic.bits(), javaOrder()), start);
            case CHARACTER -> store(shared.texts().text(reader.readBytes(1)), start);
            case TEXT -> store(text(type), start);
            case BYTES -> store(new Converted(reader.readBytes(plainSize(type.argument().orElseThrow())), List.of()),
                    start);
            // Only the padding has no size of its own: it ends with the byte.
            case SKIPPED -> skip(basic.bits() == 0 ? reader.bitsToNextByte() : basic.bits());
        }
    }

    /**
     * Reads a text (F-07 to F-09).
     *
     * @param type its type
     * @return the text
     */
    private Converted text(ResolvedType type) {
        boolean endsAtLine = LINE_TYPE.equals(type.name());
        if (type.argument().isPresent()) {
            return shared.texts().fixedSizeText(reader.readBytes(plainSize(type.argument().get())), endsAtLine);
        }
        byte[] bytes = reader.readBytes(reader.countBytesBefore(0, endsAtLine ? '\n' : 0));
        boolean endsWithLine = !reader.skip(Byte.SIZE);
        return shared.texts().text(endsWithLine ? TextConverter.withoutCarriageReturn(bytes) : bytes);
    }

    /**
     * Reads a bitfield: one unit in the current byte order, then its members from the lowest bits up (FR-DEC-011).
     *
     * @param bitfield the bitfield
     */
    private void bitfield(TypeDefinition.Bitfield bitfield) {
        Optional<SourceLocation> place = location;
        long start = reader.position();
        long unit = reader.read(bitfield.bits(), javaOrder());
        for (Statement statement : bitfield.members()) {
            begin(statement);
            if (!(statement instanceof Statement.Field member)) {
                throw unsupported("this command");
            }
            ResolvedType type = shared.types().resolve(member.type(), member.location());
            int size = memberSize(type);
            long bits = unit & (1L << size) - 1;
            unit >>>= size;
            if (member.name().isEmpty()) {
                number(type, bits, start);
            } else {
                int mark = enter(member.name().get());
                number(type, bits, start);
                keys.leave(mark);
            }
        }
        location = place;
        if (unit != 0) {
            discarded(start);
        }
    }

    /**
     * Gives the size of a member of a bitfield.
     *
     * @param type its type: the loader accepts only numbers, booleans of one bit and enums
     * @return the size in bits
     */
    private static int memberSize(ResolvedType type) {
        return type.definition().orElse(null) instanceof TypeDefinition.Enumeration enumeration
                ? enumeration.bits() : type.basic().orElseThrow().bits();
    }

    /**
     * Stores a value made of bits: a number, a boolean or a member of an enum.
     *
     * @param type its type
     * @param bits its bits, as an unsigned number
     * @param start offset of its first bit, or of the first bit of its bitfield
     */
    private void number(ResolvedType type, long bits, long start) {
        if (type.definition().orElse(null) instanceof TypeDefinition.Enumeration enumeration) {
            store(shared.enums().name(enumeration, shared.enums().rawValue(enumeration, bits)), start);
            return;
        }
        BasicType basic = type.basic().orElseThrow();
        if (basic.kind() == BasicType.Kind.BOOLEAN) {
            store(NumberConverter.booleanValue(bits), start);
            return;
        }
        Number raw = NumberConverter.rawValue(basic, bits);
        Optional<Expression> noStatement = type.specifications().noStatement();
        boolean isMissing = noStatement.isPresent()
                && NumberConverter.isNoStatement(basic, raw, plainNumber(noStatement.get()));
        store(new Converted(isMissing ? null : raw, List.of()), start);
    }

    /**
     * Puts a value in the map, and reports what must be said about it.
     *
     * @param value the value
     * @param start offset of its first bit
     */
    private void store(Converted value, long start) {
        String key = keys.newKey(values);
        limits.countEntry(key);
        values.put(key, value.value());
        for (DiagnosticCode code : value.remarks()) {
            report(code, EXPLANATIONS.get(code), key, start);
        }
    }

    /**
     * Skips bits, and reports them if they are not all 0 (FR-DEC-023).
     *
     * @param bits their number
     */
    private void skip(int bits) {
        long start = reader.position();
        if (!reader.skip(bits)) {
            discarded(start);
        }
    }

    /**
     * Reports bits that are not in the map.
     *
     * @param start offset of the first one
     */
    private void discarded(long start) {
        report(DiagnosticCode.DISCARDED_BITS, EXPLANATIONS.get(DiagnosticCode.DISCARDED_BITS), keys.path(), start);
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
        limits.countStep(key.length());
        diagnostics.accept(new Diagnostic(code, text, location, known(key), OptionalLong.of(bitOffset)));
    }

    /**
     * Key of the field being read.
     *
     * @return the key, or empty outside any named field
     */
    private Optional<String> currentKey() {
        return known(keys.path());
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

    /**
     * Byte order in effect, as the JDK names it.
     *
     * @return the order
     */
    private java.nio.ByteOrder javaOrder() {
        return switch (order) {
            case BIG_ENDIAN -> java.nio.ByteOrder.BIG_ENDIAN;
            case LITTLE_ENDIAN -> java.nio.ByteOrder.LITTLE_ENDIAN;
            case AS_HOST -> java.nio.ByteOrder.nativeOrder();
        };
    }

    /**
     * Gives a size that is written as a plain number.
     *
     * @param extent the size, not negative: the loader checks it
     * @return its value
     */
    private long plainSize(Extent extent) {
        if (extent.value().orElse(null) instanceof Expression.IntegerValue size) {
            return size.value();
        }
        throw unsupported("a size that is not a plain number");
    }

    /**
     * Gives a value that is written as a plain number.
     *
     * @param value the value
     * @return the number
     */
    private Number plainNumber(Expression value) {
        return switch (value) {
            case Expression.IntegerValue number -> number.value();
            case Expression.FloatValue number -> number.value();
            default -> throw unsupported("a value that is not a plain number");
        };
    }

    /**
     * Refuses a construct that the library does not handle yet (FR-DSC-006).
     *
     * @param construct the construct, as the start of a sentence
     * @return the failure, to be thrown
     */
    private static CodecFailure unsupported(String construct) {
        return CodecFailure.because(ErrorCode.UNSUPPORTED_CONSTRUCT, construct + " is not supported yet").build();
    }
}
