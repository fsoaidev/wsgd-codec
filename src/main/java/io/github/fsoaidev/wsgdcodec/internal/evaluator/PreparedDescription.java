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
import io.github.fsoaidev.wsgdcodec.api.MessageDirection;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.internal.converter.Converted;
import io.github.fsoaidev.wsgdcodec.internal.converter.EnumConverter;
import io.github.fsoaidev.wsgdcodec.internal.converter.NumberConverter;
import io.github.fsoaidev.wsgdcodec.internal.converter.NumberEncoder;
import io.github.fsoaidev.wsgdcodec.internal.converter.TextConverter;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.ByteOrder;
import io.github.fsoaidev.wsgdcodec.internal.model.ConstantDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

/**
 * Description with all that its messages share, ready to be used. Threads can share it: nothing in it changes.
 */
public final class PreparedDescription {

    /** How to find the content of a message. */
    private final MessageLayout layout;

    /** Finds the types. */
    private final TypeResolver types;

    /** Finds the names of the values of the enums. */
    private final EnumConverter enums;

    /** Converts the texts. */
    private final TextConverter texts;

    /** Options of the application. */
    private final CodecOptions options;

    /** Byte order at the start of each message. */
    private final ByteOrder firstOrder;

    /** Gives the values that need no calculation. */
    private final PlainValues plainValues;

    /** Values of the constants, by name. */
    private final Map<String, Object> constants = new HashMap<>();

    /** Cases of the switches on a value, by the place of the switch. */
    private final Map<SourceLocation, SwitchTable> tables = new ConcurrentHashMap<>();

    /** Names used by the expressions. */
    private final Map<String, Integer> usedNames;

    /** Variables of the global data. */
    private final List<Statement> globals;

    /** Type of the header. */
    private final ResolvedType header;

    /** Main type of a message sent by the side "from", or of any message. */
    private final MainType fromSide;

    /** Main type of a message sent by the side "to", or of any message. */
    private final MainType toSide;

    /**
     * Main type, ready to be used.
     *
     * @param type the type
     * @param selection choice of the content, if the type is a switch
     */
    public record MainType(ResolvedType type, Optional<Selection> selection) {
    }

    /**
     * Prepares a description.
     *
     * @param description the description
     * @param options options of the application
     */
    public PreparedDescription(Description description, CodecOptions options) {
        this.layout = description.message();
        this.options = options;
        types = new TypeResolver(description.types());
        enums = new EnumConverter(description.types().values());
        texts = new TextConverter(options.stringCharset());
        firstOrder = description.byteOrder().orElse(ByteOrder.BIG_ENDIAN);
        plainValues = new PlainValues(types, enums);
        // Calculated just after the loading. The others stop the operation that needs them (ADR 0029).
        for (ConstantDefinition one : description.constants().values()) {
            plainValues.find(one.value()).ifPresent(value -> constants.put(one.name(), exact(one, value)));
        }
        usedNames = description.usedNames();
        globals = layout.globalType().map(types::find).flatMap(ResolvedType::definition)
                .map(type -> ((TypeDefinition.Structure) type).body()).orElse(List.of());
        header = types.find(layout.headerType());
        fromSide = mainType(layout.fromSide());
        toSide = mainType(layout.toSide());
    }

    /**
     * Keeps a constant as a float if its type is one: a comparable value can be an integer.
     *
     * @param constant the constant
     * @param value its value
     * @return the value of its type
     */
    private Object exact(ConstantDefinition constant, Object value) {
        return AssignedValues.fit(types.find(constant.type()), value, enums).orElse(value);
    }

    /**
     * Prepares a main type.
     *
     * @param main the main type
     * @return the same, ready to be used
     */
    private MainType mainType(MessageLayout.MainType main) {
        ResolvedType type = types.find(main.name());
        ResolvedType given = type.with(
                main.argument().map(one -> new Extent(Extent.Kind.EXPRESSION, Optional.of(one))), ResolvedType.NONE);
        return new MainType(given, type.definition().orElseThrow() instanceof TypeDefinition.Switch one
                ? Optional.of(selection(given, one)) : Optional.empty());
    }

