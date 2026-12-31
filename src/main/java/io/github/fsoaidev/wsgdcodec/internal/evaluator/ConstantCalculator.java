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
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.internal.converter.EnumConverter;
import io.github.fsoaidev.wsgdcodec.internal.converter.NumberConverter;
import io.github.fsoaidev.wsgdcodec.internal.converter.TextConverter;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.ConstantDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.FieldType;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications.Bound;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Consumer;

/**
 * Calculates once, right after the loading, the expressions that use no field (ADR 0029). The results take the place
 * of the expressions, so that a wrong description is refused before any message (FR-DSC-010, FR-DEC-026). Used once.
 */
public final class ConstantCalculator {

    /** Finds the types. */
    private final TypeResolver types;

    /** Knows the bounds of the enums. */
    private final EnumConverter enums;

    /** Knows what the texts can hold. */
    private final TextConverter texts;

    /** Receives the diagnostics. */
    private final Consumer<Diagnostic> diagnostics;

    /** Values of the constants, by name. Those that cannot be calculated are missing. */
    private final Map<String, Object> constants = new HashMap<>();

    /** Calculates the expressions. */
    private final ExpressionEvaluator evaluator;

    /**
     * Prepares the calculations.
     *
     * @param description the description
     * @param options limits of the application
     * @param diagnostics receives the diagnostics
     */
    private ConstantCalculator(Description description, CodecOptions options, Consumer<Diagnostic> diagnostics) {
        this.types = new TypeResolver(description.types());
        this.enums = new EnumConverter(description.types().values());
        this.texts = new TextConverter(options.stringCharset());
        this.diagnostics = diagnostics;
        PlainValues members = new PlainValues(types, enums);
        this.evaluator = new ExpressionEvaluator(
                // If a member and a constant have the same name, it stands for the member (AMB-65).
                name -> members.member(name)
                        .or(() -> Optional.ofNullable(constants.get(name))),
                (_, _) -> {
                    throw new IllegalStateException("this expression uses a field");
                },
                new LimitGuard(options));
    }

    /**
     * Calculates the expressions of a description that use no field.
     *
     * @param description the description
     * @param options limits of the application
     * @param diagnostics receives a warning for each constant value that cannot be calculated
     * @return the same description, with the results
     */
    public static Description calculate(
            Description description, CodecOptions options, Consumer<Diagnostic> diagnostics) {
        ConstantCalculator calculator = new ConstantCalculator(description, options, diagnostics);
        // First, since the other expressions use them.
        Map<String, ConstantDefinition> constants = calculator.constants(description.constants());
        CalculatedModel model = new CalculatedModel(calculator);
        return new Description(description.protocol(), model.layout(description.message()), description.byteOrder(),
                model.types(description.types()), model.functions(description.functions()), constants,
                description.usedNames());
    }

    /**
     * Calculates the constants, in the order of the text: each one uses only those that precede it (AMB-33).
     *
     * @param definitions the constants
     * @return the same, with their values
     */
    private Map<String, ConstantDefinition> constants(Map<String, ConstantDefinition> definitions) {
        Map<String, ConstantDefinition> calculated = new LinkedHashMap<>();
        for (ConstantDefinition one : definitions.values()) {
            SourceLocation location = one.value().location();
            Expression value = known(one.value());
            Optional<Object> result = plain(value);
            if (result.isPresent()) {
                Object fitted = AssignedValues.fit(types.find(one.type()), result.get(), enums)
                        .filter(fit -> isBooleanOrOther(types.find(one.type()), fit)).orElseThrow(() ->
                        invalid(ErrorCode.INVALID_DEFINITION, "the value does not fit the type of the constant",
                                location));
                constants.put(one.name(), fitted);
                value = literal(fitted, location);
            }
            calculated.put(one.name(), new ConstantDefinition(one.name(), one.type(), value, one.location()));
        }
        return calculated;
    }

    /**
     * Tells whether a value suits a boolean. A variable accepts others, with a remark that a constant cannot have.
     *
     * @param type any type
     * @param value a value that fits the type
     * @return false for a boolean that is neither 0 nor 1
     */
    private static boolean isBooleanOrOther(ResolvedType type, Object value) {
        boolean isBoolean = type.basic().filter(one -> one.kind() == BasicType.Kind.BOOLEAN).isPresent();
        return !isBoolean || value.equals(0L) || value.equals(1L);
    }

    /**
     * Calculates an expression, if it uses no field. Nothing is said if the library cannot do it: the loader reports
     * what holds this expression.
     *
     * @param expression the expression
     * @return its value, or the same expression
     */
    Expression value(Expression expression) {
        return FieldNames.in(expression).isEmpty() ? calculate(expression).orElse(expression) : expression;
    }

    /**
     * Calculates an expression that must be known before any message, and reports the one that the library cannot
     * calculate. An expression that uses a field is left as it is: the loader reports it.
     *
     * @param expression the expression
     * @return its value, or the same expression
     */
    Expression known(Expression expression) {
        if (!FieldNames.in(expression).isEmpty()) {
            return expression;
        }
        Optional<Expression> result = calculate(expression);
        if (result.isEmpty()) {
            diagnostics.accept(new Diagnostic(DiagnosticCode.UNSUPPORTED_CONSTRUCT,
                    "this value cannot be calculated: an operation that needs it will fail",
                    Optional.of(expression.location()), Optional.empty(), OptionalLong.empty()));
        }
        return result.orElse(expression);
    }

