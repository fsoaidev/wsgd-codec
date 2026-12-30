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
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ArgumentsContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ConstantValueContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ExpressionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.FloatValueContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.IntegerValueContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.NestedValueContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.OperationContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.OperatorContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ReferenceContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ReferenceValueContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ScopedNameContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.SignedValueContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.TextContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.TextValueContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ValueContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.WordContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.parser.SourceText;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression.Chain;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression.Choice;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression.Link;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression.Segment;
import io.github.fsoaidev.wsgdcodec.internal.model.Operator;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTree;

/**
 * Builds expressions, and records the names they use. Calculates nothing (ADR 0011).
 *
 * <p>The methods that call one another for nested expressions use plain loops. A stream or a lambda would add
 * several calls to the stack at each level, and deep expressions would exhaust it (CWE-674).
 */
final class ExpressionBuilder {

    /** Number of digits that no 64-bit integer reaches, whatever the base. */
    private static final int TOO_MANY_DIGITS = 22;

    /** Digits that an octal number cannot have. */
    private static final Pattern NOT_OCTAL = Pattern.compile("[89]");

    /** Base of a number that starts with {@code 0}. */
    private static final int OCTAL = 8;

    /** Base of a number that starts with {@code 0x}. */
    private static final int HEXADECIMAL = 16;

    /** Text being built. */
    private final SourceText source;

    /** Receives the names. */
    private final Registry registry;

    /** Receives the diagnostics. */
    private final Remarks remarks;

    /** Names that {@code getenv} may read. */
    private final Set<String> environmentNames;

    /**
     * Creates a builder for one text.
     *
     * @param source the text
     * @param context what the whole description shares
     */
    ExpressionBuilder(SourceText source, LoadContext context) {
        this.source = source;
        this.registry = context.registry();
        this.remarks = context.remarks();
        this.environmentNames = context.options().allowedEnvironmentNames();
    }

    /**
     * Gives the place of a syntax element.
     *
     * @param element the element
     * @return the location of its first word
     */
    SourceLocation locate(ParserRuleContext element) {
        return source.locate(element.getStart());
    }

    /**
     * Gives the place of a word.
     *
     * @param word the word
     * @return its location
     */
    SourceLocation locate(Token word) {
        return source.locate(word);
    }

