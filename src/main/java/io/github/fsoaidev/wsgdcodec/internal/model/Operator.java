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
    POWER("**", 1, true),

    /** Written {@code *}. */
    MULTIPLY("*", 4, false),

    /** Written {@code /}. */
    DIVIDE("/", 3, false),

    /** Written {@code %}. */
    REMAINDER("%", 2, false),

    /** Written {@code +}. */
    PLUS("+", 5, false),

    /** Written {@code -}. */
    MINUS("-", 5, false),

    /** Written {@code <<}. */
    SHIFT_LEFT("<<", 13, true),

    /** Written {@code >>}. */
    SHIFT_RIGHT(">>", 12, true),

    /** Written {@code <}. */
    LESS("<", 7, true),

    /** Written {@code <=}. */
    LESS_OR_EQUAL("<=", 9, true),

    /** Written {@code >}. */
    GREATER(">", 6, true),

    /** Written {@code >=}. */
    GREATER_OR_EQUAL(">=", 8, true),

    /** Written {@code ==}. */
    EQUAL("==", 11, true),

    /** Written {@code !=}. */
    NOT_EQUAL("!=", 10, true),

    /** Written {@code &}. */
    BIT_AND("&", 16, false),

    /** Written {@code ^}. */
    BIT_XOR("^", 14, false),

    /** Written {@code |}. */
    BIT_OR("|", 15, false),

    /** Written {@code &&}. */
    AND_THEN("&&", 18, false),

    /** Written {@code ||}. */
    OR_ELSE("||", 17, false),

    /** Written {@code ~}. */
    BIT_NOT("~", 0, true),

    /** Written {@code !}. */
    NOT("!", 0, true);

    /** Operators by their text. */
    private static final Map<String, Operator> BY_SYMBOL =
            Arrays.stream(values()).collect(Collectors.toUnmodifiableMap(one -> one.symbol, Function.identity()));

    /** Text of the operator. */
    private final String symbol;

    /** Priority. */
    private final int priority;

    /** True if several of them group from the right. */
    private final boolean isFromRight;

    /**
     * Creates a constant.
     *
     * @param symbol text of the operator
     * @param priority priority, as observed in WSGD: not that of the C language (AMB-11)
     * @param isFromRight true if several of them group from the right
     */
    Operator(String symbol, int priority, boolean isFromRight) {
        this.symbol = symbol;
        this.priority = priority;
        this.isFromRight = isFromRight;
    }

    /**
     * Tells how several operators of this priority group.
     *
     * @return true if {@code a op b op c} is {@code a op (b op c)}
     */
    public boolean isFromRight() {
        return isFromRight;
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
