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

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.DimensionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.TypeArgumentContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.TypeUseContext;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.FieldType;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Builds the types given to fields, variables, parameters and aliases, and checks them.
 */
final class TypeBuilder {

    /** Builds the expressions. */
    private final ExpressionBuilder expressions;

    /** Knows the types. */
    private final Registry registry;

    /** Receives the diagnostics. */
    private final Remarks remarks;

    /** Highest number of dimensions that aliases can add up. */
    private final long maximumNesting;

    /**
     * Creates a builder for one text.
     *
     * @param expressions builds the expressions of the same text
     * @param context what the whole description shares
     */
    TypeBuilder(ExpressionBuilder expressions, LoadContext context) {
        this.expressions = expressions;
        this.registry = context.registry();
        this.remarks = context.remarks();
        this.maximumNesting = context.options().limit(Limit.TEXT_NESTING);
    }

    /**
     * Type with what the checks know about it.
     *
     * @param type the type
     * @param shape what is known about it
     */
    record Checked(FieldType.Named type, TypeShape shape) {
    }

    /**
     * Builds the type of a field.
     *
     * @param syntax the type
     * @return the type
     */
    FieldType.Named field(TypeUseContext syntax) {
        Checked checked = build(syntax, find(syntax));
        checkArgumentGiven(checked, expressions.locate(syntax));
        return checked.type();
    }

    /**
     * Builds the type of a member of a bitfield.
     *
     * @param syntax the type
     * @return the type, with its size
     */
    Checked member(TypeUseContext syntax) {
        Checked checked = build(syntax, find(syntax));
        TypeShape shape = checked.shape();
        boolean allowed = shape.category() == TypeShape.Category.ENUM
                || shape.isBasic(BasicType.Kind.UNSIGNED)
                || shape.isBasic(BasicType.Kind.BOOLEAN) && shape.bits() <= Byte.SIZE;
        if (!allowed || !checked.type().dimensions().isEmpty()) {
            throw Problems.invalid("a bitfield holds only unsigned integers, bool1, bool8 and enums",
                    expressions.locate(syntax));
        }
        return checked;
    }

    /**
     * Builds the type of a variable.
     *
     * @param syntax the type
     * @return the type
     */
    FieldType.Named variable(TypeUseContext syntax) {
        Checked checked = build(syntax, find(syntax));
        boolean isOpen = checked.type().dimensions().stream()
                .anyMatch(one -> one.kind() != Extent.Kind.EXPRESSION);
        if (!checked.shape().isSimple() || isOpen) {
            throw Problems.invalid("a variable cannot have this type", expressions.locate(syntax));
        }
        return checked.type();
    }

    /**
     * Builds the type of a parameter.
     *
     * @param syntax the type
     * @return the type
     */
    FieldType.Named parameter(TypeUseContext syntax) {
        String name = syntax.IDENTIFIER().getText();
        TypeShape shape = BuiltIns.PARAMETER_TYPES.contains(name)
                ? TypeShape.of(TypeShape.Category.OPEN, name, 0)
                : find(syntax);
        return build(syntax, shape).type();
    }

    /**
     * Builds the type behind an alias.
     *
     * @param syntax the type
     * @return the type, with what is known about the alias
     */
    Checked alias(TypeUseContext syntax) {
        Checked checked = build(syntax, find(syntax));
        TypeShape shape = checked.shape().withDimensions(checked.type().dimensions());
        return new Checked(checked.type(), checked.type().argument().isEmpty() ? shape : shape.withArgument());
    }

    /**
     * Builds the dimensions of an array.
     *
     * @param syntax the dimensions
     * @return the dimensions, in the order of the text
     */
    List<Extent> dimensions(List<DimensionContext> syntax) {
        List<Extent> dimensions = syntax.stream().map(this::dimension).toList();
        if (!syntax.isEmpty()) {
            checkOpenIsLast(dimensions, expressions.locate(syntax.getFirst()));
        }
        return dimensions;
    }

    /**
     * Refuses an array of open arrays: only the last dimension, which changes the slowest, can go up to the end.
     *
     * @param dimensions the dimensions
     * @param location place of the first one
     */
    private static void checkOpenIsLast(List<Extent> dimensions, SourceLocation location) {
        if (dimensions.stream().limit(Math.max(0, dimensions.size() - 1L))
                .anyMatch(one -> one.kind() != Extent.Kind.EXPRESSION)) {
            throw Problems.invalid("only the last dimension of an array can go up to the end of the message", location);
        }
    }

