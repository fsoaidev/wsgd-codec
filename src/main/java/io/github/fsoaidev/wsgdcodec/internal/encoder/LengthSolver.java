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
import io.github.fsoaidev.wsgdcodec.internal.converter.NumberEncoder;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldNames;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PlainValues;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.keys.ReservedKeys;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Finds the values of the fields that give the total length, once the size of the message is known (ADR 0003).
 *
 * <p>With one unknown field, a single value is possible: it is calculated. A value of the map that differs is not
 * used. With several fields, those of the map are kept, and at most one is calculated.
 */
final class LengthSolver {

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** Converts the values. */
    private final ValueWriter converter;

    /** The fields. */
    private final LengthPlan plan;

    /** Values of the application. */
    private final Map<String, Object> values;

    /** Bits of the message identifier in the content, if there is one. */
    private final Optional<Long> identifier;

    /** Bits of each field. */
    private final long[] bits;

    /** Value of each field, as the total length sees it. */
    private final long[] seen;

    /**
     * Result.
     *
     * @param bits bits of each field of the content
     * @param replaced rank of the field whose value in the map was not used, if there is one
     */
    record Solution(List<Long> bits, OptionalInt replaced) {

        /** Copies the list. */
        Solution {
            bits = List.copyOf(bits);
        }
    }

    /**
     * Prepares a calculation.
     *
     * @param description what the messages of the description share
     * @param converter converts the values
     * @param plan the fields
     * @param values values by key
     * @param identifier bits of the message identifier in the content, if there is one
     */
    LengthSolver(
            PreparedDescription description, ValueWriter converter, LengthPlan plan, Map<String, Object> values,
            Optional<Long> identifier) {
        this.identifier = identifier;
        this.description = description;
        this.converter = converter;
        this.plan = plan;
        this.values = values;
        this.bits = new long[plan.fields().size()];
        this.seen = new long[plan.fields().size()];
    }

    /**
     * Finds the values.
     *
     * @param size size of the message in bytes
     * @return the values
     */
    Solution solve(long size) {
        OptionalInt unknown = unknown();
        for (int rank = 0; rank < bits.length; rank++) {
            if (unknown.isEmpty() || unknown.getAsInt() != rank) {
                take(rank);
            }
        }
        OptionalInt replaced = OptionalInt.empty();
        if (unknown.isPresent() && calculate(unknown.getAsInt(), size)) {
            replaced = unknown;
        }
        if (sum() != size) {
            throw inconsistent(blamed(), "the fields that give the total length do not match the content, which has "
                    + size + " bytes");
        }
        return new Solution(Arrays.stream(bits).boxed().toList(), replaced);
    }

    /**
     * Finds the field to calculate.
     *
     * @return its rank, or empty if the map gives every field, and there are several
     */
    private OptionalInt unknown() {
        List<Integer> free = new ArrayList<>();
        List<Integer> missing = new ArrayList<>();
        for (int rank = 0; rank < bits.length; rank++) {
            LengthPlan.LengthField field = plan.fields().get(rank);
            if (field.isFree()) {
                free.add(rank);
                if (values.get(field.content().key()) == null) {
                    missing.add(rank);
                }
            }
        }
        if (missing.size() > 1) {
            throw CodecFailure.because(ErrorCode.LENGTH_REQUIRED, "several fields give the total length, and the map"
                    + " gives neither this one nor another one").key(key(missing.getFirst())).build();
        }
        List<Integer> candidates = free.size() == 1 ? free : missing;
        return candidates.isEmpty() ? OptionalInt.empty() : OptionalInt.of(candidates.getFirst());
    }

    /**
     * Takes the value of a field from the map.
     *
     * @param rank rank of the field
     */
    private void take(int rank) {
        LengthPlan.LengthField field = plan.fields().get(rank);
        try {
            bits[rank] = field.isIdentifier() ? identifier.orElseThrow()
                    : converter.bits(field.content().type(), values.get(field.content().key())).bits();
        } catch (CodecFailure failure) {
            throw CodecFailure.because(failure.code(), failure.getMessage()).key(key(rank)).build();
        }
        seen[rank] = whole(field, bits[rank]).orElseThrow(
                () -> inconsistent(rank, "a field that gives the total length is not an integer"));
    }

    /**
     * Calculates a field from the others.
     *
     * @param rank rank of the field
     * @param size size of the message in bytes
     * @return true if the map gives another value
     */
    private boolean calculate(int rank, long size) {
        LengthPlan.LengthField field = plan.fields().get(rank);
        BigInteger rest = BigInteger.valueOf(size);
        for (int other = 0; other < bits.length; other++) {
            if (other != rank) {
                rest = rest.subtract(BigInteger.valueOf(seen[other])
                        .multiply(BigInteger.valueOf(plan.fields().get(other).factor())));
            }
        }
        BigInteger[] result = rest.subtract(constant()).divideAndRemainder(BigInteger.valueOf(field.factor()));
        if (result[1].signum() != 0 || result[0].bitLength() >= Long.SIZE) {
            throw impossible(rank, size);
        }
        seen[rank] = result[0].longValue();
        Optional<Long> given = given(rank);
        if (given.isPresent()) {
            bits[rank] = given.get();
            return false;
        }
        bits[rank] = bitsOf(field, seen[rank]).orElseThrow(() -> impossible(rank, size));
        return values.get(field.content().key()) != null;
    }