    /**
     * Tells whether a type is a basic one, once its aliases are followed.
     *
     * @param type its name
     * @return true if it is
     */
    boolean isBasic(String type) {
        return types.find(type).basic().isPresent();
    }

    /**
     * Calculates and checks the specifications of a type.
     *
     * @param type the type that has them
     * @return the same, with their values
     */
    Specifications specifications(FieldType.Named type) {
        Specifications given = type.specifications();
        List<Bound> bounds = new ArrayList<>();
        for (Bound bound : given.bounds()) {
            bounds.add(new Bound(bound.isMinimum(),
                    number(bound.isMinimum() ? "min" : "max", Optional.of(bound.value())).orElseThrow()));
        }
        Optional<Expression> quantum = number("q", given.quantum());
        if (quantum.flatMap(ConstantCalculator::plain).filter(one -> ((Number) one).doubleValue() == 0).isPresent()) {
            throw invalid(ErrorCode.INVALID_DEFINITION, "a quantum cannot be zero", quantum.get().location());
        }
        return new Specifications(noStatement(type, given.noStatement()), quantum, number("o", given.offset()),
                given.integerExpression().map(this::value), given.floatExpression().map(this::value), bounds,
                given.byteOrder(), given.decoder());
    }

    /**
     * Calculates a specification that must be a number.
     *
     * @param name name of the specification
     * @param expression its value, if it is given
     * @return the same, calculated
     */
    private Optional<Expression> number(String name, Optional<Expression> expression) {
        if (expression.isEmpty()) {
            return expression;
        }
        Expression value = known(expression.get());
        if (value instanceof Expression.TextValue) {
            throw invalid(ErrorCode.INVALID_DEFINITION, "'" + name + "' needs a number", value.location());
        }
        return Optional.of(value);
    }

    /**
     * Calculates a no-statement value, and checks its kind (FR-DSC-010). One that no field can hold is accepted, and
     * reported: it is never found (AMB-07).
     *
     * @param type the type of the field
     * @param expression the value, if it is given
     * @return the same, calculated
     */
    private Optional<Expression> noStatement(FieldType.Named type, Optional<Expression> expression) {
        if (expression.isEmpty()) {
            return expression;
        }
        Expression value = known(expression.get());
        // The loader accepts integers, floats and texts only.
        ResolvedType resolved = types.find(type.name()).with(type.argument(), ResolvedType.NONE);
        BasicType basic = resolved.basic().orElseThrow();
        Optional<Object> plain = plain(value);
        if (plain.isPresent()) {
            if (plain.get() instanceof String == basic.isNumber()) {
                throw invalid(ErrorCode.INVALID_NO_STATEMENT, "the value of 'ns' does not suit the type",
                        value.location());
            }
            boolean isPossible = plain.get() instanceof Number number
                    ? NumberConverter.canHold(basic, number) : texts.canHold((String) plain.get(), sizeOf(resolved));
            if (!isPossible) {
                diagnostics.accept(new Diagnostic(DiagnosticCode.IGNORED_SPECIFICATION,
                        "'ns' has no effect: this field never has this value", Optional.of(value.location()),
                        Optional.empty(), OptionalLong.empty()));
            }
        }
        return Optional.of(value);
    }

    /**
     * Finds the size of a text that is known before any message.
     *
     * @param type type of the text
     * @return the size in bytes, or empty if it has none, or if it must be calculated
     */
    private static OptionalLong sizeOf(ResolvedType type) {
        return type.argument().flatMap(Extent::value).orElse(null) instanceof Expression.IntegerValue size
                ? OptionalLong.of(size.value()) : OptionalLong.empty();
    }

    /**
     * Calculates an expression that uses no field.
     *
     * @param expression the expression
     * @return its value, or empty if it needs what the library does not handle (FR-DSC-006)
     */
    private Optional<Expression> calculate(Expression expression) {
        try {
            return Optional.of(literal(evaluator.evaluate(expression), expression.location()));
        } catch (CodecFailure failure) {
            if (failure.code() == ErrorCode.UNSUPPORTED_CONSTRUCT) {
                return Optional.empty();
            }
            throw failure;
        }
    }

    /**
     * Writes a value as an expression.
     *
     * @param value a {@code Long}, a {@code Double} or a {@code String}
     * @param location its place
     * @return the expression
     */
    private static Expression literal(Object value, SourceLocation location) {
        return switch (value) {
            case Long number -> new Expression.IntegerValue(number, location);
            case Double number -> new Expression.FloatValue(number, location);
            default -> new Expression.TextValue((String) value, location);
        };
    }

    /**
     * Reads a value that is already calculated.
     *
     * @param expression the expression
     * @return a {@code Long}, a {@code Double} or a {@code String}, or empty for another expression
     */
    private static Optional<Object> plain(Expression expression) {
        return switch (expression) {
            case Expression.IntegerValue number -> Optional.of(number.value());
            case Expression.FloatValue number -> Optional.of(number.value());
            case Expression.TextValue text -> Optional.of(text.content());
            default -> Optional.empty();
        };
    }

    /**
     * Creates the failure of a wrong definition.
     *
     * @param code its code
     * @param text explanation
     * @param location its place
     * @return the failure, to be thrown
     */
    private static CodecFailure invalid(ErrorCode code, String text, SourceLocation location) {
        return CodecFailure.because(code, text).location(location).build();
    }
}