    /**
     * Finds the type that is named.
     *
     * @param syntax the type
     * @return what is known about it
     */
    private TypeShape find(TypeUseContext syntax) {
        return registry.useType(syntax.IDENTIFIER().getText(), expressions.locate(syntax));
    }

    /**
     * Builds a type and checks its parts.
     *
     * @param syntax the type
     * @param shape what is known about it
     * @return the type
     */
    private Checked build(TypeUseContext syntax, TypeShape shape) {
        Optional<Extent> argument = Optional.ofNullable(syntax.typeArgument())
                .map(one -> argument(one, shape));
        SpecificationsBuilder builder = new SpecificationsBuilder(expressions, remarks, shape);
        Specifications specifications = builder.build(syntax.attributes());
        // Those of the alias come first, and change the fastest: its array is read whole for each element (AMB-34).
        List<Extent> dimensions = new ArrayList<>(shape.dimensions());
        dimensions.addAll(dimensions(syntax.dimension()));
        checkOpenIsLast(dimensions, expressions.locate(syntax));
        // Aliases of aliases add up: their sum is bounded, as any nesting.
        if (shape.isArray() && dimensions.size() > maximumNesting) {
            throw CodecFailure.because(ErrorCode.LIMIT_EXCEEDED,
                    "aliases give more than " + maximumNesting + " dimensions to an array")
                    .limit(Limit.TEXT_NESTING).location(expressions.locate(syntax)).build();
        }
        return new Checked(
                new FieldType.Named(syntax.IDENTIFIER().getText(), argument, specifications, dimensions),
                shape.withTransformations(builder.transformations()));
    }

    /**
     * Builds what stands between the parentheses of a type.
     *
     * @param syntax the argument
     * @param shape what is known about the type
     * @return the argument
     */
    private Extent argument(TypeArgumentContext syntax, TypeShape shape) {
        SourceLocation location = expressions.locate(syntax);
        if (!shape.acceptsArgument()) {
            throw Problems.invalid("this type has no size or value to give", location);
        }
        if (syntax.expression() == null) {
            if (!shape.isBasic(BasicType.Kind.BYTES)) {
                throw Problems.invalid("only raw data can extend to the end of the message", location);
            }
            return new Extent(Extent.Kind.ANY, Optional.empty());
        }
        Expression value = expressions.build(syntax.expression());
        if (shape.category() == TypeShape.Category.BASIC) {
            checkSize(value, location);
        }
        return new Extent(Extent.Kind.EXPRESSION, Optional.of(value));
    }

    /**
     * Builds one dimension.
     *
     * @param syntax the dimension
     * @return the dimension
     */
    private Extent dimension(DimensionContext syntax) {
        if (syntax.expression() == null) {
            return new Extent(syntax.STAR() == null ? Extent.Kind.AT_LEAST_ONE : Extent.Kind.ANY, Optional.empty());
        }
        Expression value = expressions.build(syntax.expression());
        checkSize(value, expressions.locate(syntax));
        return new Extent(Extent.Kind.EXPRESSION, Optional.of(value));
    }

    /**
     * Refuses a negative size written plainly. The others are checked once they are calculated.
     *
     * @param size the size
     * @param location its place
     */
    private void checkSize(Expression size, SourceLocation location) {
        if (size instanceof Expression.IntegerValue number && number.value() < 0) {
            throw Problems.invalid("a size cannot be negative", location);
        }
    }

    /**
     * Checks that a type has the size or the value it needs.
     *
     * @param checked the type
     * @param location its place
     */
    private void checkArgumentGiven(Checked checked, SourceLocation location) {
        TypeShape shape = checked.shape();
        boolean given = checked.type().argument().isPresent() || shape.hasArgument();
        if (shape.isBasic(BasicType.Kind.BYTES) && !given) {
            throw Problems.invalid("this type needs a size", location);
        }
        if (shape.category() == TypeShape.Category.SWITCH) {
            registry.use(given ? Registry.Use.SWITCH_WITH_VALUE : Registry.Use.SWITCH_WITHOUT_VALUE,
                    shape.root(), location);
        }
    }
}
