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

import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression.Choice;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression.Link;
import io.github.fsoaidev.wsgdcodec.internal.model.Operator;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Calculates expressions, by the rules of ADR 0028. Used by one thread.
 *
 * <p>Each value and each operator counts for one step. The stack is used only as deep as the parentheses of the text
 * are nested, which a limit bounds when the text is read (QR-SEC-002).
 */
public final class ExpressionEvaluator {

    /** Number of characters of a name that count for one more step. */
    private static final int CHARACTERS_PER_STEP = 10;

    /** Gives the values of the constants, and of the members of enums. */
    private final Function<String, Optional<Object>> constants;

    /** Gives the values of the fields and of the variables. */
    private final BiFunction<Expression.Reference, String, Object> fields;

    /** Counts the work. */
    private final LimitGuard limits;

    /**
     * Prepares calculations.
     *
     * @param constants gives the value of a full name with {@code ::}, or nothing if it has none
     * @param fields gives the value of a field or of a variable, from its name as it is written, and from the same
     *     with its indexes calculated; or fails
     * @param limits counts the work
     */
    ExpressionEvaluator(
            Function<String, Optional<Object>> constants,
            BiFunction<Expression.Reference, String, Object> fields, LimitGuard limits) {
        this.constants = constants;
        this.fields = fields;
        this.limits = limits;
    }

    /**
     * Calculates an expression.
     *
     * @param expression the expression
     * @return a {@code Long}, a {@code Double} or a {@code String}
     */
    Object evaluate(Expression expression) {
        return NoStatement.raw(copy(expression));
    }

    /**
     * Calculates an expression for a variable. A field alone, or chosen by a condition, keeps its mark if it means
     * "not provided" (AMB-16).
     *
     * @param expression the expression
     * @return a {@code Long}, a {@code Double}, a {@code String} or a {@link NoStatement}
     */
    Object copy(Expression expression) {
        return switch (expression) {
            case Expression.Signed signed -> signed(signed);
            case Expression.Chain chain -> chain(chain);
            case Expression.Conditional conditional -> conditional(conditional);
            default -> value(expression);
        };
    }

    /**
     * Gives a value that has no operator.
     *
     * @param expression the value
     * @return a {@code Long}, a {@code Double}, a {@code String} or a {@link NoStatement}
     */
    private Object value(Expression expression) {
        limits.countStep(0);
        return switch (expression) {
            case Expression.IntegerValue number -> (Object) number.value();
            case Expression.FloatValue number -> number.value();
            case Expression.TextValue text -> counted(text.content());
            case Expression.ConstantName name -> counted(constants.apply(name.name()).orElseThrow(() ->
                    Unsupported.because("the calculation of this constant").location(name.location()).build()));
            case Expression.Reference field -> counted(fields.apply(field, nameOf(field)));
            case Expression.Call call ->
                    throw Unsupported.because("a function").location(call.location()).build();
            case Expression.Signed _, Expression.Chain _, Expression.Conditional _ ->
                    throw new IllegalArgumentException("not a plain value");
        };
    }

    /**
     * Tells whether a condition holds.
     *
     * @param condition the condition
     * @return true if its value is a number other than 0
     */
    boolean holds(Expression condition) {
        return Operations.isTrue(evaluate(condition), condition.location());
    }

    /**
     * Writes a name, with its indexes calculated.
     *
     * @param reference the name
     * @return the same name, as the keys write it
     */
    String nameOf(Expression.Reference reference) {
        StringBuilder name = new StringBuilder();
        for (Expression.Segment segment : reference.segments()) {
            FieldNames.append(name, segment.name());
            for (Expression index : segment.indexes()) {
                if (!(PlainValues.comparable(evaluate(index)) instanceof Long number) || number < 0) {
                    throw Operations.noResult("an index must be an integer, not negative", index.location());
                }
                name.append('[').append(number.longValue()).append(']');
            }
        }
        // The value itself counts for one step.
        limits.countSteps(name.length() / CHARACTERS_PER_STEP);
        return name.toString();
    }

    /**
     * Counts a text, and refuses it if it is too long.
     *
     * @param value any value
     * @return the same value
     */
    private Object counted(Object value) {
        if (NoStatement.raw(value) instanceof String text) {
            limits.countText(text.length());
        }
        return value;
    }

    /**
     * Applies signs and negations, the nearest to the value first.
     *
     * @param signed the value with its signs
     * @return the result
     */
    private Object signed(Expression.Signed signed) {
        Object value = evaluate(signed.operand());
        for (Operator sign : signed.signs().reversed()) {
            limits.countStep(0);
            value = Operations.unary(sign, value, signed.operand().location());
        }
        return value;
    }

    /**
     * Applies operators of one priority.
     *
     * @param chain the values and the operators
     * @return the result
     */
    private Object chain(Expression.Chain chain) {
        Operator kind = chain.links().getFirst().operator();
        if (kind == Operator.AND_THEN || kind == Operator.OR_ELSE) {
            return logical(chain, kind == Operator.OR_ELSE);
        }
        if (kind.isFromRight()) {
            return fromRight(chain);
        }
        Object result = evaluate(chain.first());
        for (Link link : chain.links()) {
            limits.countStep(0);
            result = counted(Operations.binary(
                    link.operator(), result, evaluate(link.operand()), link.operand().location()));
        }
        return result;
    }

    /**
     * Applies {@code &&} or {@code ||}: stops at the first value that gives the result.
     *
     * @param chain the values
     * @param decisive value that gives the result alone: true for {@code ||}
     * @return 1 or 0
     */
    private Object logical(Expression.Chain chain, boolean decisive) {
        boolean result = holds(chain.first());
        for (Link link : chain.links()) {
            if (result == decisive) {
                break;
            }
            limits.countStep(0);
            result = holds(link.operand());
        }
        return Operations.number(result);
    }

    /**
     * Applies operators that group from the right (AMB-11, AMB-27). The values are calculated from the left.
     *
     * @param chain the values
     * @return the result
     */
    private Object fromRight(Expression.Chain chain) {
        List<Object> values = new ArrayList<>();
        values.add(evaluate(chain.first()));
        for (Link link : chain.links()) {
            values.add(evaluate(link.operand()));
        }
        Object result = values.removeLast();
        for (Link link : chain.links().reversed()) {
            limits.countStep(0);
            result = Operations.binary(link.operator(), values.removeLast(), result, link.operand().location());
        }
        return result;
    }

    /**
     * Gives the value of the first condition that holds. The other values are not calculated.
     *
     * @param conditional the choice
     * @return the value
     */
    private Object conditional(Expression.Conditional conditional) {
        for (Choice choice : conditional.choices()) {
            limits.countStep(0);
            if (holds(choice.condition())) {
                return copy(choice.value());
            }
        }
        return copy(conditional.otherwise());
    }
}