    /**
     * Sums the numbers of the total length.
     *
     * @return the sum
     */
    private BigInteger constant() {
        BigInteger constant = BigInteger.ZERO;
        for (var term : plan.sum().terms()) {
            if (term.operand() instanceof Expression.IntegerValue number) {
                BigInteger value = BigInteger.valueOf(number.value());
                constant = term.isSubtracted() ? constant.subtract(value) : constant.add(value);
            }
        }
        return constant;
    }

    /**
     * Gives the bits of the value of the map, if it is the one expected.
     *
     * @param rank rank of the field
     * @return the bits, or empty if the value is absent or different
     */
    private Optional<Long> given(int rank) {
        LengthPlan.LengthField field = plan.fields().get(rank);
        Object value = values.get(field.content().key());
        if (value == null) {
            return Optional.empty();
        }
        try {
            long found = converter.bits(field.content().type(), value).bits();
            return whole(field, found).filter(one -> one == seen[rank]).map(_ -> found);
        } catch (CodecFailure failure) {
            if (failure.code() == ErrorCode.VALUE_DOES_NOT_FIT || failure.code() == ErrorCode.VALUE_OUT_OF_RANGE) {
                // Only another wrong length.
                return Optional.empty();
            }
            throw CodecFailure.because(failure.code(), failure.getMessage()).key(key(rank)).build();
        }
    }

    /**
     * Finds the bits that a reader of the header takes for a length.
     *
     * @param field the field
     * @param length the length wanted
     * @return bits for the field of the content, or empty if it cannot hold this length
     */
    private Optional<Long> bitsOf(LengthPlan.LengthField field, long length) {
        List<Long> candidates = new ArrayList<>();
        Specifications specifications = field.header().type().specifications();
        BasicType basic = field.header().type().basic().orElse(null);
        try {
            if (field.header().type().definition().orElse(null) instanceof TypeDefinition.Enumeration enumeration) {
                candidates.add(description.enums()
                        .encode(enumeration, field.header().type().isMember(), length).bits());
            } else if (basic.isNumber()) {
                candidates.add(NumberEncoder.bits(basic, NumberEncoder.rawValue(basic, length,
                        PlainValues.number(specifications.quantum(), 1L),
                        PlainValues.number(specifications.offset(), 0L))));
            } else {
                candidates.add(length);
            }
        } catch (CodecFailure _) {
            // The type is too small: only the no-statement value remains.
        }
        // The total length sees a no-statement value as it is in the message (AMB-16).
        specifications.noStatement().ifPresent(
                one -> candidates.add(NumberEncoder.bits(basic, PlainValues.number(one))));
        return candidates.stream().map(one -> HeaderView.convert(field.header(), field.content(), one))
                .filter(one -> whole(field, one).equals(Optional.of(length)))
                .filter(one -> isReadable(field.content().type(), one))
                .filter(one -> !converter.isOutOfRange(field.content().type(), one)).findFirst();
    }

    /**
     * Tells whether a reader of the content gets a value from some bits. Its type can differ from the one of the
     * header, and its transformation can exceed 64 bits.
     *
     * @param type type of the field of the content
     * @param found the bits
     * @return false if the reader would refuse the message
     */
    private boolean isReadable(ResolvedType type, long found) {
        try {
            description.value(type, found);
            return true;
        } catch (CodecFailure _) {
            return false;
        }
    }

    /**
     * Reads a field as the total length does.
     *
     * @param field the field
     * @param found its bits in the content
     * @return the value, or empty if it is not an integer: a reader refuses a float, even if it is whole (ADR 0033)
     */
    private Optional<Long> whole(LengthPlan.LengthField field, long found) {
        Object value = new HeaderView(description).read(field.content(), field.header(), found);
        return value instanceof Long number ? Optional.of(number) : Optional.empty();
    }

    /**
     * Calculates the total length, exactly as a reader does.
     *
     * @return the length, or -1 if a reader would refuse it
     */
    private long sum() {
        try {
            return plan.sum().calculate(name -> seen[plan.ranks().get(FieldNames.nameOf(name))]);
        } catch (ArithmeticException _) {
            return -1;
        }
    }

    /**
     * Chooses the field that a failure names.
     *
     * @return the first field that the length depends on, otherwise the first one
     */
    private int blamed() {
        for (int rank = 0; rank < bits.length; rank++) {
            if (plan.fields().get(rank).factor() != 0) {
                return rank;
            }
        }
        return 0;
    }

    /**
     * Creates the failure of a length that no value gives.
     *
     * @param rank rank of the field
     * @param size size of the message in bytes
     * @return the failure, to be thrown
     */
    private CodecFailure impossible(int rank, long size) {
        return inconsistent(rank, "no value of this field gives the total length, which is " + size + " bytes");
    }

    /**
     * Creates the failure of a wrong length.
     *
     * @param rank rank of the field
     * @param text explanation
     * @return the failure, to be thrown
     */
    private CodecFailure inconsistent(int rank, String text) {
        return CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT, text).key(key(rank)).build();
    }

    /**
     * Key of a field.
     *
     * @param rank rank of the field
     * @return the key of the map that gives it
     */
    private String key(int rank) {
        LengthPlan.LengthField field = plan.fields().get(rank);
        return field.isIdentifier() ? ReservedKeys.IDENTIFIER : field.content().key();
    }
}
