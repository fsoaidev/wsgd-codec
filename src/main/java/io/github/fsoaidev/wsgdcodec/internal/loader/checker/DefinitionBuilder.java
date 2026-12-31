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
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.AliasDefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.BitfieldDeclarationContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.BitfieldDefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ByteOrderDefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ConstDefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.DefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.EnumCopyContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.EnumDeclarationContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.EnumDefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.EnumEntryContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.FunctionDefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ParameterContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.StructDeclarationContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.StructDefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.SwitchDeclarationContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.SwitchDefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.SwitchExprDefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.TextCommandDefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.parser.SourceText;
import io.github.fsoaidev.wsgdcodec.internal.model.ConstantDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.FieldType;
import io.github.fsoaidev.wsgdcodec.internal.model.FunctionDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.FunctionDefinition.Direction;
import io.github.fsoaidev.wsgdcodec.internal.model.FunctionDefinition.Parameter;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.antlr.v4.runtime.tree.TerminalNode;

/**
 * Builds the definitions of one file, and adds them to the registry.
 */
public final class DefinitionBuilder {

    /** Largest size of an enum, in bits. */
    private static final int LARGEST_ENUM = 32;

    /** Builds the expressions. */
    private final ExpressionBuilder expressions;

    /** Builds the types. */
    private final TypeBuilder types;

    /** Builds the content of the types. */
    private final StatementBuilder statements;

    /** Receives the names. */
    private final Registry registry;

    /** Receives the diagnostics. */
    private final Remarks remarks;

    /** Highest number of enums that expand one another. */
    private final long maximumNesting;

    /**
     * Creates a builder for one file.
     *
     * @param source text of the file
     * @param context what the whole description shares
     */
    DefinitionBuilder(SourceText source, LoadContext context) {
        this.expressions = new ExpressionBuilder(source, context);
        this.types = new TypeBuilder(expressions, context);
        this.statements = new StatementBuilder(expressions, types, context);
        this.registry = context.registry();
        this.remarks = context.remarks();
        this.maximumNesting = context.options().limit(Limit.TEXT_NESTING);
    }

    /**
     * Builds a definition, other than an include.
     *
     * @param syntax the definition
     */
    public void build(DefinitionContext syntax) {
        SourceLocation location = expressions.locate(syntax);
        switch (syntax) {
            case EnumDeclarationContext one -> registry.declareType(TypeShape.of(TypeShape.Category.ENUM,
                    one.IDENTIFIER().getText(), enumSize(one.ENUM_SIZE(), location)), location);
            case BitfieldDeclarationContext one -> registry.declareType(TypeShape.of(TypeShape.Category.BITFIELD,
                    one.IDENTIFIER().getText(), StatementBuilder.bitfieldSize(one.BITFIELD_SIZE(), location)),
                    location);
            case StructDeclarationContext one -> registry.declareType(TypeShape.of(TypeShape.Category.STRUCT,
                    one.IDENTIFIER().getText(), 0), location);
            case SwitchDeclarationContext one -> registry.declareType(TypeShape.of(TypeShape.Category.SWITCH,
                    one.IDENTIFIER().getText(), 0), location);
            case EnumCopyContext one -> enumeration(one.ENUM_SIZE(), one.IDENTIFIER(), List.of(), location);
            case EnumDefinitionContext one ->
                    enumeration(one.ENUM_SIZE(), one.IDENTIFIER(), one.enumEntry(), location);
            case BitfieldDefinitionContext one -> bitfield(one, location);
            case StructDefinitionContext one -> structure(one, location);
            case SwitchDefinitionContext one -> valueSwitch(one, location);
            case SwitchExprDefinitionContext one -> conditionSwitch(one, location);
            case AliasDefinitionContext one -> alias(one, location);
            case ConstDefinitionContext one -> constant(one, location);
            case FunctionDefinitionContext one -> function(one, location);
            case ByteOrderDefinitionContext one ->
                    registry.setByteOrder(statements.byteOrder(one.byteOrder()), location);
            case TextCommandDefinitionContext one -> statements.textCommand(one.textCommand()).ifPresent(_ ->
                    // Nothing can avoid a command that stands outside the types: it is reached now.
                    remarks.add(DiagnosticCode.REPORTED_BY_DESCRIPTION,
                            "the description reports a problem", location));
            default -> remarks.ignored(syntax.getStart().getText(), location);
        }
    }