    /**
     * Prepares the choice of a switch used as a type.
     *
     * @param type the type, with the value given to the switch
     * @param definition the switch
     * @return the choice
     */
    Selection selection(ResolvedType type, TypeDefinition.Switch definition) {
        if (!definition.onValue()) {
            return new Selection.ByCondition(definition.cases());
        }
        // The loader refuses a switch on a value that receives none.
        return selection(type.argument().flatMap(Extent::value).orElseThrow(), definition.cases(),
                definition.location());
    }

    /**
     * Prepares the choice of a switch on a value. Its cases are sorted for the first message that needs it, then kept.
     *
     * @param selector the value
     * @param cases the cases
     * @param location place of the switch, which no other one has
     * @return the choice
     */
    Selection selection(Expression selector, List<Statement.Case> cases, SourceLocation location) {
        SwitchTable table = tables.get(location);
        if (table == null) {
            table = new SwitchTable(cases, plainValues);
            tables.put(location, table);
        }
        return new Selection.ByValue(selector, table);
    }

    /**
     * Creates a calculator of expressions.
     *
     * @param fields gives the values of the fields
     * @param limits counts the work
     * @return the calculator
     */
    public ExpressionEvaluator evaluator(
            BiFunction<Expression.Reference, String, Object> fields, LimitGuard limits) {
        return new ExpressionEvaluator(
                name -> Optional.ofNullable(constants.get(name)).or(() -> plainValues.member(name)), fields, limits);
    }

    /**
     * Gives a calculated value to a variable. It is the raw value: what the type specifies applies to it, as for a
     * field (AMB-47).
     *
     * @param type type of the variable
     * @param value the value
     * @param location its place
     * @return the value of the variable
     */
    FieldValue assigned(ResolvedType type, Object value, SourceLocation location) {
        Object raw = fitted(type, value, location);
        if (raw instanceof String text) {
            return new FieldValue(Converted.of(text), text);
        }
        long bits = type.isEnum() || !type.basic().orElseThrow().isNumber()
                ? (Long) raw : NumberEncoder.bits(type.basic().get(), (Number) raw);
        return value(type, bits & -1L >>> Long.SIZE - type.bits());
    }

    /**
     * Gives a new value to a variable or to a field, for {@code set}. It is the final value: no transformation applies
     * to it.
     *
     * @param type its type
     * @param value the value
     * @param location its place
     * @return the new value
     */
    FieldValue changed(ResolvedType type, Object value, SourceLocation location) {
        Specifications specifications = type.specifications();
        if (specifications.quantum().isPresent() || specifications.offset().isPresent()) {
            boolean isInteger = PlainValues.number(specifications.quantum(), 1L) instanceof Long
                    && PlainValues.number(specifications.offset(), 0L) instanceof Long
                    && type.basic().orElseThrow().isInteger();
            Object plain = isInteger ? PlainValues.comparable(value) : value;
            if (!(plain instanceof Number number) || isInteger && !(plain instanceof Long)) {
                throw misfit(location);
            }
            Number result = isInteger ? (Number) number.longValue() : (Number) number.doubleValue();
            return new FieldValue(Converted.of(result), result);
        }
        Object raw = fitted(type, value, location);
        if (type.definition().orElse(null) instanceof TypeDefinition.Enumeration enumeration) {
            return new FieldValue(enums.name(enumeration, (Long) raw), raw);
        }
        if (type.basic().orElseThrow().kind() == BasicType.Kind.BOOLEAN) {
            return new FieldValue(Converted.of(raw.equals(1L)), raw);
        }
        return new FieldValue(Converted.of(raw), raw);
    }

