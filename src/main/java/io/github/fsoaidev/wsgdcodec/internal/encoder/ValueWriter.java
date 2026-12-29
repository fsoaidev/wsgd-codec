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
import io.github.fsoaidev.wsgdcodec.internal.converter.Encoded;
import io.github.fsoaidev.wsgdcodec.internal.converter.MapValue;
import io.github.fsoaidev.wsgdcodec.internal.converter.NumberEncoder;
import io.github.fsoaidev.wsgdcodec.internal.converter.TextConverter;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldValue;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PlainValues;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Ranges;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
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
            Encoded encoded = description.enums().encode(enumeration, value);
            refuseOutOfRange(type, encoded.bits());
            return encoded;
        }
        BasicType basic = type.basic().orElseThrow();
        if (basic.kind() == BasicType.Kind.BOOLEAN) {
            return new Encoded(MapValue.flag(value), List.of());
        }
        Specifications specifications = type.specifications();
        Number raw = NumberEncoder.rawValue(basic, value, PlainValues.number(specifications.quantum(), 1L),
                PlainValues.number(specifications.offset(), 0L));
        specifications.noStatement().ifPresent(
                one -> NumberEncoder.refuseNoStatement(basic, raw, PlainValues.number(one)));
        long bits = NumberEncoder.bits(basic, raw);
        refuseOutOfRange(type, bits);
        return new Encoded(bits, List.of());
    }

    /**
     * Refuses a value that is outside its ranges, enums included (AMB-31).
     *
     * @param type its type
     * @param bits its bits
     */
    private void refuseOutOfRange(ResolvedType type, long bits) {
        if (isOutOfRange(type, bits)) {
            // What counts is the value that a reader gets (FR-ENC-010).
            throw CodecFailure.because(ErrorCode.VALUE_OUT_OF_RANGE,
                    "the value, once rounded for the field, is outside "
                            + Ranges.show(type.specifications().ranges())).build();
        }
    }

    /**
     * Gives the bits written for a missing value: the no-statement value, otherwise 0 (FR-ENC-002, FR-ENC-003).
     *
     * @param type type of the value
     * @return the bits, with a remark if this 0 breaks a rule of the field (FR-ENC-021)
     */
    private Encoded defaultBits(ResolvedType type) {
        Optional<Expression> noStatement = type.specifications().noStatement();
        if (noStatement.isPresent()) {
            BasicType basic = type.basic().orElseThrow();
            Number raw = PlainValues.number(noStatement.get());
            return new Encoded(NumberEncoder.bits(basic, raw), List.of());
        }
        boolean isWrong = isOutOfRange(type, 0)
                || type.isEnum() && !description.value(type, 0).content().remarks().isEmpty();
        return new Encoded(0, isWrong ? List.of(DiagnosticCode.INVALID_DEFAULT) : List.of());
    }

    /**
     * Tells whether a reader would find a number outside its ranges.
     *
     * @param type type of the number, or of a boolean, which has no range
     * @param bits its bits
     * @return true if it is outside
     */
    boolean isOutOfRange(ResolvedType type, long bits) {
        List<Specifications.Range> ranges = type.specifications().ranges();
        if (ranges.isEmpty()) {
            return false;
        }
        // Only the bits of the field: a negative number has others.
        FieldValue read = description.value(type, bits & -1L >>> Long.SIZE - type.bits());
        // A no-statement value has no range (FR-ENC-003).
        return read.content().value() != null && Ranges.exclude((Number) read.inExpressions(), ranges, counter);
    }

    /**
     * Writes a value that is made of bytes: a text or raw data. For a missing one, a text without a fixed
     * size is empty, and the others are 0 (FR-ENC-002).
     *
     * @param type its type
     * @param value value of the map, or {@code null}
     * @param writer writes the message
     */
    void writeBytes(ResolvedType type, Object value, BitWriter writer) {
        if (size(type).isEmpty()) {
            byte[] text = bytes(type, value == null ? "" : value);
            writer.writeText(text, text.length);
            return;
        }
        long size = size(type).getAsLong();
        byte[] bytes = value == null ? new byte[0] : bytes(type, value);
        if (type.basic().orElseThrow().kind() == BasicType.Kind.TEXT) {
            writer.writeText(bytes, size);
            return;
        }
        // The whole field, so that nothing is written if it does not fit.
        writer.requireBytes(size);
        writer.writeBytes(bytes);
        writer.writeZeroBytes(size - bytes.length);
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
            return description.value(type, bits & -1L >>> Long.SIZE - type.bits()).inExpressions();
        }
        if (type.basic().orElseThrow().kind() != BasicType.Kind.TEXT) {
            return new byte[0];
        }
        // Written as it is, or refused: see bytes.
        return value == null ? "" : value;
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
