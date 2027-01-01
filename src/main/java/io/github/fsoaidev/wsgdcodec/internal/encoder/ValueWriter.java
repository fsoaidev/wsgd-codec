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
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.internal.bits.BitWriter;
import io.github.fsoaidev.wsgdcodec.internal.converter.Converted;
import io.github.fsoaidev.wsgdcodec.internal.converter.Encoded;
import io.github.fsoaidev.wsgdcodec.internal.converter.MapValue;
import io.github.fsoaidev.wsgdcodec.internal.converter.NumberConverter;
import io.github.fsoaidev.wsgdcodec.internal.converter.NumberEncoder;
import io.github.fsoaidev.wsgdcodec.internal.converter.TextConverter;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldValue;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PlainValues;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Ranges;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.LongConsumer;

/**
 * Turns the values of the map into what the message holds.
 *
 * @param description what the messages of the description share
 * @param counter counts the steps of the work
 */
record ValueWriter(PreparedDescription description, LongConsumer counter) {

    /**
     * Gives the bits of a value: a number, a boolean or a member of an enum.
     *
     * @param type its type
     * @param value value of the map, or {@code null}
     * @return the bits, with what must be said about them
     */
    Encoded bits(ResolvedType type, Object value) {
        if (value == null) {
            return defaultBits(type);
        }
        if (type.definition().orElse(null) instanceof TypeDefinition.Enumeration enumeration) {
            Encoded encoded = description.enums().encode(enumeration, type.isMember(), value);
            refuseOutOfRange(type, encoded.bits());
            return encoded;
        }
        BasicType basic = type.basic().orElseThrow();
        if (basic.kind() == BasicType.Kind.BOOLEAN) {
            long flag = MapValue.flag(value);
            refuseOutOfRange(type, flag);
            return new Encoded(flag, List.of());
        }
        Specifications specifications = type.specifications();
        Optional<Number> noStatement = specifications.noStatement().map(PlainValues::number);
        Number raw = type.transformation().isPresent()
                ? type.transformation().get().rawValue(basic, value, one -> noStatement.isPresent()
                        && NumberConverter.isNoStatement(one, noStatement.get()))
                : NumberEncoder.rawValue(basic, value, PlainValues.number(specifications.quantum(), 1L),
                        PlainValues.number(specifications.offset(), 0L));
        noStatement.ifPresent(one -> NumberEncoder.refuseNoStatement(raw, one));
        long bits = NumberEncoder.bits(basic, raw);
        refuseOutOfRange(type, bits);
        return new Encoded(bits, List.of());
    }

    /**
     * Refuses a value that is outside its ranges, enums and booleans included (AMB-31).
     *
     * @param type its type
     * @param bits its bits
     */
    private void refuseOutOfRange(ResolvedType type, long bits) {
        if (isOutOfRange(type, bits)) {
            // What counts is the value that a reader gets (FR-ENC-010).
            throw CodecFailure.because(ErrorCode.VALUE_OUT_OF_RANGE,
                    "the value, once rounded for the field, is outside its bounds: "
                            + Ranges.show(type.specifications().bounds())).build();
        }
    }

    /**
     * Gives the bits written for a missing value: the no-statement value if the field can hold it, otherwise 0
     * (FR-ENC-002, FR-ENC-003).
     *
     * @param type type of the value
     * @return the bits, with a remark if this 0 breaks a rule of the field (FR-ENC-021)
     */
    private Encoded defaultBits(ResolvedType type) {
        Optional<Number> noStatement = type.specifications().noStatement().map(PlainValues::number)
                .filter(one -> NumberConverter.canHold(type.basic().orElseThrow(), one));
        if (noStatement.isPresent()) {
            return new Encoded(NumberEncoder.bits(type.basic().orElseThrow(), noStatement.get()), List.of());
        }
        boolean isWrong = isOutOfRange(type, 0)
                || type.isEnum() && !description.value(type, 0).content().remarks().isEmpty();
        return new Encoded(0, isWrong ? List.of(DiagnosticCode.INVALID_DEFAULT) : List.of());
    }

    /**
     * Tells whether a reader would find a number outside its ranges.
     *
     * @param type type of the number, of the boolean or of the enum
     * @param bits its bits
     * @return true if it is outside
     */
    boolean isOutOfRange(ResolvedType type, long bits) {
        List<Specifications.Bound> bounds = type.specifications().bounds();
        if (bounds.isEmpty()) {
            return false;
        }
        // Only the bits of the field: a negative number has others.
        FieldValue read = description.value(type, bits & -1L >>> Long.SIZE - type.bits());
        // A no-statement value has no range (FR-ENC-003).
        return read.content().value() != null && Ranges.exclude((Number) read.inExpressions(), bounds, counter);
    }

