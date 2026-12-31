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
package io.github.fsoaidev.wsgdcodec.internal.converter;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.failure.SafeText;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition.Enumeration;
import java.math.BigInteger;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Finds the names of the values of the enums, and the reverse. Built once for a description, then shared by threads.
 *
 * <p>The members of each enum are indexed, because a message can hold many values of a large enum. Those of its
 * base are not copied (QR-SEC-002).
 */
public final class EnumConverter {

    /** Index of the members that each enum adds, by the name of the enum. */
    private final Map<String, Index> indexes = new HashMap<>();

    /**
     * Members that an enum adds to its base.
     *
     * @param names first name declared for each value
     * @param values first value declared for each name
     * @param hasNegative true if a value is negative
     */
    private record Index(Map<Long, String> names, Map<String, Long> values, boolean hasNegative) {
    }

    /**
     * Indexes the enums of a description.
     *
     * @param types types of the description
     */
    public EnumConverter(Collection<TypeDefinition> types) {
        for (TypeDefinition type : types) {
            if (type instanceof Enumeration enumeration) {
                indexes.put(type.name(), index(enumeration));
            }
        }
    }

    /**
     * Gives the value of an enum before its name is searched. It is signed if a member of the enum or of its base
     * is negative, otherwise, and always in a bitfield, unsigned (AMB-38).
     *
     * @param type the enum
     * @param isMember true for a member of a bitfield
     * @param bits its bits, as an unsigned number
     * @return the value
     */
    public long rawValue(Enumeration type, boolean isMember, long bits) {
        return !isMember && isSigned(type) ? NumberConverter.signed(bits, type.bits()) : bits;
    }

    /**
     * Gives the bits of a value of the map.
     *
     * @param type the enum
     * @param isMember true for a member of a bitfield
     * @param value name of a member, or an integer
     * @return the bits, with a remark if the integer is not the value of a member
     */
    public Encoded encode(Enumeration type, boolean isMember, Object value) {
        long raw;
        if (value instanceof String name) {
            // An empty name stands for no member (ADR 0012).
            raw = value(type, name).filter(_ -> !name.isEmpty()).orElseThrow(() -> CodecFailure.because(
                    ErrorCode.UNKNOWN_ENUM_MEMBER,
                    "'" + SafeText.of(name) + "' is not a member of the enum '" + type.name() + "'").build());
        } else if (value instanceof Number) {
            BigInteger number = MapValue.integer(value);
            if (number.bitLength() >= Long.SIZE) {
                throw outOfBounds();
            }
            raw = number.longValue();
        } else {
            throw MapValue.wrongType("the name of a member or an integer", value);
        }
        if (!(isMember ? new BasicType(BasicType.Kind.UNSIGNED, type.bits()).canHold(raw) : canHold(type, raw))) {
            throw outOfBounds();
        }
        return new Encoded(raw, name(type, raw).remarks());
    }

    /**
     * Tells whether a field of an enum can hold a number, member or not.
     *
     * @param type the enum
     * @param raw the number
     * @return true if it is within the bounds
     */
    public boolean canHold(Enumeration type, long raw) {
        BasicType.Kind kind = isSigned(type) ? BasicType.Kind.SIGNED : BasicType.Kind.UNSIGNED;
        return new BasicType(kind, type.bits()).canHold(raw);
    }

    /**
     * Tells whether the values of an enum are signed (AMB-38).
     *
     * @param type the enum
     * @return true if a member of the enum or of its base is negative
     */
    private boolean isSigned(Enumeration type) {
        boolean isSigned = false;
        for (Optional<Enumeration> one = Optional.of(type); one.isPresent(); one = one.get().base()) {
            isSigned |= indexes.get(one.get().name()).hasNegative();
        }
        return isSigned;
    }

    /**
     * Creates the failure of a number that the enum cannot hold.
     *
     * @return the failure, to be thrown
     */
    private static CodecFailure outOfBounds() {
        return MapValue.doesNotFit("the value is outside the bounds of the enum");
    }

    /**
     * Gives the name of a value. If several members have it, the first one declared wins, and those of the base
     * come before (ADR 0012).
     *
     * @param type the enum
     * @param raw the value
     * @return the name, or the number itself with a remark if no member has it (FR-DEC-010)
     */
    public Converted name(Enumeration type, long raw) {
        String name = null;
        for (Optional<Enumeration> one = Optional.of(type); one.isPresent(); one = one.get().base()) {
            name = indexes.get(one.get().name()).names().getOrDefault(raw, name);
        }
        return name == null ? new Converted(raw, List.of(DiagnosticCode.UNKNOWN_ENUM_VALUE)) : Converted.of(name);
    }

    /**
     * Gives the value of a member. If several members have this name, the first one declared wins, and those of the
     * base come before (AMB-58).
     *
     * @param type the enum
     * @param member name of the member, of the enum or of its base
     * @return the value, or empty if there is no such member
     */
    public Optional<Long> value(Enumeration type, String member) {
        Long value = null;
        for (Optional<Enumeration> one = Optional.of(type); one.isPresent(); one = one.get().base()) {
            value = indexes.get(one.get().name()).values().getOrDefault(member, value);
        }
        return Optional.ofNullable(value);
    }

    /**
     * Indexes the members that an enum adds.
     *
     * @param type the enum
     * @return the index
     */
    private static Index index(Enumeration type) {
        Map<Long, String> names = new HashMap<>();
        Map<String, Long> values = new HashMap<>();
        boolean hasNegative = false;
        for (TypeDefinition.Member member : type.members()) {
            names.putIfAbsent(member.value(), member.name());
            values.putIfAbsent(member.name(), member.value());
            hasNegative |= member.value() < 0;
        }
        return new Index(names, values, hasNegative);
    }
}
