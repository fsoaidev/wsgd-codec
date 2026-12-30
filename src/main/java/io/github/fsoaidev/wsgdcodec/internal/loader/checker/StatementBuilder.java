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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.BlockContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.BreakStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ByteOrderContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ByteOrderStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.CallStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.CaseValueContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ConditionCaseContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ContinueStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.DecoderStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.DoStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.FieldNameContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.FieldStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.IfStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.InlineBitfieldContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.InlineStructContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.InlineSwitchContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.InlineSwitchExprContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.LoopStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.MovePositionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.NamedPositionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.PrintClauseContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ReturnStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.SetStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.StatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.TextCommandContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.TextStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ValueCaseContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.VarStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.WhileStatementContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.WordContext;
import io.github.fsoaidev.wsgdcodec.internal.model.ByteOrder;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.FieldType;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.TerminalNode;

/**
 * Builds the content of types and of functions, and checks it.
 *
 * <p>The methods that call one another for nested contents use plain loops. A stream or a lambda would add
 * several calls to the stack at each level, and deep contents would exhaust it (CWE-674).
 */
final class StatementBuilder {

    /** Sizes that a bitfield can have. */
    private static final List<Integer> BITFIELD_SIZES = List.of(8, 16, 24, 32);

    /** Builds the expressions. */
    private final ExpressionBuilder expressions;

    /** Builds the types. */
    private final TypeBuilder types;

    /** Receives the names. */
    private final Registry registry;

    /** Receives the diagnostics. */
    private final Remarks remarks;

    /** Number of loops that hold the current statement, in the same structure. */
    private int openLoops;

    /**
     * Creates a builder for one text.
     *
     * @param expressions builds the expressions of the same text
     * @param types builds the types of the same text
     * @param context what the whole description shares
     */
    StatementBuilder(ExpressionBuilder expressions, TypeBuilder types, LoadContext context) {
        this.expressions = expressions;
        this.types = types;
        this.registry = context.registry();
        this.remarks = context.remarks();
    }

    /**
     * What holds the statements.
     */
    enum Holder {

        /** A type: it returns nothing. */
        TYPE,

        /** A function that returns nothing. */
        PROCEDURE,

        /** A function that returns a value. */
        FUNCTION
    }

    /**
     * Builds the content of a block.
     *
     * @param block the block
     * @param holder what holds it
     * @return the statements that have an effect
     */
    List<Statement> build(BlockContext block, Holder holder) {
        return build(block.statement(), holder);
    }

    /**
     * Builds a sequence of statements.
     *
     * @param syntax the statements
     * @param holder what holds them
     * @return the statements that have an effect
     */
    private List<Statement> build(List<StatementContext> syntax, Holder holder) {
        List<Statement> statements = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (StatementContext one : syntax) {
            reportRepeated(one, names);
            build(one, holder).ifPresent(statements::add);
        }
        return statements;
    }

    /**
     * Reports a variable whose name already exists in the same sequence of statements: the documentation forbids it
     * (AMB-48). Two fields can share a name.
     *
     * @param syntax a statement
     * @param names names met so far in the sequence; receives the one of this statement
     */
    private void reportRepeated(StatementContext syntax, Set<String> names) {
        WordContext word = switch (syntax) {
            case FieldStatementContext field -> field.fieldName().word();
            case InlineStructContext struct -> struct.fieldName().word();
            case InlineBitfieldContext bitfield -> bitfield.fieldName().word();
            case VarStatementContext variable -> variable.word();
            default -> null;
        };
        if (word != null && !names.add(word.getText()) && syntax instanceof VarStatementContext) {
            remarks.add(DiagnosticCode.DISCOURAGED_NAME,
                    "the documentation of WSGD forbids a variable that takes the name '" + word.getText()
                            + "', already used", expressions.locate(word));
        }
    }

