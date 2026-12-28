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

import io.github.fsoaidev.wsgdcodec.api.ProtocolInfo;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.length.LengthSum;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.MainTypeContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.WsgdFileParser.SettingContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.WsgdFileParser.ValueSettingContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.parser.DescriptionParser;
import io.github.fsoaidev.wsgdcodec.internal.loader.parser.SourceText;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout.MainType;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

/**
 * Reads the settings of the protocol file. Their values are checked once the types are known.
 */
final class LayoutBuilder {

    /** Settings that have an effect. Each one can be given once. */
    private static final Set<String> USED = Set.of(
            "PROTONAME", "PROTOSHORTNAME", "PROTOABBREV", "MSG_HEADER_TYPE", "MSG_ID_FIELD_NAME",
            "MSG_TOTAL_LENGTH", "MSG_HEADER_LENGTH", "MSG_TRAILER_LENGTH", "MSG_MAIN_TYPE",
            "MSG_FROM_MAIN_TYPE", "MSG_TO_MAIN_TYPE", "GLOBAL_DATA_TYPE");

    /** Setting that gives access to data of Wireshark (EXC-04). */
    private static final String PACKET_INFORMATION = "MANAGE_WIRESHARK_PINFO";

    /** The protocol file. */
    private final SourceText source;

    /** Parses the values. */
    private final DescriptionParser parser;

    /** What the whole description shares. */
    private final LoadContext context;

    /** Values of the settings that have an effect, by name. */
    private final Map<String, SourceText> values = new HashMap<>();

    /**
     * Creates a builder.
     *
     * @param source the protocol file
     * @param parser parses the values
     * @param context what the whole description shares
     */
    LayoutBuilder(SourceText source, DescriptionParser parser, LoadContext context) {
        this.source = source;
        this.parser = parser;
        this.context = context;
    }

    /**
     * Keeps the settings that have an effect, and reports the others.
     *
     * @param settings the settings, in the order of the file
     */
    void read(List<SettingContext> settings) {
        for (SettingContext setting : settings) {
            String name = setting.getStart().getText();
            SourceLocation location = source.locate(setting.getStart());
            if (setting instanceof ValueSettingContext one && USED.contains(name)) {
                if (values.putIfAbsent(name, source.part(one.VALUE_TEXT().getSymbol())) != null) {
                    throw Problems.invalid(name + " is given twice", location);
                }
            } else if (PACKET_INFORMATION.equals(name)) {
                context.remarks().unsupported(name, location);
            } else {
                context.remarks().ignored(name, location);
            }
        }
    }

    /**
     * Gives the names of the protocol (FR-DSC-009).
     *
     * @return the names, empty for those that are not given
     */
    ProtocolInfo protocol() {
        return new ProtocolInfo(text("PROTONAME"), text("PROTOSHORTNAME"), text("PROTOABBREV"));
    }

    /**
     * Builds the layout of the messages. Called once every type is known.
     *
     * @return the layout
     */
    MessageLayout build() {
        Optional<String> globalType = find("GLOBAL_DATA_TYPE").map(this::globalType);
        SourceText header = require("MSG_HEADER_TYPE");
        String headerType = typeName(header);
        TypeShape headerShape = context.registry().useType(headerType, header.start());
        if (headerShape.category() != TypeShape.Category.STRUCT
                && headerShape.category() != TypeShape.Category.BITFIELD) {
            throw Problems.invalid("the header must be a struct or a bitfield", header.start());
        }
        Set<String> headerFields = FieldsInside.of(headerShape.root(), context.registry());
        SourceText identifier = require("MSG_ID_FIELD_NAME");
        if (!(expression(identifier, headerFields) instanceof Expression.Reference field)) {
            throw Problems.invalid("MSG_ID_FIELD_NAME must be the name of a field", identifier.start());
        }
        Optional<Expression> totalLength = find("MSG_TOTAL_LENGTH").map(one -> expression(one, headerFields));
        totalLength.ifPresent(this::reportLater);
        OptionalLong headerLength = constantLength("MSG_HEADER_LENGTH");
        OptionalLong trailerLength = constantLength("MSG_TRAILER_LENGTH");
        boolean needsDirection = values.containsKey("MSG_FROM_MAIN_TYPE") || values.containsKey("MSG_TO_MAIN_TYPE");
        if (needsDirection && values.containsKey("MSG_MAIN_TYPE")) {
            throw Problems.invalid("MSG_MAIN_TYPE excludes MSG_FROM_MAIN_TYPE and MSG_TO_MAIN_TYPE",
                    values.get("MSG_MAIN_TYPE").start());
        }
        MainType from = mainType(require(needsDirection ? "MSG_FROM_MAIN_TYPE" : "MSG_MAIN_TYPE"), headerFields);
        MainType to = needsDirection ? mainType(require("MSG_TO_MAIN_TYPE"), headerFields) : from;
        return new MessageLayout(
                headerType, field, totalLength, headerLength, trailerLength, from, to, needsDirection, globalType);
    }

