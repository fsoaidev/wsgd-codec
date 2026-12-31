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

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.FieldType;
import io.github.fsoaidev.wsgdcodec.internal.model.FunctionDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.FunctionDefinition.Parameter;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Copies a description, with a value in the place of each expression that uses no field (ADR 0029).
 *
 * <p>Statements can be nested as deep as the text: the methods that call one another use plain loops, as those that
 * build them do (CWE-674).
 *
 * @param calculator calculates the expressions
 */
record CalculatedModel(ConstantCalculator calculator) {

    /**
     * Copies the settings of the protocol file.
     *
     * @param layout the settings
     * @return the copy
     */
    MessageLayout layout(MessageLayout layout) {
        // A fault is refused, but the encoder reads the length as a sum, in the form of the text.
        layout.totalLength().ifPresent(calculator::value);
        return new MessageLayout(layout.headerType(), layout.identifier(), layout.totalLength(),
                layout.headerLength(), layout.trailerLength(), mainType(layout.fromSide()), mainType(layout.toSide()),
                layout.needsDirection(), layout.globalType());
    }

    /**
     * Copies a main type.
     *
     * @param main the main type
     * @return the copy
     */
    private MessageLayout.MainType mainType(MessageLayout.MainType main) {
        return new MessageLayout.MainType(main.name(), main.argument().map(calculator::known));
    }

    /**
     * Copies the types.
     *
     * @param types the types, by name
     * @return the copies, in the same order
     */
    Map<String, TypeDefinition> types(Map<String, TypeDefinition> types) {
        Map<String, TypeDefinition> copies = new LinkedHashMap<>();
        types.forEach((name, type) -> copies.put(name, switch (type) {
            case TypeDefinition.Enumeration one -> one;
            case TypeDefinition.Bitfield one ->
                    new TypeDefinition.Bitfield(one.name(), one.bits(), statements(one.members()), one.location());
            case TypeDefinition.Structure one ->
                    new TypeDefinition.Structure(one.name(), statements(one.body()), one.location());
            case TypeDefinition.Switch one ->
                    new TypeDefinition.Switch(one.name(), one.onValue(), cases(one.cases()), one.location());
            case TypeDefinition.Alias one ->
                    new TypeDefinition.Alias(one.name(), named(one.target()), one.location());
        }));
        return copies;
    }

    /**
     * Copies the functions.
     *
     * @param functions the functions, by name
     * @return the copies, in the same order
     */
    Map<String, FunctionDefinition> functions(Map<String, FunctionDefinition> functions) {
        Map<String, FunctionDefinition> copies = new LinkedHashMap<>();
        functions.forEach((name, one) -> copies.put(name, new FunctionDefinition(one.name(), one.returnType(),
                one.parameters().stream().map(this::parameter).toList(), statements(one.body()), one.location())));
        return copies;
    }

    /**
     * Copies a parameter.
     *
     * @param parameter the parameter
     * @return the copy
     */
    private Parameter parameter(Parameter parameter) {
        return new Parameter(parameter.direction(), named(parameter.type()), parameter.name(),
                parameter.defaultValue().map(calculator::value));
    }

    /**
     * Copies the type of a field.
     *
     * @param type the type
     * @return the copy
     */
    private FieldType type(FieldType type) {
        return switch (type) {
            case FieldType.Named one -> named(one);
            case FieldType.InlineStruct one ->
                    new FieldType.InlineStruct(statements(one.body()), sizes(one.dimensions()));
            case FieldType.InlineBitfield one ->
                    new FieldType.InlineBitfield(one.bits(), statements(one.members()), sizes(one.dimensions()));
        };
    }

    /**
     * Copies a type called by its name.
     *
     * @param type the type
     * @return the copy
     */
    private FieldType.Named named(FieldType.Named type) {
        // The argument of a switch is a value.
        Optional<Extent> argument = calculator.isBasic(type.name()) ? type.argument().map(this::size)
                : type.argument().map(one -> new Extent(one.kind(), one.value().map(calculator::value)));
        FieldType.Named sized = new FieldType.Named(type.name(), argument, type.specifications(),
                sizes(type.dimensions()));
        return new FieldType.Named(type.name(), argument, calculator.specifications(sized), sized.dimensions());
    }