    /**
     * Builds one statement.
     *
     * @param syntax the statement
     * @param holder what holds it
     * @return the statement, or empty if it has no effect
     */
    private Optional<Statement> build(StatementContext syntax, Holder holder) {
        SourceLocation location = expressions.locate(syntax);
        if (isForLater(syntax)) {
            remarks.notYet("'" + syntax.getStart().getText() + "'", location);
        }
        return switch (syntax) {
            case FieldStatementContext field -> {
                reportHidden(field.HIDE(), location);
                FieldType type = types.field(field.typeUse());
                yield Optional.of(new Statement.Field(fieldName(field.fieldName(), !type.dimensions().isEmpty()),
                            type, location));
            }
            case InlineStructContext struct -> {
                reportHidden(struct.HIDE(), location);
                ignorePrint(struct.printClause());
                int outside = openLoops;
                openLoops = 0;
                List<Statement> body = build(struct.block(), holder);
                openLoops = outside;
                FieldType type = new FieldType.InlineStruct(body, types.dimensions(struct.dimension()));
                yield Optional.of(new Statement.Field(fieldName(struct.fieldName(), !type.dimensions().isEmpty()),
                            type, location));
            }
            case InlineBitfieldContext bitfield -> {
                reportHidden(bitfield.HIDE(), location);
                int bits = bitfieldSize(bitfield.BITFIELD_SIZE(), location);
                FieldType type = new FieldType.InlineBitfield(bits, members(bitfield.block(), bits),
                        types.dimensions(bitfield.dimension()));
                yield Optional.of(new Statement.Field(fieldName(bitfield.fieldName(), !type.dimensions().isEmpty()),
                            type, location));
            }
            case VarStatementContext variable -> Optional.of(variable(variable, location));
            case SetStatementContext set -> Optional.of(assignment(set, location));
            case InlineSwitchContext one -> Optional.of(new Statement.ValueSwitch(
                    expressions.build(one.expression()),
                    valueCases(one.valueCases().valueCase(), Optional.empty(), holder), location));
            case InlineSwitchExprContext one -> Optional.of(new Statement.ConditionSwitch(
                    conditionCases(one.conditionCases().conditionCase(), holder), location));
            case IfStatementContext choice -> Optional.of(choice(choice, holder, location));
            case WhileStatementContext loop -> Optional.of(new Statement.Loop(Statement.LoopKind.WHILE,
                    expressions.build(loop.condition().expression()), loopBody(loop.block(), holder), location));
            case DoStatementContext loop -> {
                // The content comes first in the text, and so do its diagnostics.
                List<Statement> body = loopBody(loop.block(), holder);
                yield Optional.of(new Statement.Loop(Statement.LoopKind.DO_WHILE,
                        expressions.build(loop.condition().expression()), body, location));
            }
            case LoopStatementContext loop -> Optional.of(new Statement.Loop(
                    loop.LOOP_SIZE_BYTES() == null
                            ? Statement.LoopKind.SIZE_IN_BITS : Statement.LoopKind.SIZE_IN_BYTES,
                    expressions.build(loop.expression()), loopBody(loop.block(), holder), location));
            case ContinueStatementContext _ -> Optional.of(jump(false, location));
            case BreakStatementContext _ -> Optional.of(jump(true, location));
            case ReturnStatementContext end -> Optional.of(returned(end, holder, location));
            case CallStatementContext call -> Optional.of(new Statement.Invocation(
                    expressions.call(call.reference(), call.arguments()), location));
            case DecoderStatementContext decoder -> Optional.of(new Statement.DecoderChange(
                    expressions.decoder(decoder.word().getText(), location), location));
            case NamedPositionContext position -> Optional.of(namedPosition(position, location));
            case MovePositionContext move -> Optional.of(new Statement.PositionMove(
                    move.MOVE_POSITION_BYTES() != null, expressions.build(move.expression()), location));
            case ByteOrderStatementContext order -> Optional.of(new Statement.ByteOrderChange(
                    byteOrder(order.byteOrder()), location));
            case TextStatementContext text -> textCommand(text.textCommand());
            default -> {
                // Commands without effect: output, and the checks of the end of the data.
                remarks.ignored(syntax.getStart().getText(), location);
                yield Optional.empty();
            }
        };
    }

