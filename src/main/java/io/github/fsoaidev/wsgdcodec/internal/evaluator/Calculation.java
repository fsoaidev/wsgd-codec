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

import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Value calculated from lengths that are not certain yet. It keeps what its expression sees, so it can be calculated
 * again, and followed back to the lengths (ADR 0018). Used by one thread.
 */
final class Calculation implements Pending {

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** The expression. */
    private final Expression expression;

    /** Type of the variable that receives the result, if there is one. */
    private final Optional<ResolvedType> type;

    /** Values that the expression can use, by name. */
    private final Map<String, Object> names = new HashMap<>();

    /** Lengths that it depends on. */
    private final Set<Pending> lengths = new LinkedHashSet<>();

    /** Value that changes apart from the lengths, or {@code null}. */
    private final Pending own;

    /** One of the other lengths, or {@code null}: they all have the same version. */
    private final Pending shared;

    /** Calculates the expression. */
    private final ExpressionEvaluator evaluator;

    /** Number of calculations that lead to it. */
    private final int depth;

    /** Last result, or {@code null}. */
    private Object value;

    /** Failure of the last calculation, or {@code null}. */
    private CodecFailure failure;

    /** Uncertain values that the last calculation used. */
    private List<Pending> used = new ArrayList<>();

    /** Version of the lengths at the last calculation, or -1. */
    private long calculatedAt = -1;

    /** Version of the lengths when something relied on the result for the last time, or -1. */
    private long reliedAt = -1;

    /**
     * Keeps a calculation.
     *
     * @param description what the messages of the description share
     * @param expression the expression
     * @param type type of the variable that receives the result, if there is one
     * @param own value that changes apart from the lengths, or {@code null}
     * @param seen gives what the expression sees behind a name, or {@code null}
     * @param limits counts the work
     */
    Calculation(
            PreparedDescription description, Expression expression, Optional<ResolvedType> type, Pending own,
            Function<Expression.Reference, Map.Entry<String, Object>> seen, LimitGuard limits) {
        this.description = description;
        this.expression = expression;
        this.type = type;
        this.own = own;
        this.evaluator = description.evaluator(this::value, limits);
        int deepest = 0;
        for (Expression.Reference reference : FieldNames.in(expression)) {
            limits.countStep(0);
            Map.Entry<String, Object> found = seen.apply(reference);
            if (found != null) {
                names.put(found.getKey(), found.getValue());
                if (found.getValue() instanceof Pending pending) {
                    limits.countSteps(pending.lengths().size());
                    lengths.addAll(pending.lengths());
                    deepest = Math.max(deepest, pending.depth());
                }
            }
        }
        this.depth = deepest + 1;
        this.shared = lengths.stream().filter(one -> one != own).findFirst().orElse(null);
    }

    /**
     * The expression.
     *
     * @return the expression
     */
    Expression expression() {
        return expression;
    }

    /**
     * Type of the variable that receives the result.
     *
     * @return the type, or empty
     */
    Optional<ResolvedType> type() {
        return type;
    }

    /**
     * Gives what the expression sees behind a name.
     *
     * @param reference the name
     * @return the value, which can be uncertain, or {@code null} if there is none
     */
    Object behind(Expression.Reference reference) {
        try {
            return names.get(evaluator.nameOf(reference));
        } catch (CodecFailure _) {
            // An index has no value: it matters only if the calculation reaches this name.
            return null;
        }
    }

    /**
     * Calculates a part of the expression.
     *
     * @param part the part
     * @return a {@code Long}, a {@code Double} or a {@code String}
     */
    Object calculate(Expression part) {
        return evaluator.evaluate(part);
    }

    /**
     * Gives a value to the expression.
     *
     * @param reference the name, as it is written
     * @param name the same, with its indexes calculated
     * @return the value
     */
    private Object value(Expression.Reference reference, String name) {
        Object content = names.get(name);
        if (content == null) {
            throw MessageValues.missing(reference);
        }
        if (content instanceof Pending pending) {
            used.add(pending);
            return pending.suppose();
        }
        return MessageValues.usable(content, reference);
    }

    /**
     * Gives the value known at this point. Fails if there is none.
     *
     * @return the value, as the expressions see it
     */
    @Override
    public Object suppose() {
        long version = version();
        if (calculatedAt != version) {
            calculatedAt = version;
            value = null;
            failure = null;
            used = new ArrayList<>();
            try {
                value = type.isPresent() ? description.assigned(type.get(), evaluator.copy(expression),
                        expression.location()).seen() : evaluator.copy(expression);
            } catch (CodecFailure found) {
                failure = found;
            }
        }
        if (failure != null) {
            throw failure;
        }
        return value;
    }

    /** Notes that the content of the message depends on the value known at this point. */
    @Override
    public void rely() {
        suppose();
        if (reliedAt != calculatedAt) {
            reliedAt = calculatedAt;
            // Copied: relying on a value can calculate it again.
            List.copyOf(used).forEach(Pending::rely);
        }
    }

    /**
     * Gives the lengths that this value comes from.
     *
     * @return the lengths
     */
    @Override
    public Set<Pending> lengths() {
        return Collections.unmodifiableSet(lengths);
    }

    /**
     * Tells how many calculations lead from a length to this value.
     *
     * @return the number
     */
    @Override
    public int depth() {
        return depth;
    }

    /**
     * Tells when a length, or the value of its own, changed for the last time.
     *
     * @return a number that grows
     */
    @Override
    public long version() {
        // Both only grow, so the sum tells each change. An expression without any length never changes.
        return (shared == null ? 0 : shared.version()) + (own == null ? 0 : own.version());
    }
}
