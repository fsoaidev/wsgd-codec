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
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.ConstantDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications.Range;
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
        this.diagnostics = diagnostics;
        PlainValues members = new PlainValues(types, enums);
        this.evaluator = new ExpressionEvaluator(
                name -> Optional.ofNullable(constants.get(name)).or(() -> members.member(name)),
                field -> {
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
                model.types(description.types()), model.functions(description.functions()), constants);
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
                Object fitted = AssignedValues.fit(types.find(one.type()), result.get(), enums).orElseThrow(() ->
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
     * Calculates an expression, if it uses no field. Nothing is said if the library cannot do it: the loader reports
     * what holds this expression.
     *
     * @param expression the expression
     * @return its value, or the same expression
     */
    Expression value(Expression expression) {
        return usesField(expression) ? expression : calculate(expression).orElse(expression);
    }

    /**
     * Calculates an expression that must be known before any message, and reports the one that the library cannot
     * calculate. An expression that uses a field is left as it is: the loader reports it.
     *
     * @param expression the expression
     * @return its value, or the same expression
     */
    Expression known(Expression expression) {
        if (usesField(expression)) {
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
     * Calculates and checks the specifications of a type.
     *
     * @param type name of the type that receives them
     * @param given the specifications
     * @return the same, with their values
     */
    Specifications specifications(String type, Specifications given) {
        List<Range> ranges = new ArrayList<>();
        for (Range range : given.ranges()) {
            ranges.add(new Range(number("min", range.minimum()), number("max", range.maximum())));
        }
        Optional<Expression> quantum = number("q", given.quantum());
        if (quantum.flatMap(ConstantCalculator::plain).filter(one -> ((Number) one).doubleValue() == 0).isPresent()) {
            throw invalid(ErrorCode.INVALID_DEFINITION, "a quantum cannot be zero", quantum.get().location());
        }
        return new Specifications(noStatement(type, given.noStatement()), quantum, number("o", given.offset()),
                given.integerExpression().map(this::value), given.floatExpression().map(this::value), ranges,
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
     * Calculates a no-statement value, and checks that a field can hold it (FR-DSC-010).
     *
     * @param type name of the type of the field
     * @param expression the value, if it is given
     * @return the same, calculated
     */
    private Optional<Expression> noStatement(String type, Optional<Expression> expression) {
        if (expression.isEmpty()) {
            return expression;
        }
        Expression value = known(expression.get());
        // The loader accepts integers and floats only.
        BasicType basic = types.find(type).basic().orElseThrow();
        boolean fits = switch (value) {
            case Expression.IntegerValue number -> !basic.isInteger() || basic.canHold(number.value());
            case Expression.FloatValue _ -> !basic.isInteger();
            case Expression.TextValue _ -> false;
            default -> true;
        };
        if (!fits) {
            throw invalid(ErrorCode.INVALID_NO_STATEMENT, "the value of 'ns' does not fit the type",
                    value.location());
        }
        return Optional.of(value);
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
     * Tells whether an expression uses a field or a variable.
     *
     * @param expression the expression
     * @return true if it does, even where its value would not need it
     */
    private static boolean usesField(Expression expression) {
        return switch (expression) {
            case Expression.IntegerValue _, Expression.FloatValue _, Expression.TextValue _,
                    Expression.ConstantName _ -> false;
            case Expression.Reference _ -> true;
            case Expression.Call call -> anyUsesField(call.arguments());
            case Expression.Signed signed -> usesField(signed.operand());
            case Expression.Chain chain -> {
                // A plain loop: a chain can be long, and expressions can be nested.
                boolean isUsed = usesField(chain.first());
                for (Expression.Link link : chain.links()) {
                    isUsed = isUsed || usesField(link.operand());
                }
                yield isUsed;
            }
            case Expression.Conditional conditional -> {
                boolean isUsed = usesField(conditional.otherwise());
                for (Expression.Choice choice : conditional.choices()) {
                    isUsed = isUsed || usesField(choice.condition()) || usesField(choice.value());
                }
                yield isUsed;
            }
        };
    }

    /**
     * Tells whether one of several expressions uses a field.
     *
     * @param expressions the expressions
     * @return true if one does
     */
    private static boolean anyUsesField(List<Expression> expressions) {
        boolean isUsed = false;
        for (Expression one : expressions) {
            isUsed = isUsed || usesField(one);
        }
        return isUsed;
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
            default -> new Expression.TextValue(Optional.of((String) value), location);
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
            case Expression.TextValue text -> text.content().map(Object.class::cast);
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