    /**
     * Builds an enum.
     *
     * @param word the word that holds the size
     * @param names name of the enum, then of its base if it has one
     * @param entries members added by this enum
     * @param location place of the definition
     */
    private void enumeration(
            TerminalNode word, List<TerminalNode> names, List<EnumEntryContext> entries, SourceLocation location) {
        String name = names.getFirst().getText();
        TypeShape shape = TypeShape.of(TypeShape.Category.ENUM, name, enumSize(word, location));
        Optional<TypeDefinition.Enumeration> base =
                names.size() == 1 ? Optional.empty() : Optional.of(base(names.get(1).getText(), location));
        registry.startType(name, shape, location);
        List<TypeDefinition.Member> members = new ArrayList<>();
        Set<String> added = new HashSet<>();
        // A first member without a number is 0, even if the base has members (AMB-57).
        Optional<Long> last = Optional.empty();
        for (EnumEntryContext entry : entries) {
            String member = entry.anyWord().getText();
            SourceLocation place = expressions.locate(entry);
            if (!added.add(member) || base.isPresent() && registry.hasMember(base.get().name(), member)) {
                // Both values have this name. Alone, it stands for the first one (AMB-58).
                remarks.add(DiagnosticCode.DISCOURAGED_NAME, "the enum member " + Problems.quoted(member)
                        + " is already defined: its name stands for the first value", place);
            }
            long value = value(entry, last, place);
            last = Optional.of(value);
            members.add(new TypeDefinition.Member(member, value));
        }
        registry.defineMembers(name, added);
        registry.defineType(new TypeDefinition.Enumeration(name, shape.bits(), base, members, location));
    }

    /**
     * Finds the enum that another one copies or expands.
     *
     * @param name name of the enum, or of an alias of it
     * @param location place of the use
     * @return the enum
     */
    private TypeDefinition.Enumeration base(String name, SourceLocation location) {
        TypeShape shape = registry.useType(name, location);
        if (shape.category() != TypeShape.Category.ENUM || shape.isArray()) {
            throw Problems.invalid(Problems.quoted(name) + " is not an enum", location);
        }
        if (!(registry.findType(shape.root()).orElse(null) instanceof TypeDefinition.Enumeration base)) {
            throw Problems.undefined("enum", name, location);
        }
        long depth = 1;
        Optional<TypeDefinition.Enumeration> next = base.base();
        while (next.isPresent()) {
            depth++;
            next = next.get().base();
        }
        // Each search in an enum follows its bases: their number is bounded, as any nesting.
        if (depth > maximumNesting) {
            throw CodecFailure.because(ErrorCode.LIMIT_EXCEEDED,
                    "more than " + maximumNesting + " enums expand one another")
                    .limit(Limit.TEXT_NESTING).location(location).build();
        }
        return base;
    }

    /**
     * Reads the value of a member.
     *
     * @param entry the member
     * @param last value of the previous member
     * @param location place of the member
     * @return the value
     */
    private static long value(EnumEntryContext entry, Optional<Long> last, SourceLocation location) {
        if (entry.INTEGER() != null) {
            return ExpressionBuilder.integer(entry.INTEGER().getText(), entry.MINUS() != null, location).value();
        }
        if (last.isEmpty()) {
            return 0;
        }
        if (last.get() == Long.MAX_VALUE) {
            throw Problems.because(ErrorCode.ARITHMETIC_OVERFLOW, "the value exceeds 64 bits", location);
        }
        return last.get() + 1;
    }

    /**
     * Reads the size of an enum.
     *
     * @param word the word that holds the size
     * @param location its place
     * @return the size in bits
     */
    private static int enumSize(TerminalNode word, SourceLocation location) {
        int bits = StatementBuilder.size(word, "enum");
        if (bits < 1 || bits > LARGEST_ENUM) {
            throw Problems.invalid("an enum has 1 to 32 bits", location);
        }
        return bits;
    }

    /**
     * Builds a bitfield.
     *
     * @param syntax the definition
     * @param location its place
     */
    private void bitfield(BitfieldDefinitionContext syntax, SourceLocation location) {
        String name = syntax.IDENTIFIER().getText();
        int bits = StatementBuilder.bitfieldSize(syntax.BITFIELD_SIZE(), location);
        registry.startType(name, TypeShape.of(TypeShape.Category.BITFIELD, name, bits), location);
        registry.defineType(new TypeDefinition.Bitfield(
                name, bits, statements.members(syntax.block(), bits), location));
    }

    /**
     * Builds a structure.
     *
     * @param syntax the definition
     * @param location its place
     */
    private void structure(StructDefinitionContext syntax, SourceLocation location) {
        String name = syntax.IDENTIFIER().getText();
        registry.startType(name, TypeShape.of(TypeShape.Category.STRUCT, name, 0), location);
        statements.ignorePrint(syntax.printClause());
        registry.defineType(new TypeDefinition.Structure(
                name, statements.build(syntax.block(), StatementBuilder.Holder.TYPE), location));
    }

