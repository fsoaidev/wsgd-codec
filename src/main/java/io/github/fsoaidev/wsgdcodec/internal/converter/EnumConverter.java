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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition.Enumeration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Finds the names of the values of the enums. Built once for a description, then shared by threads.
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
     * @param values value of each name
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
     * is negative, otherwise unsigned (AMB-38).
     *
     * @param type the enum
     * @param bits its bits, as an unsigned number
     * @return the value
     */
    public long rawValue(Enumeration type, long bits) {
        boolean isSigned = false;
        for (Optional<Enumeration> one = Optional.of(type); one.isPresent(); one = one.get().base()) {
            isSigned |= indexes.get(one.get().name()).hasNegative();
        }
        return isSigned ? NumberConverter.signed(bits, type.bits()) : bits;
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
     * Gives the value of a member.
     *
     * @param type the enum
     * @param member name of the member, of the enum or of its base
     * @return the value, or empty if there is no such member
     */
    public Optional<Long> value(Enumeration type, String member) {
        Long value = null;
        for (Optional<Enumeration> one = Optional.of(type); value == null && one.isPresent(); one = one.get().base()) {
            value = indexes.get(one.get().name()).values().get(member);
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
            values.put(member.name(), member.value());
            hasNegative |= member.value() < 0;
        }
        return new Index(names, values, hasNegative);
    }
}