    /**
     * Builds the content of a loop.
     *
     * @param block the content
     * @param holder what holds the loop
     * @return the statements that have an effect
     */
    private List<Statement> loopBody(BlockContext block, Holder holder) {
        openLoops++;
        List<Statement> body = build(block, holder);
        openLoops--;
        return body;
    }

    /**
     * Builds {@code break} or {@code continue}, and reports it outside the loops of its structure (AMB-53).
     *
     * @param leaves true to leave the loop
     * @param location its place
     * @return the statement
     */
    private Statement.Jump jump(boolean leaves, SourceLocation location) {
        if (openLoops == 0) {
            remarks.notYet("a 'break' or a 'continue' outside the loops of its structure", location);
        }
        return new Statement.Jump(leaves, location);
    }

    /**
     * Tells whether the operations do not handle a statement yet. The commands that only stand in a function are
     * reported with it.
     *
     * @param syntax the statement
     * @return true if an operation that reaches it fails
     */
    private static boolean isForLater(StatementContext syntax) {
        return switch (syntax) {
            case CallStatementContext _, DecoderStatementContext _, NamedPositionContext _,
                    MovePositionContext _ -> true;
            default -> false;
        };
    }

    /**
     * Builds the members of a bitfield, and checks that they fit in it.
     *
     * @param block the members
     * @param bits size of the bitfield
     * @return the members, with the variables
     */
    List<Statement> members(BlockContext block, int bits) {
        List<Statement> members = new ArrayList<>();
        int used = 0;
        Set<String> names = new HashSet<>();
        for (StatementContext syntax : block.statement()) {
            SourceLocation location = expressions.locate(syntax);
            reportRepeated(syntax, names);
            switch (syntax) {
                case FieldStatementContext field -> {
                    reportHidden(field.HIDE(), location);
                    TypeBuilder.Checked member = types.member(field.typeUse());
                    used += member.shape().bits();
                    if (used > bits) {
                        throw Problems.invalid("the members exceed the " + bits + " bits of the bitfield", location);
                    }
                    members.add(new Statement.Field(fieldName(field.fieldName(), !member.type().dimensions().isEmpty()),
                            member.type(), location));
                }
                case VarStatementContext variable -> members.add(variable(variable, location));
                case SetStatementContext set -> members.add(assignment(set, location));
                default -> throw Problems.invalid("a bitfield holds only fields, 'var' and 'set'", location);
            }
        }
        return members;
    }

    /**
     * Reads the size of a bitfield.
     *
     * @param word the word that holds the size
     * @param location its place
     * @return the size in bits
     */
    static int bitfieldSize(TerminalNode word, SourceLocation location) {
        int bits = size(word, "bitfield");
        if (!BITFIELD_SIZES.contains(bits)) {
            throw Problems.invalid("a bitfield has 8, 16, 24 or 32 bits", location);
        }
        return bits;
    }

    /**
     * Reads the size that ends a keyword.
     *
     * @param word the word that holds the size
     * @param keyword the keyword
     * @return the size, or 0 if it is far too large
     */
    static int size(TerminalNode word, String keyword) {
        String digits = word.getText().substring(keyword.length());
        // Two digits are enough for every valid size.
        return digits.length() > 2 ? 0 : Integer.parseInt(digits);
    }

    /**
     * Reports a {@code print} clause, which has no effect.
     *
     * @param clause the clause, or {@code null}
     */
    void ignorePrint(PrintClauseContext clause) {
        if (clause != null) {
            remarks.ignored("print", expressions.locate(clause));
        }
    }

    /**
     * Reads a byte order.
     *
     * @param command the command
     * @return the order
     */
    ByteOrder byteOrder(ByteOrderContext command) {
        if (command.AS_HOST() != null) {
            remarks.machineDependent("as_host", expressions.locate(command));
            return ByteOrder.AS_HOST;
        }
        return command.LITTLE_ENDIAN() == null ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
    }