    /**
     * Builds a switch on a value. Its second name, which is deprecated, is the enum of the members named alone.
     *
     * @param syntax the definition
     * @param location its place
     */
    private void valueSwitch(SwitchDefinitionContext syntax, SourceLocation location) {
        String name = syntax.IDENTIFIER(0).getText();
        registry.startType(name, TypeShape.of(TypeShape.Category.SWITCH, name, 0), location);
        registry.defineType(new TypeDefinition.Switch(name, true,
                statements.valueCases(syntax.valueCases().valueCase(),
                        Optional.ofNullable(syntax.IDENTIFIER(1)).map(TerminalNode::getText),
                        StatementBuilder.Holder.TYPE), location));
    }

    /**
     * Builds a switch on conditions.
     *
     * @param syntax the definition
     * @param location its place
     */
    private void conditionSwitch(SwitchExprDefinitionContext syntax, SourceLocation location) {
        String name = syntax.IDENTIFIER().getText();
        registry.startType(name, TypeShape.of(TypeShape.Category.SWITCH, name, 0), location);
        registry.defineType(new TypeDefinition.Switch(name, false,
                statements.conditionCases(syntax.conditionCases().conditionCase(), StatementBuilder.Holder.TYPE),
                location));
    }

    /**
     * Builds an alias, now or once its type is defined (AMB-64).
     *
     * @param syntax the definition
     * @param location its place
     */
    private void alias(AliasDefinitionContext syntax, SourceLocation location) {
        String name = syntax.IDENTIFIER().getText();
        registry.whenDefined(name, syntax.typeUse().IDENTIFIER().getText(), location,
                expressions.locate(syntax.typeUse()), () -> {
            // Before the name is known, so that an alias cannot name itself.
            TypeBuilder.Checked target = types.alias(syntax.typeUse());
            registry.startType(name, target.shape(), location);
            registry.defineType(new TypeDefinition.Alias(name, target.type(), location));
        });
    }

    /**
     * Builds a constant. It can only use constants that precede it, so that none depends on itself.
     *
     * @param syntax the definition
     * @param location its place
     */
    private void constant(ConstDefinitionContext syntax, SourceLocation location) {
        String type = syntax.IDENTIFIER().getText();
        TypeShape shape = registry.useType(type, location);
        if (!shape.isSimple() || shape.isArray()) {
            throw Problems.invalid("a constant cannot have the type " + Problems.quoted(type), location);
        }
        Expression value = expressions.buildWithoutFields(syntax.expression());
        for (Expression.ConstantName used : NamesInside.of(value).constants()) {
            if (!registry.hasConstant(used.name())) {
                throw Problems.undefined("constant", used.name(), used.location());
            }
        }
        registry.defineConstant(new ConstantDefinition(syntax.scopedName().getText(), type, value, location));
    }

    /**
     * Builds a function.
     *
     * @param syntax the definition
     * @param location its place
     */
    private void function(FunctionDefinitionContext syntax, SourceLocation location) {
        String returnType = syntax.IDENTIFIER(0).getText();
        boolean returnsNothing = BuiltIns.NO_TYPE.equals(returnType);
        if (!returnsNothing) {
            registry.useType(returnType, location);
        }
        List<Parameter> parameters = parameters(syntax.parameter());
        registry.defineFunction(new FunctionDefinition(
                syntax.IDENTIFIER(1).getText(), returnType, parameters,
                statements.build(syntax.block(), returnsNothing
                        ? StatementBuilder.Holder.PROCEDURE : StatementBuilder.Holder.FUNCTION),
                location));
    }

    /**
     * Builds the parameters of a function.
     *
     * @param syntax the parameters
     * @return the parameters
     */
    private List<Parameter> parameters(List<ParameterContext> syntax) {
        List<Parameter> parameters = new ArrayList<>();
        Set<String> names = new HashSet<>();
        boolean needsDefault = false;
        for (ParameterContext one : syntax) {
            SourceLocation location = expressions.locate(one);
            String name = one.word().getText();
            if (!names.add(name)) {
                throw Problems.duplicate("parameter", name, location);
            }
            if (needsDefault && one.expression() == null) {
                throw Problems.invalid("a default value is needed after a parameter that has one", location);
            }
            needsDefault = one.expression() != null;
            remarks.checkName(name, location);
            Direction direction = one.IN() != null ? Direction.IN
                    : one.OUT() != null ? Direction.OUT : Direction.IN_OUT;
            FieldType.Named type = types.parameter(one.typeUse());
            registry.declareField(name, !type.dimensions().isEmpty());
            parameters.add(new Parameter(direction, type, name,
                    Optional.ofNullable(one.expression()).map(expressions::build)));
        }
        return parameters;
    }
}