    /**
     * Gives a value to a type, and checks that it fits (FR-DEC-027).
     *
     * @param type the type
     * @param value the value
     * @param location its place
     * @return the value of the type
     */
    private Object fitted(ResolvedType type, Object value, SourceLocation location) {
        Object raw = AssignedValues.fit(type, value, enums).orElseThrow(() -> misfit(location));
        if (raw instanceof String text && type.argument().isPresent()) {
            try {
                texts.sizedText(text, PlainValues.size(type.argument().get()), type.endsAtLine());
            } catch (CodecFailure failure) {
                throw failure.code() == ErrorCode.UNSUPPORTED_CONSTRUCT ? failure : misfit(location);
            }
        }
        return raw;
    }

    /**
     * Creates the failure of a value that does not fit.
     *
     * @param location its place
     * @return the failure, to be thrown
     */
    private static CodecFailure misfit(SourceLocation location) {
        return Operations.noResult("the value does not fit the type of the variable", location);
    }

    /**
     * Names of the fields that the expressions use.
     *
     * @return the last part of each name, with the largest number of parts
     */
    Map<String, Integer> usedNames() {
        return usedNames;
    }

    /**
     * Variables of the global data (W-17).
     *
     * @return the variables, in the order of the text; empty if there is no global data
     */
    List<Statement> globals() {
        return globals;
    }

    /**
     * Finds the main type of a message.
     *
     * @param direction side that sends the message, if the caller gives it
     * @return the main type
     */
    public MainType mainType(Optional<MessageDirection> direction) {
        if (layout.needsDirection() && direction.isEmpty()) {
            throw CodecFailure.because(ErrorCode.DIRECTION_REQUIRED,
                    "the description has one main type for each direction: the direction must be given").build();
        }
        return direction.equals(Optional.of(MessageDirection.TO)) ? toSide : fromSide;
    }

    /**
     * Gives the value of a field made of bits.
     *
     * @param type its type
     * @param bits its bits, as an unsigned number
     * @return the value
     */
    public FieldValue value(ResolvedType type, long bits) {
        if (type.definition().orElse(null) instanceof TypeDefinition.Enumeration enumeration) {
            long raw = enums.rawValue(enumeration, bits);
            return new FieldValue(enums.name(enumeration, raw), raw);
        }
        BasicType basic = type.basic().orElseThrow();
        if (basic.kind() == BasicType.Kind.BOOLEAN) {
            return new FieldValue(NumberConverter.booleanValue(bits), bits == 0 ? 0L : 1L);
        }
        Number raw = NumberConverter.rawValue(basic, bits);
        Specifications specifications = type.specifications();
        if (specifications.noStatement().isPresent() && NumberConverter.isNoStatement(
                basic, raw, PlainValues.number(specifications.noStatement().get()))) {
            return new FieldValue(new Converted(null, List.of()), raw);
        }
        Number value = NumberConverter.transform(raw, PlainValues.number(specifications.quantum(), 1L),
                PlainValues.number(specifications.offset(), 0L));
        return new FieldValue(new Converted(value, List.of()), value);
    }

    /**
     * How to find the content of a message.
     *
     * @return the settings of the protocol file
     */
    public MessageLayout layout() {
        return layout;
    }

    /**
     * Finds the types.
     *
     * @return the resolver
     */
    public TypeResolver types() {
        return types;
    }

    /**
     * Converts the enums.
     *
     * @return the converter
     */
    public EnumConverter enums() {
        return enums;
    }

    /**
     * Converts the texts.
     *
     * @return the converter
     */
    public TextConverter texts() {
        return texts;
    }

    /**
     * Options of the application.
     *
     * @return the options
     */
    public CodecOptions options() {
        return options;
    }

    /**
     * Byte order at the start of each message.
     *
     * @return the order
     */
    public ByteOrder firstOrder() {
        return firstOrder;
    }

    /**
     * Gives the values that need no calculation.
     *
     * @return the finder
     */
    public PlainValues plainValues() {
        return plainValues;
    }

    /**
     * Type of the header.
     *
     * @return the type
     */
    public ResolvedType header() {
        return header;
    }
}