    /**
     * Builds a command that shows a text.
     *
     * @param command the command
     * @return a statement for {@code error} and {@code fatal}; empty for the others, which have no effect
     */
    Optional<Statement> textCommand(TextCommandContext command) {
        SourceLocation location = expressions.locate(command);
        if (command.ERROR() != null || command.FATAL() != null) {
            return Optional.of(new Statement.ReportedProblem(command.FATAL() != null, location));
        }
        remarks.ignored(command.getStart().getText(), location);
        return Optional.empty();
    }

    /**
     * Builds the cases of a switch on a value.
     *
     * @param cases the cases
     * @param enumName name of the enum whose members can stand alone, if there is one
     * @param holder what holds them
     * @return the cases that a value can choose
     */
    List<Statement.Case> valueCases(List<ValueCaseContext> cases, Optional<String> enumName, Holder holder) {
        checkOneDefault(cases.stream().map(ValueCaseContext::DEFAULT).toList());
        List<Statement.Case> built = new ArrayList<>();
        for (ValueCaseContext one : cases) {
            built.add(new Statement.Case(
                    Optional.ofNullable(one.caseValue()).map(value -> caseValue(value, enumName)),
                    build(one.statement(), holder)));
        }
        return reachable(built, cases);
    }

    /**
     * Leaves out the cases that follow {@code default}. They are tried in the order of the text, and {@code default}
     * suits any value (AMB-56).
     *
     * @param built the cases
     * @param syntax the same, in the text
     * @return the cases up to {@code default}
     */
    private List<Statement.Case> reachable(List<Statement.Case> built, List<? extends ParserRuleContext> syntax) {
        for (int rank = 0; rank < built.size() - 1; rank++) {
            if (built.get(rank).label().isEmpty()) {
                remarks.add(DiagnosticCode.IGNORED_SPECIFICATION,
                        "the cases that follow 'default' have no effect", expressions.locate(syntax.get(rank + 1)));
                return List.copyOf(built.subList(0, rank + 1));
            }
        }
        return built;
    }

    /**
     * Builds the cases of a switch on conditions.
     *
     * @param cases the cases
     * @param holder what holds them
     * @return the cases that can be chosen
     */
    List<Statement.Case> conditionCases(List<ConditionCaseContext> cases, Holder holder) {
        checkOneDefault(cases.stream().map(ConditionCaseContext::DEFAULT).toList());
        List<Statement.Case> built = new ArrayList<>();
        for (ConditionCaseContext one : cases) {
            built.add(new Statement.Case(
                    Optional.ofNullable(one.expression()).map(expressions::build), build(one.statement(), holder)));
        }
        return reachable(built, cases);
    }

    /**
     * Refuses a second {@code default}.
     *
     * @param words the word of each case, or {@code null} if the case has a value
     */
    private void checkOneDefault(List<TerminalNode> words) {
        List<TerminalNode> defaults = words.stream().filter(Objects::nonNull).toList();
        if (defaults.size() > 1) {
            throw Problems.invalid("a switch has one 'default' at most",
                    expressions.locate(defaults.get(1).getSymbol()));
        }
    }

    /**
     * Builds the value of a case.
     *
     * @param syntax the value
     * @param enumName name of the enum whose members can stand alone, if there is one
     * @return the value
     */
    private Expression caseValue(CaseValueContext syntax, Optional<String> enumName) {
        if (syntax.text() != null) {
            return expressions.text(syntax.text());
        }
        if (syntax.scopedName() != null) {
            return expressions.constant(syntax.scopedName());
        }
        if (syntax.anyWord() != null) {
            String member = syntax.anyWord().getText();
            SourceLocation location = expressions.locate(syntax);
            return expressions.constant(enumName.orElseThrow(() ->
                    Problems.undefined("constant", member, location)) + "::" + member, location);
        }
        return ExpressionBuilder.integer(
                syntax.INTEGER().getText(), syntax.MINUS() != null, expressions.locate(syntax));
    }

