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
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.util.ArrayList;
import java.util.List;

/**
 * Names of fields in expressions (F-45).
 */
public final class FieldNames {

    /** First part of the name of global data (W-17). */
    public static final String GLOBAL = "global";

    /** Not used: this class has only static methods. */
    private FieldNames() {
    }

    /**
     * Tells whether a name designates global data.
     *
     * @param reference the name
     * @return true if it starts as they do
     */
    static boolean isGlobal(Expression.Reference reference) {
        return reference.segments().getFirst().name().equals(GLOBAL);
    }

    /**
     * Tells whether a name designates a field.
     *
     * @param key key of the field
     * @param name name that an expression uses, as {@link #nameOf} gives it
     * @return true if the name is the full one, or the end of it
     */
    public static boolean isNamed(String key, String name) {
        // The number that makes a key unique is not a part of the name.
        String full = key.replaceAll("#\\d+", "");
        return full.equals(name) || full.endsWith("." + name);
    }

    /**
     * Leaves out the indexes of a name.
     *
     * @param name a name, as the keys write it
     * @return the name of the arrays alone
     */
    public static String withoutIndexes(String name) {
        StringBuilder kept = new StringBuilder();
        boolean isIndex = false;
        for (int at = 0; at < name.length(); at++) {
            isIndex |= name.charAt(at) == '[';
            if (!isIndex) {
                kept.append(name.charAt(at));
            }
            isIndex &= name.charAt(at) != ']';
        }
        return kept.toString();
    }

    /**
     * Writes a name as the keys do, without calculating anything.
     *
     * @param reference the name, whose indexes must be plain numbers
     * @return the text
     */
    public static String nameOf(Expression.Reference reference) {
        StringBuilder name = new StringBuilder();
        for (Expression.Segment segment : reference.segments()) {
            append(name, segment.name());
            for (Expression index : segment.indexes()) {
                if (!(index instanceof Expression.IntegerValue number)) {
                    throw unsupported(index);
                }
                name.append('[').append(number.value()).append(']');
            }
        }
        return name.toString();
    }

    /**
     * Adds a part to a name.
     *
     * @param name the name
     * @param part the part
     */
    static void append(StringBuilder name, String part) {
        if (!name.isEmpty()) {
            name.append('.');
        }
        name.append(part);
    }

    /**
     * Creates the failure of a value that the search of a field cannot handle.
     *
     * @param expression the value
     * @return the failure, to be thrown
     */
    public static CodecFailure unsupported(Expression expression) {
        return Unsupported.because("a value that is neither a simple field of the header nor a plain one")
                .location(expression.location()).build();
    }

    /**
     * Lists the names that an expression uses, those of its indexes included.
     *
     * @param expression the expression
     * @return the names, in the order of the text
     */
    public static List<Expression.Reference> in(Expression expression) {
        List<Expression.Reference> names = new ArrayList<>();
        collect(expression, names);
        return names;
    }

    /**
     * Adds the names of an expression. Plain loops: expressions can be nested, and use the stack.
     *
     * @param expression the expression
     * @param names receives the names
     */
    private static void collect(Expression expression, List<Expression.Reference> names) {
        switch (expression) {
            case Expression.IntegerValue _, Expression.FloatValue _, Expression.TextValue _,
                    Expression.ConstantName _ -> { }
            case Expression.Reference reference -> {
                names.add(reference);
                for (Expression.Segment segment : reference.segments()) {
                    for (Expression index : segment.indexes()) {
                        collect(index, names);
                    }
                }
            }
            case Expression.Call call -> {
                for (Expression argument : call.arguments()) {
                    collect(argument, names);
                }
            }
            case Expression.Signed signed -> collect(signed.operand(), names);
            case Expression.Chain chain -> {
                collect(chain.first(), names);
                for (Expression.Link link : chain.links()) {
                    collect(link.operand(), names);
                }
            }
            case Expression.Conditional conditional -> {
                for (Expression.Choice choice : conditional.choices()) {
                    collect(choice.condition(), names);
                    collect(choice.value(), names);
                }
                collect(conditional.otherwise(), names);
            }
        }
    }
}
