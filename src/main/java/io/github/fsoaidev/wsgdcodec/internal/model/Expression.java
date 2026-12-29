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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import java.util.List;
import java.util.Optional;

/**
 * Expression of a description. A value that is already calculated is a number or a text.
 *
 * <p>Long expressions stay flat: {@code a + b + c} is one {@link Chain}, not a tree that leans on one side.
 */
public sealed interface Expression {

    /**
     * Place of the first word.
     *
     * @return the location
     */
    SourceLocation location();

    /**
     * Integer, with its sign if a minus precedes it directly.
     *
     * @param value the value
     * @param location place of the first word
     */
    record IntegerValue(long value, SourceLocation location) implements Expression {
    }

    /**
     * Number with a decimal point or an exponent.
     *
     * @param value the value
     * @param location place of the first word
     */
    record FloatValue(double value, SourceLocation location) implements Expression {
    }

    /**
     * Text.
     *
     * @param content the text, without its quotes; empty if it has an escape without meaning (AMB-24)
     * @param location place of the first word
     */
    record TextValue(Optional<String> content, SourceLocation location) implements Expression {
    }

    /**
     * Name with {@code ::}: a constant, or a member of an enum.
     *
     * @param name full name
     * @param location place of the first word
     */
    record ConstantName(String name, SourceLocation location) implements Expression {
    }

    /**
     * Name of a field or of a variable, full or partial (AMB-12).
     *
     * @param segments parts of the name, separated by dots
     * @param location place of the first word
     */
    record Reference(List<Segment> segments, SourceLocation location) implements Expression {

        /** Copies the list. */
        public Reference {
            segments = List.copyOf(segments);
        }
    }

    /**
     * Part of a reference.
     *
     * @param name the name
     * @param indexes indexes between brackets, usually none
     */
    record Segment(String name, List<Expression> indexes) {

        /** Copies the list. */
        public Segment {
            indexes = List.copyOf(indexes);
        }
    }

    /**
     * Call of a function.
     *
     * @param function name of the function, with dots for some built-in ones
     * @param arguments the arguments
     * @param location place of the first word
     */
    record Call(String function, List<Expression> arguments, SourceLocation location) implements Expression {

        /** Copies the list. */
        public Call {
            arguments = List.copyOf(arguments);
        }
    }

    /**
     * Value preceded by signs or negations.
     *
     * @param signs the operators, in the order of the text
     * @param operand the value
     * @param location place of the first word
     */
    record Signed(List<Operator> signs, Expression operand, SourceLocation location) implements Expression {

        /** Copies the list. */
        public Signed {
            signs = List.copyOf(signs);
        }
    }

    /**
     * Operators of one priority, applied from left to right. Several powers group from the right
     * (AMB-27).
     *
     * @param first first operand
     * @param links the operators, each with the operand on its right
     * @param location place of the first word
     */
    record Chain(Expression first, List<Link> links, SourceLocation location) implements Expression {

        /** Copies the list. */
        public Chain {
            links = List.copyOf(links);
        }
    }

    /**
     * Step of a chain.
     *
     * @param operator the operator
     * @param operand operand on its right
     */
    record Link(Operator operator, Expression operand) {
    }

    /**
     * Choice written with {@code ?} and {@code :}.
     *
     * @param choices conditions, each with the value it gives; the first one that holds wins
     * @param otherwise value given if no condition holds
     * @param location place of the first word
     */
    record Conditional(List<Choice> choices, Expression otherwise, SourceLocation location) implements Expression {

        /** Copies the list. */
        public Conditional {
            choices = List.copyOf(choices);
        }
    }

    /**
     * Condition with the value it gives.
     *
     * @param condition the condition
     * @param value the value
     */
    record Choice(Expression condition, Expression value) {
    }
}
