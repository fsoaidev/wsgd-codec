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
package io.github.fsoaidev.wsgdcodec.internal.evaluator;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.internal.converter.NumberConverter;
import io.github.fsoaidev.wsgdcodec.internal.converter.NumberEncoder;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Transformation of a field by an expression, {@code tei} or {@code tef}, in both directions (ADR 0034). It keeps the
 * values that the expression sees at the place of the field. Used by one thread.
 */
public final class Transformation {

    /** Name of the raw value in the expression. */
    private static final String RAW = "this";

    /** Largest size of a field whose raw values are tried one after the other (ADR 0033). */
    private static final int LARGEST_TRIED = 6;

    /** The raw value. */
    private final Raw raw = new Raw();

    /** The expression. */
    private final Calculation calculation;

    /** True for {@code tef}, which gives a float. */
    private final boolean isFloat;

    /** Raw value being transformed. It changes, so the calculation follows it as it follows a length. */
    private static final class Raw implements Pending {

        /** The value. */
        private Number value = 0L;

        /** Number of changes. */
        private long version;

        /**
         * Changes the value.
         *
         * @param changed the new value
         */
        void change(Number changed) {
            value = changed;
            version++;
        }

        /**
         * Gives the raw value.
         *
         * @return the value
         */
        @Override
        public Object suppose() {
            return value;
        }

        /**
         * Has no effect: the raw value is the one of the message.
         */
        @Override
        public void rely() {
            // It is always right.
        }

        /**
         * Gives what this value depends on.
         *
         * @return itself
         */
        @Override
        public Set<Pending> lengths() {
            return Set.of(this);
        }

        /**
         * Tells how many calculations give it.
         *
         * @return 0
         */
        @Override
        public int depth() {
            return 0;
        }

        /**
         * Tells when it changed for the last time.
         *
         * @return a number that grows
         */
        @Override
        public long version() {
            return version;
        }
    }

    /**
     * Raw values that give a value.
     *
     * @param raws the raw values
     * @param isComplete false if others may give it
     */
    public record Candidates(List<Number> raws, boolean isComplete) {

        /** Copies the list. */
        public Candidates {
            raws = List.copyOf(raws);
        }
    }

    /**
     * Prepares the transformation of a field.
     *
     * @param description what the messages of the description share
     * @param specifications specifications of the field, which hold an expression
     * @param behind gives what an expression sees behind a name, or {@code null}
     * @param limits counts the work
     */
    Transformation(
            PreparedDescription description, Specifications specifications,
            Function<Expression.Reference, Map.Entry<String, Object>> behind, LimitGuard limits) {
        isFloat = specifications.floatExpression().isPresent();
        Expression expression = specifications.floatExpression().or(specifications::integerExpression).orElseThrow();
        calculation = new Calculation(description, expression, Optional.empty(), raw, name -> {
            if (isRaw(name)) {
                return Map.entry(RAW, raw);
            }
            if (name.segments().stream().flatMap(segment -> segment.indexes().stream())
                    .flatMap(index -> FieldNames.in(index).stream()).anyMatch(Transformation::isRaw)) {
                throw Unsupported.construct("an index that depends on 'this'");
            }
            return behind.apply(name);
        }, limits);
    }

    /**
     * Tells whether a field has such a transformation.
     *
     * @param specifications its specifications
     * @return true if it has
     */
    static boolean isIn(Specifications specifications) {
        return specifications.integerExpression().isPresent() || specifications.floatExpression().isPresent();
    }

    /**
     * Tells whether a name is the one of the raw value.
     *
     * @param name the name
     * @return true if it is
     */
    private static boolean isRaw(Expression.Reference name) {
        return name.segments().size() == 1 && RAW.equals(name.segments().getFirst().name());
    }

    /**
     * Transforms a raw value.
     *
     * @param value the raw value: an integer for an integer type, a float otherwise
     * @return the value of the field: a {@code Long} for {@code tei}, a {@code Double} for {@code tef}
     */
    Number apply(Number value) {
        raw.change(value);
        // First: another field that the expression uses must be right in the end.
        calculation.rely();
        Object result = FieldValue.raw(calculation.suppose());
        if (isFloat ? result instanceof Double : result instanceof Long) {
            return (Number) result;
        }
        throw Operations.noResult(isFloat ? "the transformation 'tef' must give a float"
                : "the transformation 'tei' must give an integer", calculation.expression().location());
    }