    /**
     * Builds a variable.
     *
     * @param syntax the variable
     * @param location place of its first word
     * @return the statement
     */
    private Statement variable(VarStatementContext syntax, SourceLocation location) {
        reportHidden(syntax.HIDE(), location);
        FieldType.Named type = types.variable(syntax.typeUse());
        String name = syntax.word().getText();
        remarks.checkName(name, expressions.locate(syntax.word()));
        registry.declareField(name, !type.dimensions().isEmpty());
        return new Statement.Variable(name, type, expressions.build(syntax.expression()), location);
    }

    /**
     * Builds a command {@code set}.
     *
     * @param syntax the command
     * @param location its place
     * @return the statement
     */
    private Statement assignment(SetStatementContext syntax, SourceLocation location) {
        Expression.Reference target = expressions.reference(syntax.reference());
        if (target.segments().getLast().indexes().isEmpty()) {
            registry.useWithoutIndex(target.segments().getLast().name(), location);
        }
        return new Statement.Assignment(target, expressions.build(syntax.expression()), location);
    }

    /**
     * Builds an {@code if} with its {@code else}.
     *
     * @param syntax the statement
     * @param holder what holds it
     * @param location its place
     * @return the statement
     */
    private Statement choice(IfStatementContext syntax, Holder holder, SourceLocation location) {
        List<Statement.Branch> branches = new ArrayList<>();
        int conditions = syntax.condition().size();
        List<BlockContext> blocks = syntax.block();
        for (int i = 0; i < conditions; i++) {
            branches.add(new Statement.Branch(
                    expressions.build(syntax.condition().get(i).expression()), build(blocks.get(i), holder)));
        }
        List<Statement> otherwise = blocks.size() > conditions ? build(blocks.getLast(), holder) : List.of();
        return new Statement.If(branches, otherwise, location);
    }

    /**
     * Builds a {@code return}.
     *
     * @param syntax the command
     * @param holder what holds it
     * @param location its place
     * @return the statement
     */
    private Statement returned(ReturnStatementContext syntax, Holder holder, SourceLocation location) {
        boolean hasValue = syntax.expression() != null;
        if (holder == Holder.TYPE || hasValue != (holder == Holder.FUNCTION)) {
            throw Problems.invalid(switch (holder) {
                case TYPE -> "'return' stands only in a function";
                case PROCEDURE -> "a function of type void returns no value";
                case FUNCTION -> "this function must return a value";
            }, location);
        }
        return new Statement.Return(Optional.ofNullable(syntax.expression()).map(expressions::build), location);
    }

    /**
     * Builds a command on a named position.
     *
     * @param syntax the command
     * @param location its place
     * @return the statement
     */
    private Statement namedPosition(NamedPositionContext syntax, SourceLocation location) {
        String name = syntax.word().getText();
        boolean saves = syntax.SAVE_POSITION() != null;
        if (saves) {
            registry.declarePosition(name);
        } else {
            registry.use(Registry.Use.POSITION, name, location);
        }
        return new Statement.PositionMark(saves, name, location);
    }

    /**
     * Reads the name of a field, and records it.
     *
     * @param syntax the name
     * @param isArray true if the field is an array
     * @return the name, or empty for an unnamed field
     */
    private Optional<String> fieldName(FieldNameContext syntax, boolean isArray) {
        if (syntax.word() == null) {
            return Optional.empty();
        }
        String name = syntax.word().getText();
        remarks.checkName(name, expressions.locate(syntax));
        registry.declareField(name, isArray);
        return Optional.of(name);
    }

    /**
     * Reports {@code hide}, which has no effect (FR-DSC-008).
     *
     * @param word the word, or {@code null}
     * @param location its place
     */
    private void reportHidden(TerminalNode word, SourceLocation location) {
        if (word != null) {
            remarks.ignored("hide", location);
        }
    }
}