    /**
     * Finds the value of a setting.
     *
     * @param name name of the setting
     * @return its value, or empty if it is not given
     */
    private Optional<SourceText> find(String name) {
        return Optional.ofNullable(values.get(name));
    }

    /**
     * Finds the value of a mandatory setting.
     *
     * @param name name of the setting
     * @return its value
     */
    private SourceText require(String name) {
        return find(name).orElseThrow(() -> Problems.invalid(name + " is missing", source.start()));
    }

    /**
     * Gives the value of a setting as it is written.
     *
     * @param name name of the setting
     * @return the text, or an empty text if it is not given
     */
    private String text(String name) {
        return find(name).map(value -> value.text().strip()).orElse("");
    }

    /**
     * Reads the name of a type.
     *
     * @param value value of a setting
     * @return the name
     */
    private String typeName(SourceText value) {
        MainTypeContext syntax = parser.parseMainType(value);
        if (syntax.expression() != null) {
            throw Problems.invalid("this type takes no value", value.start());
        }
        return syntax.IDENTIFIER().getText();
    }

    /**
     * Reads the type of the global data, and records its variables (W-17).
     *
     * @param value value of the setting
     * @return the name of the type
     */
    private String globalType(SourceText value) {
        String name = typeName(value);
        String root = context.registry().useType(name, value.start()).root();
        if (!(context.registry().findType(root).orElse(null) instanceof TypeDefinition.Structure type)) {
            throw Problems.invalid("the global data must be a struct", value.start());
        }
        for (Statement one : type.body()) {
            if (!(one instanceof Statement.Variable variable)) {
                throw Problems.invalid("the global data holds only variables", one.location());
            }
            context.registry().declareGlobal(variable.name());
        }
        return name;
    }

    /**
     * Reads an expression that uses the fields of the header.
     *
     * @param value value of a setting
     * @param headerFields names of the fields of the header
     * @return the expression
     */
    private Expression expression(SourceText value, Set<String> headerFields) {
        Expression expression = new ExpressionBuilder(value, context)
                .build(parser.parseExpression(value).expression());
        checkHeader(expression, headerFields);
        return expression;
    }

    /**
     * Checks that an expression uses only the header, the global data and constants: nothing else is read yet.
     *
     * @param expression the expression
     * @param headerFields names of the fields of the header
     */
    private static void checkHeader(Expression expression, Set<String> headerFields) {
        for (Expression.Reference reference : NamesInside.of(expression).references()) {
            String first = reference.segments().getFirst().name();
            if (!BuiltIns.GLOBAL.equals(first) && !BuiltIns.UNSUPPORTED_VALUES.contains(first)) {
                for (Expression.Segment segment : reference.segments()) {
                    if (!headerFields.contains(segment.name())) {
                        throw Problems.undefined("header field", segment.name(), reference.location());
                    }
                }
            }
        }
    }

    /**
     * Reads a length that must be written plainly.
     *
     * @param name name of the setting
     * @return the length in bytes, or empty if it is not given
     */
    private OptionalLong constantLength(String name) {
        Optional<SourceText> value = find(name);
        if (value.isEmpty()) {
            return OptionalLong.empty();
        }
        Expression expression = new ExpressionBuilder(value.get(), context)
                .build(parser.parseExpression(value.get()).expression());
        if (expression instanceof Expression.IntegerValue length && length.value() >= 0) {
            return OptionalLong.of(length.value());
        }
        throw Problems.invalid(name + " must be an integer, not negative", value.get().start());
    }

