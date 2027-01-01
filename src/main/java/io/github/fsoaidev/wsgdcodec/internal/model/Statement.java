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
 * Element of the content of a type or of a function. Commands without effect are left out.
 */
public sealed interface Statement {

    /**
     * Place of the first word.
     *
     * @return the location
     */
    SourceLocation location();

    /**
     * Data of the message.
     *
     * @param name name; empty for an unnamed field
     * @param type its type
     * @param location place of the first word
     */
    record Field(Optional<String> name, FieldType type, SourceLocation location) implements Statement {
    }

    /**
     * Value calculated by the description.
     *
     * @param name the name
     * @param type its type
     * @param value first value
     * @param location place of the first word
     */
    record Variable(
            String name, FieldType.Named type, Expression value, SourceLocation location)
            implements Statement {
    }

    /**
     * Command {@code set}.
     *
     * @param target variable or field to change
     * @param value new value
     * @param location place of the first word
     */
    record Assignment(Expression.Reference target, Expression value, SourceLocation location) implements Statement {
    }

    /**
     * Choice between contents.
     *
     * @param branches conditions, each with its content; the first one that holds wins
     * @param otherwise content used if no condition holds
     * @param location place of the first word
     */
    record If(List<Branch> branches, List<Statement> otherwise, SourceLocation location) implements Statement {

        /** Copies the lists. */
        public If {
            branches = List.copyOf(branches);
            otherwise = List.copyOf(otherwise);
        }
    }

    /**
     * Condition with its content.
     *
     * @param condition the condition
     * @param body the content
     */
    record Branch(Expression condition, List<Statement> body) {

        /** Copies the list. */
        public Branch {
            body = List.copyOf(body);
        }
    }

    /**
     * What ends a loop.
     */
    enum LoopKind {

        /** The condition is checked before each iteration. */
        WHILE,

        /** The condition is checked after each iteration. */
        DO_WHILE,

        /** The loop ends once this number of bytes was read. */
        SIZE_IN_BYTES,

        /** The loop ends once this number of bits was read. */
        SIZE_IN_BITS
    }

    /**
     * Repeated content.
     *
     * @param kind what ends the loop
     * @param control condition or size
     * @param body the content
     * @param location place of the first word
     */
    record Loop(
            LoopKind kind, Expression control, List<Statement> body, SourceLocation location)
            implements Statement {

        /** Copies the list. */
        public Loop {
            body = List.copyOf(body);
        }

        /**
         * Tells whether a size ends the loop, rather than a condition.
         *
         * @return true if it does
         */
        public boolean hasSize() {
            return kind == LoopKind.SIZE_IN_BYTES || kind == LoopKind.SIZE_IN_BITS;
        }
    }

    /**
     * Command {@code break} or {@code continue}.
     *
     * @param leaves true to leave the loop, false to start its next iteration
     * @param location place of the first word
     */
    record Jump(boolean leaves, SourceLocation location) implements Statement {
    }

    /**
     * End of a function.
     *
     * @param value value given back
     * @param location place of the first word
     */
    record Return(Optional<Expression> value, SourceLocation location) implements Statement {
    }

    /**
     * Command {@code call}.
     *
     * @param call function to call
     * @param location place of the first word
     */
    record Invocation(Expression.Call call, SourceLocation location) implements Statement {
    }

    /**
     * Command {@code decoder}.
     *
     * @param decoder function used from now on; empty to stop decoding
     * @param location place of the first word
     */
    record DecoderChange(Optional<String> decoder, SourceLocation location) implements Statement {
    }

    /**
     * Command {@code save_position} or {@code goto_position}.
     *
     * @param saves true to save the position, false to go back to it
     * @param name name of the position
     * @param location place of the first word
     */
    record PositionMark(boolean saves, String name, SourceLocation location) implements Statement {
    }

    /**
     * Command {@code move_position_bytes} or {@code move_position_bits}.
     *
     * @param inBytes true for bytes, false for bits
     * @param offset distance, which may be negative
     * @param location place of the first word
     */
    record PositionMove(boolean inBytes, Expression offset, SourceLocation location) implements Statement {
    }

    /**
     * Command {@code byte_order}.
     *
     * <p>It applies to what is read next, even after the end of the type that holds it, until the next change
     * or the end of the message (AMB-30).
     *
     * @param order order used from now on
     * @param location place of the first word
     */
    record ByteOrderChange(ByteOrder order, SourceLocation location) implements Statement {
    }

    /**
     * Switch written in place, on a value.
     *
     * @param selector the value
     * @param cases the cases
     * @param location place of the first word
     */
    record ValueSwitch(Expression selector, List<Case> cases, SourceLocation location) implements Statement {

        /** Copies the list. */
        public ValueSwitch {
            cases = List.copyOf(cases);
        }
    }

    /**
     * Switch written in place, on conditions.
     *
     * @param cases the cases
     * @param location place of the first word
     */
    record ConditionSwitch(List<Case> cases, SourceLocation location) implements Statement {

        /** Copies the list. */
        public ConditionSwitch {
            cases = List.copyOf(cases);
        }
    }

    /**
     * Case of a switch.
     *
     * @param label value or condition; empty for {@code default}
     * @param body the content, which may be empty (AMB-28)
     */
    record Case(Optional<Expression> label, List<Statement> body) {

        /** Copies the list. */
        public Case {
            body = List.copyOf(body);
        }
    }

    /**
     * Command {@code error} or {@code fatal}, without its text.
     *
     * @param isFatal true for {@code fatal}
     * @param location place of the first word
     */
    record ReportedProblem(boolean isFatal, SourceLocation location) implements Statement {
    }
}
