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

import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Operator of an expression.
 */
public enum Operator {

    /** Written {@code **}. */
    POWER("**", 1),

    /** Written {@code *}. */
    MULTIPLY("*", 2),

    /** Written {@code /}. */
    DIVIDE("/", 2),

    /** Written {@code %}. */
    REMAINDER("%", 2),

    /** Written {@code +}. */
    PLUS("+", 3),

    /** Written {@code -}. */
    MINUS("-", 3),

    /** Written {@code <<}. */
    SHIFT_LEFT("<<", 4),

    /** Written {@code >>}. */
    SHIFT_RIGHT(">>", 4),

    /** Written {@code <}. */
    LESS("<", 5),

    /** Written {@code <=}. */
    LESS_OR_EQUAL("<=", 5),

    /** Written {@code >}. */
    GREATER(">", 5),

    /** Written {@code >=}. */
    GREATER_OR_EQUAL(">=", 5),

    /** Written {@code ==}. */
    EQUAL("==", 6),

    /** Written {@code !=}. */
    NOT_EQUAL("!=", 6),

    /** Written {@code &}. */
    BIT_AND("&", 7),

    /** Written {@code ^}. */
    BIT_XOR("^", 8),

    /** Written {@code |}. */
    BIT_OR("|", 9),

    /** Written {@code &&}. */
    AND_THEN("&&", 10),

    /** Written {@code ||}. */
    OR_ELSE("||", 11),

    /** Written {@code ~}. */
    BIT_NOT("~", 0),

    /** Written {@code !}. */
    NOT("!", 0);

    /** Operators by their text. */
    private static final Map<String, Operator> BY_SYMBOL =
            Arrays.stream(values()).collect(Collectors.toUnmodifiableMap(one -> one.symbol, Function.identity()));

    /** Text of the operator. */
    private final String symbol;

    /** Priority. */
    private final int priority;

    /**
     * Creates a constant.
     *
     * @param symbol text of the operator
     * @param priority priority, as in the C language (AMB-11)
     */
    Operator(String symbol, int priority) {
        this.symbol = symbol;
        this.priority = priority;
    }

    /**
     * Priority between two operands. A lower number binds tighter.
     *
     * @return the priority; signs give 0, since they have one operand
     */
    public int priority() {
        return priority;
    }

    /**
     * Text of the operator.
     *
     * @return the text, as a description writes it
     */
    public String symbol() {
        return symbol;
    }

    /**
     * Finds an operator.
     *
     * @param symbol text accepted by the grammar
     * @return the operator
     */
    public static Operator of(String symbol) {
        return BY_SYMBOL.get(symbol);
    }
}