    /**
     * Finds the raw value to write for a value of the map (FR-ENC-008).
     *
     * @param type type of the field
     * @param value value of the map
     * @param isNoStatement tells whether a reader takes a raw value for the no-statement one
     * @return the raw value
     */
    public Number rawValue(BasicType type, Object value, Predicate<Number> isNoStatement) {
        Number wanted = NumberEncoder.wanted(value, !isFloat);
        boolean isFinite = !(wanted instanceof Double number) || Double.isFinite(number);
        // A part can be calculated to know whether it is a float.
        raw.change(type.isInteger() ? (Number) 0L : (Number) 0.0);
        Optional<BigDecimal> linear = isFinite ? LinearInverse.solve(
                calculation, raw, NumberEncoder.exact(wanted), !type.isInteger()) : Optional.empty();
        if (linear.isPresent()) {
            Number nearest = NumberEncoder.nearestRaw(type, linear.get(), wanted, !isFloat, this::applied);
            if (applyOrNull(nearest) == null) {
                throw noRawValue();
            }
            return nearest;
        }
        if (!isFinite && !type.isInteger()) {
            // The sign can change on the way.
            for (double infinite : new double[] {wanted.doubleValue(), -wanted.doubleValue()}) {
                if (Double.compare(applied(infinite), wanted.doubleValue()) == 0) {
                    return infinite;
                }
            }
        }
        if (!isFloat && ((BigInteger) wanted).bitLength() >= Long.SIZE) {
            throw noRawValue();
        }
        Candidates candidates = candidates(type, isFloat
                ? PlainValues.comparable(wanted.doubleValue()) : (Object) wanted.longValue());
        List<Number> found = candidates.raws().stream().filter(one -> !isNoStatement.test(one)).toList();
        if (!candidates.isComplete() || found.size() > 1) {
            throw CodecFailure.because(ErrorCode.NOT_ENCODABLE,
                    "several raw values may give this value: the transformation of the field cannot be undone").build();
        }
        if (found.isEmpty()) {
            throw noRawValue();
        }
        return found.getFirst();
    }

    /**
     * Creates the failure of a value that no raw value gives.
     *
     * @return the failure, to be thrown
     */
    private static CodecFailure noRawValue() {
        return CodecFailure.because(ErrorCode.VALUE_DOES_NOT_FIT, "no raw value of the field gives this value").build();
    }

    /**
     * Transforms a raw value, to compare results.
     *
     * @param value the raw value
     * @return the result, or NaN if a reader gets none
     */
    private double applied(Number value) {
        Number result = applyOrNull(value);
        return result == null ? Double.NaN : result.doubleValue();
    }

    /**
     * Transforms a raw value, if a reader can.
     *
     * @param value the raw value
     * @return the result, or {@code null}
     */
    private Number applyOrNull(Number value) {
        try {
            return apply(value);
        } catch (CodecFailure failure) {
            if (!Inverse.hasNoResult(failure)) {
                throw failure;
            }
            return null;
        }
    }

    /**
     * Finds the raw values that give exactly a value.
     *
     * @param type type of the field
     * @param wanted the value: a {@code Long}, or a {@code Double} that is not whole
     * @return the raw values that the type can hold
     */
    public Candidates candidates(BasicType type, Object wanted) {
        Inverse.Solutions solutions = calculation.lengths().contains(raw)
                ? Inverse.solve(calculation, raw, wanted) : new Inverse.Solutions(List.of(), false);
        List<Object> tried = solutions.values();
        boolean isComplete = solutions.isComplete();
        if (!isComplete && type.isInteger() && type.bits() <= LARGEST_TRIED) {
            tried = new ArrayList<>();
            for (long bits = 0; bits < 1L << type.bits(); bits++) {
                tried.add(NumberConverter.rawValue(type, bits));
            }
            isComplete = true;
        }
        Set<Number> found = new LinkedHashSet<>();
        for (Object one : tried) {
            Number candidate = type.isInteger() ? (Number) one : (Number) ((Number) one).doubleValue();
            if (NumberConverter.canHold(type, candidate)) {
                Number result = applyOrNull(type.isInteger() ? (Number) candidate.longValue() : candidate);
                if (result != null && PlainValues.comparable(result).equals(wanted)) {
                    found.add(type.isInteger() ? (Number) candidate.longValue() : candidate);
                }
            }
        }
        return new Candidates(new ArrayList<>(found), isComplete);
    }
}