    /**
     * Copies the dimensions of an array.
     *
     * @param extents the dimensions
     * @return the copies
     */
    private List<Extent> sizes(List<Extent> extents) {
        return extents.stream().map(this::size).toList();
    }

    /**
     * Copies a size, and refuses a constant one that no message could make valid (FR-DEC-028).
     *
     * @param extent the size
     * @return the copy
     */
    private Extent size(Extent extent) {
        if (extent.value().isEmpty()) {
            return extent;
        }
        Expression size = calculator.value(extent.value().get());
        boolean isWrong = size instanceof Expression.FloatValue || size instanceof Expression.TextValue
                || size instanceof Expression.IntegerValue number && number.value() < 0;
        if (isWrong) {
            throw CodecFailure.because(ErrorCode.INVALID_DEFINITION,
                    "a size must be an integer, and cannot be negative").location(size.location()).build();
        }
        return new Extent(extent.kind(), Optional.of(size));
    }

    /**
     * Copies statements.
     *
     * @param statements the statements
     * @return the copies
     */
    private List<Statement> statements(List<Statement> statements) {
        List<Statement> copies = new ArrayList<>(statements.size());
        for (Statement one : statements) {
            copies.add(statement(one));
        }
        return copies;
    }

    /**
     * Copies a statement.
     *
     * @param statement the statement
     * @return the copy
     */
    private Statement statement(Statement statement) {
        return switch (statement) {
            case Statement.Field one -> new Statement.Field(one.name(), type(one.type()), one.location());
            case Statement.Variable one -> new Statement.Variable(
                    one.name(), (FieldType.Named) type(one.type()), calculator.value(one.value()), one.location());
            case Statement.Assignment one ->
                    new Statement.Assignment(one.target(), calculator.value(one.value()), one.location());
            case Statement.If one -> choice(one);
            case Statement.Loop one -> new Statement.Loop(
                    one.kind(), calculator.value(one.control()), statements(one.body()), one.location());
            case Statement.Return one ->
                    new Statement.Return(one.value().map(calculator::value), one.location());
            case Statement.PositionMove one ->
                    new Statement.PositionMove(one.inBytes(), calculator.value(one.offset()), one.location());
            case Statement.ValueSwitch one -> new Statement.ValueSwitch(
                    calculator.value(one.selector()), cases(one.cases()), one.location());
            case Statement.ConditionSwitch one -> new Statement.ConditionSwitch(cases(one.cases()), one.location());
            // They hold no expression, or the arguments of a function, which a later version handles.
            case Statement.Jump _, Statement.Invocation _, Statement.DecoderChange _, Statement.PositionMark _,
                    Statement.ByteOrderChange _, Statement.ReportedProblem _ -> statement;
        };
    }

    /**
     * Copies a choice between contents.
     *
     * @param choice the choice
     * @return the copy
     */
    private Statement.If choice(Statement.If choice) {
        List<Statement.Branch> branches = new ArrayList<>();
        for (Statement.Branch one : choice.branches()) {
            branches.add(new Statement.Branch(calculator.value(one.condition()), statements(one.body())));
        }
        return new Statement.If(branches, statements(choice.otherwise()), choice.location());
    }

    /**
     * Copies the cases of a switch.
     *
     * @param cases the cases
     * @return the copies
     */
    private List<Statement.Case> cases(List<Statement.Case> cases) {
        List<Statement.Case> copies = new ArrayList<>(cases.size());
        for (Statement.Case one : cases) {
            Optional<Expression> label = one.label().isEmpty()
                    ? one.label() : Optional.of(calculator.known(one.label().get()));
            copies.add(new Statement.Case(label, statements(one.body())));
        }
        return copies;
    }
}