    /**
     * Builds an expression that can use the fields of the message.
     *
     * @param syntax the expression
     * @return the expression
     */
    Expression build(ExpressionContext syntax) {
        List<OperationContext> operations = syntax.operation();
        List<ExpressionContext> values = syntax.expression();
        if (values.isEmpty()) {
            return operation(operations.getFirst());
        }
        List<Choice> choices = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            choices.add(new Choice(operation(operations.get(i)), build(values.get(i))));
        }
        return new Expression.Conditional(choices, operation(operations.getLast()), locate(syntax));
    }

    /**
     * Builds an expression that must not depend on the message.
     *
     * @param syntax the expression
     * @return the expression
     */
    Expression buildWithoutFields(ExpressionContext syntax) {
        Expression expression = build(syntax);
        NamesInside.of(expression).references().stream().findFirst().ifPresent(reference -> {
            throw Problems.invalid("this expression cannot use a field or a variable", reference.location());
        });
        return expression;
    }

    /**
     * Builds the operators of an expression.
     *
     * <p>The operators are grouped one priority after the other, the tightest first. Only loops are used, so that a
     * long expression does not exhaust the stack.
     *
     * @param syntax the operation
     * @return the expression
     */
    private Expression operation(OperationContext syntax) {
        List<Expression> operands = new ArrayList<>();
        for (SignedValueContext operand : syntax.signedValue()) {
            operands.add(signedValue(operand));
        }
        List<Operator> operators = new ArrayList<>();
        SortedSet<Integer> priorities = new TreeSet<>();
        for (OperatorContext one : syntax.operator()) {
            Operator operator = Operator.of(one.getText());
            operators.add(operator);
            priorities.add(operator.priority());
        }
        for (int priority : priorities) {
            List<Expression> grouped = new ArrayList<>();
            List<Operator> remaining = new ArrayList<>();
            int next = 0;
            while (next < operands.size()) {
                Expression first = operands.get(next);
                List<Link> links = new ArrayList<>();
                while (next < operators.size() && operators.get(next).priority() == priority) {
                    links.add(new Link(operators.get(next), operands.get(next + 1)));
                    next++;
                }
                grouped.add(links.isEmpty() ? first : new Chain(first, links, first.location()));
                if (next < operators.size()) {
                    remaining.add(operators.get(next));
                }
                next++;
            }
            operands = grouped;
            operators = remaining;
        }
        return operands.getFirst();
    }

    /**
     * Builds a value and its signs. The sign of a plain number becomes a part of it.
     *
     * @param syntax the value
     * @return the expression
     */
    private Expression signedValue(SignedValueContext syntax) {
        ValueContext value = syntax.value();
        List<Operator> signs = syntax.children.stream()
                .filter(child -> child != value)
                .map(child -> Operator.of(child.getText()))
                .toList();
        SourceLocation location = locate(syntax);
        if (signs.stream().allMatch(sign -> sign == Operator.PLUS || sign == Operator.MINUS)) {
            boolean negative = signs.stream().filter(sign -> sign == Operator.MINUS).count() % 2 == 1;
            if (value instanceof IntegerValueContext) {
                return integer(value.getText(), negative, location);
            }
            if (value instanceof FloatValueContext) {
                return floatValue(value.getText(), negative, location);
            }
        }
        Expression operand = value(value);
        return signs.isEmpty() ? operand : new Expression.Signed(signs, operand, location);
    }

    /**
     * Builds a value without sign.
     *
     * @param syntax the value
     * @return the expression
     */
    private Expression value(ValueContext syntax) {
        SourceLocation location = locate(syntax);
        return switch (syntax) {
            case IntegerValueContext _ -> integer(syntax.getText(), false, location);
            case FloatValueContext _ -> floatValue(syntax.getText(), false, location);
            case TextValueContext text -> text(text.text());
            case NestedValueContext nested -> build(nested.expression());
            case ConstantValueContext constant -> constant(constant.scopedName());
            case ReferenceValueContext name when name.arguments() == null -> reference(name.reference());
            case ReferenceValueContext name -> calculated(call(name.reference(), name.arguments()));
            default -> throw new IllegalStateException("the grammar has another form of value");
        };
    }

    /**
     * Reads an integer: decimal, hexadecimal, or octal if it starts with 0 (AMB-55).
     *
     * @param digits the digits, with {@code 0x} before a hexadecimal number
     * @param negative true if a minus precedes it
     * @param location its place
     * @return the value
     */
    static Expression.IntegerValue integer(String digits, boolean negative, SourceLocation location) {
        boolean hexadecimal = digits.startsWith("0x") || digits.startsWith("0X");
        String significant = (hexadecimal ? digits.substring(2) : digits).replaceFirst("^0+(?=.)", "");
        int base = 10;
        if (hexadecimal) {
            base = HEXADECIMAL;
        } else if (startsAsOctal(digits)) {
            base = OCTAL;
            if (NOT_OCTAL.matcher(digits).find()) {
                throw Problems.invalid("a number that starts with 0 is octal: it has no 8 and no 9", location);
            }
        }
        if (significant.length() < TOO_MANY_DIGITS) {
            BigInteger size = new BigInteger(significant, base);
            BigInteger value = negative ? size.negate() : size;
            if (value.bitLength() < Long.SIZE) {
                return new Expression.IntegerValue(value.longValue(), location);
            }
        }
        throw Problems.because(ErrorCode.ARITHMETIC_OVERFLOW, "the integer exceeds 64 bits", location);
    }

    /**
     * Tells whether a number starts with 0 and another digit.
     *
     * @param digits the number
     * @return true for {@code 010}, false for {@code 0}, {@code 0x10} and {@code 0.5}
     */
    private static boolean startsAsOctal(String digits) {
        return digits.length() > 1 && digits.charAt(0) == '0' && Character.isDigit(digits.charAt(1));
    }

    /**
     * Reads a number with a decimal point or an exponent.
     *
     * @param digits the number
     * @param negative true if a minus precedes it
     * @param location its place
     * @return the value
     */
    private static Expression.FloatValue floatValue(String digits, boolean negative, SourceLocation location) {
        if (startsAsOctal(digits)) {
            throw Problems.invalid("a number that starts with 0 is octal: it has no decimal part", location);
        }
        double size = Double.parseDouble(digits);
        if (Double.isInfinite(size)) {
            throw Problems.invalid("the number is too large", location);
        }
        return new Expression.FloatValue(negative ? -size : size, location);
    }

    /**
     * Builds a text.
     *
     * @param syntax the text, between quotes
     * @return the value
     */
    Expression.TextValue text(TextContext syntax) {
        String quoted = syntax.getText();
        return new Expression.TextValue(quoted.substring(1, quoted.length() - 1), locate(syntax));
    }

    /**
     * Builds the name of a constant, or of a member of an enum.
     *
     * @param syntax the name
     * @return the expression
     */
    Expression.ConstantName constant(ScopedNameContext syntax) {
        return constant(syntax.getText(), locate(syntax));
    }

    /**
     * Builds the name of a constant, or of a member of an enum.
     *
     * @param name the full name
     * @param location its place
     * @return the expression
     */
    Expression.ConstantName constant(String name, SourceLocation location) {
        if (BuiltIns.MACHINE_CONSTANTS.contains(name)) {
            remarks.machineDependent(name, location);
        } else if (name.startsWith(BuiltIns.FOLDER_PREFIX)) {
            remarks.unsupported(BuiltIns.FOLDER_PREFIX, location);
        }
        if (BuiltIns.isConstant(name) && !name.startsWith(BuiltIns.FOLDER_PREFIX)) {
            remarks.notYet("'" + name + "'", location);
        }
        registry.use(Registry.Use.CONSTANT, name, location);
        return new Expression.ConstantName(name, location);
    }

    /**
     * Builds the name of a field or of a variable.
     *
     * @param syntax the name
     * @return the expression
     */
    Expression.Reference reference(ReferenceContext syntax) {
        SourceLocation location = locate(syntax);
        List<Segment> segments = segments(syntax);
        String first = segments.getFirst().name();
        if (BuiltIns.UNSUPPORTED_VALUES.contains(first)) {
            // What follows is only known by Wireshark.
            remarks.unsupported(first, location);
        } else {
            int known = 0;
            if (BuiltIns.GLOBAL.equals(first) && segments.size() > 1) {
                registry.use(Registry.Use.GLOBAL, segments.get(1).name(), location);
                known = 2;
            } else if (BuiltIns.LOCAL_VALUES.contains(first)) {
                known = 1;
            }
            segments.stream().skip(known).forEach(segment ->
                    registry.use(Registry.Use.FIELD, segment.name(), location));
        }
        registry.useName(segments.getLast().name(), segments.size());
        return new Expression.Reference(segments, location);
    }

    /**
     * Separates the parts of a name.
     *
     * @param syntax the name
     * @return the parts, at least one
     */
    private List<Segment> segments(ReferenceContext syntax) {
        List<Segment> segments = new ArrayList<>();
        String name = "";
        List<Expression> indexes = new ArrayList<>();
        for (ParseTree child : syntax.children) {
            if (child instanceof WordContext word) {
                if (!name.isEmpty()) {
                    segments.add(new Segment(name, indexes));
                    indexes = new ArrayList<>();
                }
                name = word.getText();
            } else if (child instanceof ExpressionContext index) {
                indexes.add(build(index));
            }
        }
        segments.add(new Segment(name, indexes));
        return segments;
    }

    /**
     * Builds the call of a function.
     *
     * @param name name of the function
     * @param syntax the arguments
     * @return the expression
     */
    Expression.Call call(ReferenceContext name, ArgumentsContext syntax) {
        SourceLocation location = locate(name);
        if (!name.expression().isEmpty()) {
            throw Problems.invalid("the name of a function has no index", location);
        }
        String function = name.word().stream().map(WordContext::getText).collect(Collectors.joining("."));
        List<Expression> arguments = new ArrayList<>();
        for (ExpressionContext argument : syntax.expression()) {
            arguments.add(build(argument));
        }
        if ("getenv".equals(function)) {
            if (!isAllowedEnvironmentName(arguments)) {
                remarks.unsupported(function, location);
            }
        } else if (!BuiltIns.FUNCTIONS.contains(function)) {
            registry.use(Registry.Use.FUNCTION, function, location);
        }
        return new Expression.Call(function, arguments, location);
    }

    /**
     * Reports a function whose result is needed: a later version calculates it. The names that {@code getenv} cannot
     * read are already reported.
     *
     * @param call the call
     * @return the same call
     */
    private Expression.Call calculated(Expression.Call call) {
        if (!"getenv".equals(call.function()) || isAllowedEnvironmentName(call.arguments())) {
            remarks.notYet("a function", call.location());
        }
        return call;
    }

    /**
     * Tells whether the application allows the name asked by {@code getenv} (FR-CFG-003).
     *
     * @param arguments arguments of the call
     * @return true if the name is written plainly, and allowed
     */
    private boolean isAllowedEnvironmentName(List<Expression> arguments) {
        return arguments.size() == 1
                && arguments.getFirst() instanceof Expression.TextValue name
                && environmentNames.contains(name.content());
    }

    /**
     * Checks the name of a decoder.
     *
     * @param name name of the function, or {@code nil}
     * @param location its place
     * @return the name, or empty for {@code nil}
     */
    Optional<String> decoder(String name, SourceLocation location) {
        if (BuiltIns.NOTHING.equals(name)) {
            return Optional.empty();
        }
        if (BuiltIns.REFUSED_DECODER.equals(name)) {
            remarks.unsupported(name, location);
        } else if (!BuiltIns.DECODERS.contains(name)) {
            registry.use(Registry.Use.FUNCTION, name, location);
        }
        return Optional.of(name);
    }
}
