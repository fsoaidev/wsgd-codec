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
package io.github.fsoaidev.wsgdcodec.internal.model;

import java.math.BigInteger;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Type built into the language.
 *
 * @param kind what the type holds
 * @param bits size in bits, or 0 if the size is not fixed
 */
public record BasicType(Kind kind, int bits) {

    /** Every type, by its name. */
    private static final Map<String, BasicType> BY_NAME = Map.copyOf(createAll());

    /**
     * What a type holds.
     */
    public enum Kind {

        /** Integer that may be negative. */
        SIGNED,

        /** Integer that is never negative. */
        UNSIGNED,

        /** Floating-point number. */
        FLOAT,

        /** True or false. */
        BOOLEAN,

        /** Letter. */
        CHARACTER,

        /** Text. */
        TEXT,

        /** Bytes given as they are. */
        BYTES,

        /** Bits that are skipped. */
        SKIPPED
    }

    /**
     * Finds a type.
     *
     * @param name name of a type
     * @return the type, or empty if it is not built in
     */
    public static Optional<BasicType> of(String name) {
        return Optional.ofNullable(BY_NAME.get(name));
    }

    /**
     * Tells whether the type holds integers.
     *
     * @return true for signed and unsigned integers
     */
    public boolean isInteger() {
        return kind == Kind.SIGNED || kind == Kind.UNSIGNED;
    }

    /**
     * Tells whether the type holds numbers.
     *
     * @return true for integers and floats
     */
    public boolean isNumber() {
        return isInteger() || kind == Kind.FLOAT;
    }

    /**
     * Tells whether an integer type can hold a value.
     *
     * @param value the value
     * @return true if the value is within its bounds
     */
    public boolean canHold(long value) {
        BigInteger power = BigInteger.ONE.shiftLeft(kind == Kind.SIGNED ? bits - 1 : bits);
        BigInteger minimum = kind == Kind.SIGNED ? power.negate() : BigInteger.ZERO;
        BigInteger wanted = BigInteger.valueOf(value);
        return wanted.compareTo(minimum) >= 0 && wanted.compareTo(power) < 0;
    }

    /**
     * Lists every type.
     *
     * @return the types, by name
     */
    private static Map<String, BasicType> createAll() {
        Map<String, BasicType> types = new TreeMap<>();
        for (int bits = 1; bits <= 32; bits++) {
            types.put("uint" + bits, new BasicType(Kind.UNSIGNED, bits));
            if (bits > 1) {
                types.put("int" + bits, new BasicType(Kind.SIGNED, bits));
            }
        }
        for (int bits : new int[] {40, 48}) {
            types.put("uint" + bits, new BasicType(Kind.UNSIGNED, bits));
            types.put("int" + bits, new BasicType(Kind.SIGNED, bits));
        }
        types.put("int64", new BasicType(Kind.SIGNED, 64));
        types.put("schar", new BasicType(Kind.SIGNED, 8));
        types.put("uchar", new BasicType(Kind.UNSIGNED, 8));
        types.put("char", new BasicType(Kind.CHARACTER, 8));
        for (int bits : new int[] {1, 8, 16, 32}) {
            types.put("bool" + bits, new BasicType(Kind.BOOLEAN, bits));
        }
        types.put("float32", new BasicType(Kind.FLOAT, 32));
        types.put("float64", new BasicType(Kind.FLOAT, 64));
        types.put("string", new BasicType(Kind.TEXT, 0));
        types.put("string_nl", new BasicType(Kind.TEXT, 0));
        types.put("raw", new BasicType(Kind.BYTES, 0));
        types.put("subproto", new BasicType(Kind.BYTES, 0));
        types.put("insproto", new BasicType(Kind.BYTES, 0));
        types.put("spare", new BasicType(Kind.SKIPPED, 8));
        types.put("padding_bits", new BasicType(Kind.SKIPPED, 0));
        return types;
    }
}