    /**
     * Reads a main type (W-14, W-15).
     *
     * @param value value of the setting
     * @param headerFields names of the fields of the header
     * @return the type
     */
    private MainType mainType(SourceText value, Set<String> headerFields) {
        MainTypeContext syntax = parser.parseMainType(value);
        String name = syntax.IDENTIFIER().getText();
        TypeShape shape = context.registry().useType(name, value.start());
        Optional<Expression> argument = Optional.ofNullable(syntax.expression())
                .map(new ExpressionBuilder(value, context)::build);
        argument.ifPresent(one -> checkHeader(one, headerFields));
        switch (shape.category()) {
            case STRUCT, BITFIELD -> {
                if (argument.isPresent()) {
                    throw Problems.invalid("this type takes no value", value.start());
                }
            }
            case SWITCH -> {
                context.registry().use(argument.isPresent() || shape.hasArgument()
                    ? Registry.Use.SWITCH_WITH_VALUE : Registry.Use.SWITCH_WITHOUT_VALUE, shape.root(), value.start());
                reportLaterCases(shape.root());
            }
            default -> throw Problems.invalid("the main type must be a struct, a bitfield or a switch", value.start());
        }
        argument.filter(one -> !isSimple(one)).ifPresent(one -> context.remarks().notYet(
                "a value of the main type that must be calculated", one.location()));
        return new MainType(name, argument);
    }

    /**
     * Reports a total length that is not a sum of fields and numbers, or that several fields give.
     *
     * @param length the expression
     */
    private void reportLater(Expression length) {
        Optional<LengthSum> sum = LengthSum.of(length);
        if (sum.isEmpty()) {
            context.remarks().notYet("a total length that is not a sum of fields and numbers", length.location());
        } else if (sum.get().terms().stream().map(LengthSum.Term::operand)
                .filter(Expression.Reference.class::isInstance).map(Expression.Reference.class::cast)
                .map(LayoutBuilder::nameOf).distinct().count() > 1) {
            context.remarks().lengthMayBeRequired(length.location());
        }
    }

    /**
     * Gives a text that is the same for the same name, wherever it is written.
     *
     * @param field a name whose indexes are plain numbers
     * @return the text
     */
    private static String nameOf(Expression.Reference field) {
        StringBuilder name = new StringBuilder();
        for (Expression.Segment segment : field.segments()) {
            name.append('.').append(segment.name());
            for (Expression index : segment.indexes()) {
                name.append('[').append(((Expression.IntegerValue) index).value());
            }
        }
        return name.toString();
    }

    /**
     * Reports the cases of the main type whose value must be calculated.
     *
     * @param name name of the switch
     */
    private void reportLaterCases(String name) {
        if (context.registry().findType(name).orElse(null) instanceof TypeDefinition.Switch one && one.onValue()) {
            for (Statement.Case choice : one.cases()) {
                choice.label().filter(label -> !isSimple(label)).ifPresent(label -> context.remarks().notYet(
                        "a case whose value must be calculated", label.location()));
            }
        }
    }

    /**
     * Tells whether the indexes of a name are plain numbers.
     *
     * @param field the name
     * @return true if they are, or if there is none
     */
    private static boolean hasPlainIndexes(Expression.Reference field) {
        return field.segments().stream().flatMap(one -> one.indexes().stream())
                .allMatch(Expression.IntegerValue.class::isInstance);
    }

    /**
     * Tells whether a name is the one of a member of an enum.
     *
     * @param name full name
     * @return true if it is, false for a constant
     */
    private boolean isMember(String name) {
        int end = name.lastIndexOf("::");
        return context.registry().hasMember(name.substring(0, end), name.substring(end + 2));
    }

    /**
     * Tells whether a value needs no calculation.
     *
     * @param value the value
     * @return true for a field, a number, a member of an enum, and a text without escapes
     */
    private boolean isSimple(Expression value) {
        return switch (value) {
            case Expression.IntegerValue _, Expression.FloatValue _ -> true;
            case Expression.Reference field -> hasPlainIndexes(field);
            case Expression.TextValue text -> text.written().indexOf('\\') < 0;
            case Expression.ConstantName name -> isMember(name.name());
            default -> false;
        };
    }
}
