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

import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Choice between the cases of a switch (FR-DEC-013). Decoding and encoding share it, so that they take the same case
 * (FR-ENC-014). Threads can share it.
 */
public sealed interface Selection {

    /**
     * Chooses a case.
     *
     * @param evaluator calculates the values
     * @return the case, or empty if none matches and there is no default (AMB-15)
     */
    Optional<SwitchTable.Choice> choose(ExpressionEvaluator evaluator);

    /**
     * Gives every case, and the default.
     *
     * @return the cases, in the order of the description
     */
    List<SwitchTable.Choice> choices();

    /**
     * Lists the names that the choice depends on.
     *
     * @return the names, in the order of the text
     */
    List<Expression.Reference> names();

    /**
     * Lists the names of fields of the header that the choice depends on. Global data are not fields (FR-MAP-009).
     *
     * @return the names, in the order of the text
     */
    default List<Expression.Reference> fields() {
        return names().stream().filter(name -> !FieldNames.isGlobal(name)).toList();
    }

    /**
     * Switch on a value.
     *
     * @param selector the value
     * @param table the cases
     */
    record ByValue(Expression selector, SwitchTable table) implements Selection {

        /**
         * Chooses a case.
         *
         * @param evaluator calculates the values
         * @return the case, or empty
         */
        @Override
        public Optional<SwitchTable.Choice> choose(ExpressionEvaluator evaluator) {
            return table.find(evaluator.evaluate(selector));
        }

        /**
         * Gives every case, and the default.
         *
         * @return the cases
         */
        @Override
        public List<SwitchTable.Choice> choices() {
            return table.choices();
        }

        /**
         * Lists the names that the choice depends on.
         *
         * @return the names
         */
        @Override
        public List<Expression.Reference> names() {
            return FieldNames.in(selector);
        }
    }

    /**
     * Switch on conditions: the first one that holds wins.
     *
     * @param cases the cases
     */
    record ByCondition(List<Statement.Case> cases) implements Selection {

        /** Copies the list. */
        public ByCondition {
            cases = List.copyOf(cases);
        }

        /**
         * Chooses a case.
         *
         * @param evaluator calculates the values
         * @return the case, or empty
         */
        @Override
        public Optional<SwitchTable.Choice> choose(ExpressionEvaluator evaluator) {
            Optional<SwitchTable.Choice> otherwise = Optional.empty();
            for (int rank = 0; rank < cases.size(); rank++) {
                Statement.Case one = cases.get(rank);
                if (one.label().isEmpty()) {
                    otherwise = Optional.of(new SwitchTable.Choice(rank, one.body()));
                } else if (evaluator.holds(one.label().get())) {
                    return Optional.of(new SwitchTable.Choice(rank, one.body()));
                }
            }
            return otherwise;
        }

        /**
         * Gives every case, and the default.
         *
         * @return the cases
         */
        @Override
        public List<SwitchTable.Choice> choices() {
            List<SwitchTable.Choice> choices = new ArrayList<>();
            for (Statement.Case one : cases) {
                choices.add(new SwitchTable.Choice(choices.size(), one.body()));
            }
            return choices;
        }

        /**
         * Lists the names that the choice depends on.
         *
         * @return the names
         */
        @Override
        public List<Expression.Reference> names() {
            List<Expression.Reference> names = new ArrayList<>();
            for (Statement.Case one : cases) {
                one.label().ifPresent(label -> names.addAll(FieldNames.in(label)));
            }
            return names;
        }
    }
}
