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
package io.github.fsoaidev.wsgdcodec.internal.loader.checker;

import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.util.ArrayList;
import java.util.List;

/**
 * Names used by an expression, at any depth.
 *
 * @param references fields and variables
 * @param constants constants and members of enums
 */
record NamesInside(List<Expression.Reference> references, List<Expression.ConstantName> constants) {

    /**
     * Finds the names used by an expression.
     *
     * @param expression the expression
     * @return the names, in the order of the text
     */
    static NamesInside of(Expression expression) {
        NamesInside names = new NamesInside(new ArrayList<>(), new ArrayList<>());
        names.visit(expression);
        return new NamesInside(List.copyOf(names.references), List.copyOf(names.constants));
    }

    /**
     * Adds the names of an expression.
     *
     * @param expression the expression
     */
    private void visit(Expression expression) {
        switch (expression) {
            case Expression.IntegerValue _, Expression.FloatValue _, Expression.TextValue _ -> { }
            case Expression.ConstantName constant -> constants.add(constant);
            case Expression.Reference reference -> {
                references.add(reference);
                reference.segments().forEach(segment -> segment.indexes().forEach(this::visit));
            }
            case Expression.Call call -> call.arguments().forEach(this::visit);
            case Expression.Signed signed -> visit(signed.operand());
            case Expression.Chain chain -> {
                visit(chain.first());
                chain.links().forEach(link -> visit(link.operand()));
            }
            case Expression.Conditional conditional -> {
                conditional.choices().forEach(choice -> {
                    visit(choice.condition());
                    visit(choice.value());
                });
                visit(conditional.otherwise());
            }
        }
    }
}
