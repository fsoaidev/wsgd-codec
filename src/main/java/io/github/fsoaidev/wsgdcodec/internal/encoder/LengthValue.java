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

import io.github.fsoaidev.wsgdcodec.internal.converter.NumberEncoder;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldValue;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Pending;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PlainValues;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Transformation;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Length, as a reader sees it. The header and the content can give two types, and two byte orders, to the same bits.
 */
final class LengthValue implements Pending {

    /** The length. */
    private final Length length;

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** Type that the reader gives to it. */
    private final ResolvedType type;

    /** True if the reader takes its bytes in the other order. */
    private final boolean isReversed;

    /**
     * Gives a type to a length.
     *
     * @param length the length
     * @param description what the messages of the description share
     * @param type type that the reader gives to it; it has as many bits
     * @param order order in which the reader takes its bytes
     */
    LengthValue(Length length, PreparedDescription description, ResolvedType type, ByteOrder order) {
        this.length = length;
        this.description = description;
        this.type = type;
        // The order has no effect inside one byte. Otherwise the value fills whole bytes: see LengthTable.at.
        this.isReversed = order != length.place().order() && length.place().size() > Byte.SIZE;
    }

    /**
     * The length.
     *
     * @return the length
     */
    Length length() {
        return length;
    }

    /**
     * Gives the value of some bits.
     *
     * @param bits bits of the length, in the order in which they are written
     * @return the value, as the expressions see it
     */
    private Object seen(long bits) {
        return description.value(type, turned(bits)).seen();
    }

    /**
     * Turns the bits of the length into those that this reader takes, or back.
     *
     * @param bits the bits
     * @return the others
     */
    private long turned(long bits) {
        return isReversed ? Long.reverseBytes(bits) >>> Long.SIZE - type.bits() : bits;
    }

    /**
     * Bits that give a value.
     *
     * @param bits the bits of the length, which another reader may refuse
     * @param isComplete false if others may give it
     */
    record Found(List<Long> bits, boolean isComplete) {

        /** Copies the list. */
        Found {
            bits = List.copyOf(bits);
        }
    }

    /**
     * Finds the bits that this reader takes for a value.
     *
     * @param value a {@code Long} or a {@code Double}
     * @return the bits that the length can have
     */
    Found bitsOf(Object value) {
        if (type.transformation().isEmpty()) {
            return new Found(plainBitsOf(value).stream().toList(), true);
        }
        BasicType basic = type.basic().orElseThrow();
        Transformation.Candidates candidates = type.transformation().get()
                .candidates(basic, PlainValues.comparable(value));
        List<Number> raws = new ArrayList<>(candidates.raws());
        type.specifications().noStatement().map(PlainValues::number).ifPresent(raws::add);
        long mask = -1L >>> Long.SIZE - type.bits();
        return new Found(raws.stream().map(one -> turned(NumberEncoder.bits(basic, one) & mask)).distinct()
                .filter(one -> isValue(one, value)).filter(length::canBe).toList(), candidates.isComplete());
    }

    /**
     * Finds the bits that this reader takes for a value, without any expression in the type.
     *
     * @param value a {@code Long} or a {@code Double}
     * @return the bits of the length, or empty if it cannot hold this value
     */
    private Optional<Long> plainBitsOf(Object value) {
        List<Long> candidates = new ArrayList<>();
        Specifications specifications = type.specifications();
        BasicType basic = type.basic().orElse(null);
        try {
            if (type.definition().orElse(null) instanceof TypeDefinition.Enumeration enumeration) {
                candidates.add(description.enums().encode(enumeration, type.isMember(), value).bits());
            } else if (basic.isNumber()) {
                candidates.add(NumberEncoder.bits(basic, NumberEncoder.rawValue(basic, value,
                        PlainValues.number(specifications.quantum(), 1L),
                        PlainValues.number(specifications.offset(), 0L))));
            } else if (value instanceof Long number) {
                candidates.add(number);
            }
        } catch (CodecFailure _) {
            // The type cannot hold it: only the no-statement value remains.
        }
        // The expressions see a no-statement value as it is in the message (AMB-16).
        specifications.noStatement().ifPresent(
                one -> candidates.add(NumberEncoder.bits(basic, PlainValues.number(one))));
        long mask = -1L >>> Long.SIZE - type.bits();
        return candidates.stream().map(one -> turned(one & mask)).filter(one -> isValue(one, value))
                .filter(length::canBe).findFirst();
    }

    /**
     * Tells whether some bits have a value.
     *
     * @param bits bits of the length
     * @param value the value
     * @return true if they have
     */
    private boolean isValue(long bits, Object value) {
        try {
            return PlainValues.comparable(FieldValue.raw(seen(bits))).equals(PlainValues.comparable(value));
        } catch (CodecFailure _) {
            return false;
        }
    }

    /**
     * Gives the value known at this point. Fails if there is none.
     *
     * @return the value, as the expressions see it
     */
    @Override
    public Object suppose() {
        return seen(length.bits());
    }

    /** Notes that the content of the message depends on the value known at this point. */
    @Override
    public void rely() {
        length.rely();
    }

    /**
     * Gives the lengths that this value comes from.
     *
     * @return the lengths
     */
    @Override
    public Set<Pending> lengths() {
        return Set.of(this);
    }

    /**
     * Tells how many calculations lead from a length to this value.
     *
     * @return the number
     */
    @Override
    public int depth() {
        return 0;
    }

    /**
     * Tells when a length changed for the last time.
     *
     * @return a number that grows
     */
    @Override
    public long version() {
        return length.version();
    }
}