    /**
     * Writes a value that is made of bytes: a text or raw data. For a missing one, a text is the no-statement value,
     * or is empty, and raw data is 0 (FR-ENC-002, FR-ENC-003).
     *
     * @param type its type
     * @param value value of the map, or {@code null}
     * @param writer writes the message
     */
    void writeBytes(ResolvedType type, Object value, BitWriter writer) {
        if (type.basic().orElseThrow().kind() == BasicType.Kind.TEXT) {
            if (value != null) {
                providedBytes(type, value);
            }
            Object text = value == null ? defaultText(type) : value;
            if (value == null && "".equals(text) && size(type).isPresent()) {
                // Only zeros, even if a line feed ends the text.
                writer.writeText(new byte[0], size(type).getAsLong());
            } else {
                writeText(type, text, writer);
            }
            return;
        }
        long size = size(type).orElseThrow();
        byte[] bytes = value == null ? new byte[0] : bytes(type, value);
        // The whole field, so that nothing is written if it does not fit.
        writer.requireBytes(size);
        writer.writeBytes(bytes);
        writer.writeZeroBytes(size - bytes.length);
    }

    /**
     * Gives the number of bytes that a value needs.
     *
     * @param type its type
     * @param value value of the map, or {@code null}
     * @param isText true for a text, false for raw data
     * @return the number; 0 for a value of a wrong kind, which is refused when it is written
     */
    long neededBytes(ResolvedType type, Object value, boolean isText) {
        if (!isText) {
            return value instanceof byte[] bytes ? bytes.length : 0;
        }
        Object text = value == null ? description.noStatementText(type).orElse("") : value;
        return text instanceof String content ? description.texts().size(content) : 0;
    }

    /**
     * Gives the text written for a missing value.
     *
     * @param type its type
     * @return the no-statement value, or an empty text if there is none, or if the field cannot hold it
     */
    private String defaultText(ResolvedType type) {
        return description.noStatementText(type)
                .filter(one -> description.texts().canHold(one, size(type))).orElse("");
    }

    /**
     * Writes a text.
     *
     * @param type its type
     * @param value the text
     * @param writer writes the message
     */
    void writeText(ResolvedType type, Object value, BitWriter writer) {
        byte[] text = bytes(type, value);
        writer.writeText(text, size(type).orElse(text.length));
    }

    /**
     * Gives the bytes of a value of the map, and refuses the one that a reader would take for "not provided".
     *
     * @param type its type
     * @param value value of the map
     * @return the bytes, without those that complete a field of fixed size
     */
    byte[] providedBytes(ResolvedType type, Object value) {
        byte[] bytes = bytes(type, value);
        if (type.basic().orElseThrow().kind() == BasicType.Kind.TEXT) {
            description.noStatementText(type).ifPresent(one -> TextConverter.refuseNoStatement(value, one));
        }
        return bytes;
    }

    /**
     * Gives the bytes of a text or of raw data.
     *
     * @param type its type
     * @param value value of the map
     * @return the bytes, without those that complete a field of fixed size
     */
    byte[] bytes(ResolvedType type, Object value) {
        TextConverter texts = description.texts();
        OptionalLong size = size(type);
        if (type.basic().orElseThrow().kind() != BasicType.Kind.TEXT) {
            return MapValue.bytes(value, size.orElseThrow());
        }
        return size.isEmpty() ? texts.endedText(value, type.endsAtLine())
                : texts.sizedText(value, size.getAsLong(), type.endsAtLine());
    }

    /**
     * Gives the value that a reader of the message gets, for the expressions.
     *
     * @param type its type
     * @param value value of the map, or {@code null}
     * @param bits bits written, for a value that is made of bits
     * @return the value
     */
    Object seen(ResolvedType type, Object value, long bits) {
        if (type.isMadeOfBits()) {
            return description.value(type, bits & -1L >>> Long.SIZE - type.bits()).seen();
        }
        if (type.basic().orElseThrow().kind() != BasicType.Kind.TEXT) {
            return new byte[0];
        }
        // Written as it is, or refused: see bytes.
        return description.text(type, Converted.of(value == null ? defaultText(type) : value)).seen();
    }

    /**
     * Gives the size of a text or of raw data.
     *
     * @param type its type
     * @return the size in bytes, or empty for a text that has its end mark
     */
    static OptionalLong size(ResolvedType type) {
        return type.argument().isPresent()
                ? OptionalLong.of(PlainValues.size(type.argument().get())) : OptionalLong.empty();
    }
}
