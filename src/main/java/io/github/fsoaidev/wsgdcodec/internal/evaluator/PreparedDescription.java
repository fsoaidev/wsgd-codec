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
import io.github.fsoaidev.wsgdcodec.internal.converter.TextConverter;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.ConstantDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;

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

    /** Finds the fields that lead to a size. */
    private final SizeNames sizeNames;

    /** Places of the fields that lead to the sizes. */
    private final Set<SourceLocation> lengthPlaces;

    /** Tells which contents always give a key. */
    private final SteadyKeys steadyKeys;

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
        firstOrder = description.byteOrder()
                .map(one -> one.toJava()).orElse(ByteOrder.LITTLE_ENDIAN);
        plainValues = new PlainValues(types, enums);
        // Calculated just after the loading. The others stop the operation that needs them (ADR 0029).
        for (ConstantDefinition one : description.constants().values()) {
            plainValues.find(one.value()).ifPresent(value -> constants.put(one.name(), exact(one, value)));
        }
        usedNames = description.usedNames();
        sizeNames = new SizeNames(types, description.types().values());
        lengthPlaces = sizeNames.lengths();
        steadyKeys = new SteadyKeys(types, description.types().values(), sizeNames);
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
                name -> plainValues.member(name)
                        .or(() -> Optional.ofNullable(constants.get(name))), fields, limits);
    }

    /**
     * Prepares the transformation of the identifier, before any field is known.
     *
     * @param type type of the field
     * @param limits counts the work
     * @return the type, ready to convert values
     */
    public ResolvedType transformed(ResolvedType type, LimitGuard limits) {
        return transformed(type, name -> {
            throw Unsupported.construct("an identifier whose transformation uses another field");
        }, limits);
    }

    /**
     * Prepares the transformation of a field, if it has one.
     *
     * @param type type of the field
     * @param behind gives what an expression sees behind a name, or {@code null}
     * @param limits counts the work
     * @return the type, ready to convert values
     */
    ResolvedType transformed(
            ResolvedType type, Function<Expression.Reference, Map.Entry<String, Object>> behind, LimitGuard limits) {
        return Transformation.isIn(type.specifications()) ? type.transformedBy(
                new Transformation(this, type.specifications(), behind, limits)) : type;
    }

    /**
     * Gives a calculated value to a variable. It is the raw value: what the type specifies applies to it, as for a
     * field (AMB-47).
     *
     * @param type type of the variable
     * @param value the value, marked if it copies one that means "not provided": the variable means the same (AMB-16)
     * @param location its place
     * @return the value of the variable
     */
    FieldValue assigned(ResolvedType type, Object value, SourceLocation location) {
        Object raw = fitted(type, NoStatement.raw(value), location);
        if (value instanceof NoStatement) {
            return new FieldValue(new Converted(null, List.of()), raw);
        }
        if (raw instanceof String text) {
            return text(type, Converted.of(text));
        }
        if (type.definition().orElse(null) instanceof TypeDefinition.Enumeration enumeration) {
            return new FieldValue(enums.name(enumeration, (Long) raw), raw);
        }
        // Not turned into bits: a float would lose digits.
        return type.basic().orElseThrow().isNumber() ? number(type, (Number) raw)
                : new FieldValue(NumberConverter.booleanValue((Long) raw), raw);
    }

    /**
     * Gives the value of a text.
     *
     * @param type its type
     * @param text the text read, with what must be said about it
     * @return the value, without any content if it is the no-statement one
     */
    public FieldValue text(ResolvedType type, Converted text) {
        boolean isMissing = noStatementText(type).filter(text.value()::equals).isPresent();
        return new FieldValue(isMissing ? new Converted(null, text.remarks()) : text, text.value());
    }

    /**
     * Finds the no-statement value of a text (FR-DEC-007).
     *
     * @param type type of the text
     * @return the value, or empty if there is none. An empty text has no effect (ADR 0017)
     */
    public Optional<String> noStatementText(ResolvedType type) {
        return type.specifications().noStatement().map(one -> plainValues.find(one).map(String.class::cast)
                .orElseThrow(() -> Unsupported.construct("a value that must be calculated")))
                .filter(one -> !one.isEmpty());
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
     * Fields that can give a size, directly or through variables and {@code set} (ADR 0033).
     *
     * @return their places
     */
    public Set<SourceLocation> lengthPlaces() {
        return Set.copyOf(lengthPlaces);
    }

    /**
     * Tells whether the keys of a field can be taken for those of another field of the same structure: they do not
     * tell how many elements there are.
     *
     * @param location place of the field
     * @return true if they can
     */
    public boolean isConfusable(SourceLocation location) {
        return sizeNames.isConfusable(location);
    }

    /**
     * Tells which contents always give a key.
     *
     * @return what tells it
     */
    public SteadyKeys steadyKeys() {
        return steadyKeys;
    }

    /**
     * Names of the fields that an expression depends on, directly or through variables and {@code set}.
     *
     * @param expression the expression
     * @return the last part of each name
     */
    public Set<String> namesLeadingTo(Expression expression) {
        return sizeNames.namesLeadingTo(expression);
    }

    /**
     * Tells whether a size of the description is not a plain number.
     *
     * @return true if one of them must be found in each message
     */
    public boolean hasSizesToFind() {
        return sizeNames.hasSizesToFind();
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
            long raw = enums.rawValue(enumeration, type.isMember(), bits);
            return new FieldValue(enums.name(enumeration, raw), raw);
        }
        BasicType basic = type.basic().orElseThrow();
        if (basic.kind() == BasicType.Kind.BOOLEAN) {
            // The expressions see the raw value: 2 stays 2 (AMB-03).
            return new FieldValue(NumberConverter.booleanValue(bits), bits);
        }
        return number(type, NumberConverter.rawValue(basic, bits));
    }

    /**
     * Gives the value of a number: the no-statement one, or the result of its transformation.
     *
     * @param type its type
     * @param raw its raw value
     * @return the value
     */
    private static FieldValue number(ResolvedType type, Number raw) {
        Specifications specifications = type.specifications();
        if (specifications.noStatement().isPresent() && NumberConverter.isNoStatement(
                raw, PlainValues.number(specifications.noStatement().get()))) {
            return new FieldValue(new Converted(null, List.of()), raw);
        }
        if (type.transformation().isPresent()) {
            Number value = type.transformation().get().apply(raw);
            return new FieldValue(new Converted(value, List.of()), value);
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
