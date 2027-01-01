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
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.AttributeContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.AttributesContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ExpressionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.NextAttributeContext;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.ByteOrder;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Operator;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

/**
 * Builds the specifications of one type, and checks them. Used once.
 */
final class SpecificationsBuilder {

    /** Specifications that concern the value of the type. */
    private static final Set<String> OF_VALUE = Set.of("ns", "q", "o", "tei", "tef", "min", "max");

    /** Those that an enum and a boolean accept too (AMB-31). */
    private static final Set<String> BOUNDS = Set.of("min", "max");

    /** Those that have no effect on a type without a value of its own (AMB-59). */
    private static final Set<String> HARMLESS = Set.of("ns", "min", "max", "q");

    /** Specifications that transform the raw value. */
    private static final Set<String> TRANSFORMATIONS = Set.of("q", "o", "tei", "tef");

    /** Those that are expressions: they stand alone. */
    private static final Set<String> EXPRESSIONS = Set.of("tei", "tef");

    /** Builds the values. */
    private final ExpressionBuilder expressions;

    /** Receives the diagnostics. */
    private final Remarks remarks;

    /** The type that has the specifications. */
    private final TypeShape shape;

    /** Values found so far, by name. */
    private final Map<String, Expression> values = new HashMap<>();

    /** Bounds found so far, in the order of the text. */
    private final List<Specifications.Bound> bounds = new ArrayList<>();

    /** Byte order, or {@code null}. */
    private ByteOrder byteOrder;

    /** Name of the decoder, or {@code null}. */
    private String decoder;

    /** Specifications that transform the raw value, those of the alias included. */
    private final Set<String> transformations;

    /**
     * Creates a builder.
     *
     * @param expressions builds the values
     * @param remarks receives the diagnostics
     * @param shape the type that has the specifications
     */
    SpecificationsBuilder(ExpressionBuilder expressions, Remarks remarks, TypeShape shape) {
        this.expressions = expressions;
        this.remarks = remarks;
        this.shape = shape;
        this.transformations = new HashSet<>(shape.transformations());
    }

    /**
     * Gives the specifications that transform the value, those of the alias included.
     *
     * @return their names
     */
    Set<String> transformations() {
        return Set.copyOf(transformations);
    }

    /**
     * Tells whether one raw value at most gives each value, as far as the form of the expression tells (ADR 0034).
     *
     * @param value the transformation
     * @return true if it is certain
     */
    private boolean isAlwaysInvertible(Expression value) {
        return switch (value) {
            case Expression.Reference name -> isRaw(name);
            case Expression.Signed signed -> signed.signs().stream().allMatch(
                    sign -> sign == Operator.MINUS || sign == Operator.PLUS) && isAlwaysInvertible(signed.operand());
            case Expression.Chain chain -> isAlwaysInvertible(chain);
            default -> false;
        };
    }

    /**
     * Tells the same about operators of one priority.
     *
     * @param chain the values and the operators
     * @return true if it is certain
     */
    private boolean isAlwaysInvertible(Expression.Chain chain) {
        if (chain.links().size() > 1 && chain.links().getFirst().operator().isFromRight()) {
            return false;
        }
        Expression inside = usesRaw(chain.first()) ? chain.first() : null;
        for (Expression.Link link : chain.links()) {
            boolean isInside = usesRaw(link.operand());
            boolean isUndone = switch (link.operator()) {
                case PLUS, MINUS, BIT_XOR -> true;
                // A factor that is not written could be 0.
                case MULTIPLY -> isNotZero(isInside ? chain.first() : link.operand());
                case SHIFT_LEFT -> !isInside;
                case DIVIDE -> !isInside && !shape.basic().orElseThrow().isInteger()
                        || !isInside && link.operand() instanceof Expression.FloatValue;
                default -> false;
            };
            if (!isUndone || isInside && inside != null) {
                return false;
            }
            inside = isInside ? link.operand() : inside;
        }
        return inside != null && isAlwaysInvertible(inside);
    }

    /**
     * Tells whether a value is a number that is not 0.
     *
     * @param value the value
     * @return true if it is
     */
    private static boolean isNotZero(Expression value) {
        return (value instanceof Expression.IntegerValue || value instanceof Expression.FloatValue) && !isZero(value);
    }

    /**
     * Tells whether a value uses the raw value.
     *
     * @param value the value
     * @return true if it does
     */
    private static boolean usesRaw(Expression value) {
        return NamesInside.of(value).references().stream().anyMatch(SpecificationsBuilder::isRaw);
    }

    /**
     * Tells whether a name is the one of the raw value.
     *
     * @param name the name
     * @return true if it is
     */
    private static boolean isRaw(Expression.Reference name) {
        return name.segments().size() == 1 && "this".equals(name.segments().getFirst().name());
    }

    /**
     * Builds the specifications.
     *
     * @param groups the groups, each between braces
     * @return the specifications
     */
    Specifications build(List<AttributesContext> groups) {
        groups.forEach(this::readGroup);
        return new Specifications(
                Optional.ofNullable(values.get("ns")),
                Optional.ofNullable(values.get("q")),
                Optional.ofNullable(values.get("o")),
                Optional.ofNullable(values.get("tei")),
                Optional.ofNullable(values.get("tef")),
                bounds,
                Optional.ofNullable(byteOrder),
                Optional.ofNullable(decoder));
    }

    /**
     * Reads one group. Its minimum comes before its maximum, whatever their order in the text (AMB-39).
     *
     * @param group the group
     */
    private void readGroup(AttributesContext group) {
        for (ParseTree child : group.children) {
            if (child instanceof AttributeContext attribute) {
                readAttribute(attribute);
            } else if (child instanceof NextAttributeContext next) {
                readNext(next);
            } else if (child instanceof TerminalNode word
                    && word.getSymbol().getType() == FdescParser.OPEN_FREE_TEXT) {
                remarks.ignored(nameIn(word.getText()), expressions.locate(group));
            }
        }
        Optional.ofNullable(values.remove("min")).ifPresent(one -> bounds.add(new Specifications.Bound(true, one)));
        Optional.ofNullable(values.remove("max")).ifPresent(one -> bounds.add(new Specifications.Bound(false, one)));
    }

    /**
     * Reads a specification that follows another one.
     *
     * @param next the specification
     */
    private void readNext(NextAttributeContext next) {
        if (next.attribute() != null) {
            readAttribute(next.attribute());
        } else {
            remarks.ignored(nameIn(next.getStart().getText()), expressions.locate(next));
        }
    }

    /**
     * Reads a specification.
     *
     * @param attribute the specification
     */
    private void readAttribute(AttributeContext attribute) {
        String name = attribute.word().getText();
        SourceLocation location = expressions.locate(attribute);
        if (attribute.expression() != null) {
            readValue(name, attribute.expression(), location);
        } else {
            // A display without its name (AMB-09).
            remarks.ignored("d", location);
        }
    }

    /**
     * Reads the value of a specification.
     *
     * @param name name of the specification
     * @param syntax the value
     * @param location place of the specification
     */
    private void readValue(String name, ExpressionContext syntax, SourceLocation location) {
        if (OF_VALUE.contains(name) && !shape.isNumber() && !accepts(name)) {
            if (!ignores(name)) {
                throw refused(name, location);
            }
            // Built all the same, so that its faults are found.
            expressions.buildWithoutFields(syntax);
            remarks.add(DiagnosticCode.IGNORED_SPECIFICATION, "'" + name + "' has no effect on this type", location);
            return;
        }
        if ("decoder".equals(name)) {
            remarks.notYet("a decoder", location);
        }
        switch (name) {
            case "ns" -> {
                Expression value = expressions.buildWithoutFields(syntax);
                // A value that must be calculated is checked just after the loading (ADR 0029).
                boolean isText = value instanceof Expression.TextValue;
                boolean isNumber = value instanceof Expression.IntegerValue || value instanceof Expression.FloatValue;
                if (shape.isNumber() ? isText : isNumber) {
                    throw refused(name, location);
                }
                put(name, value, location);
            }
            case "q" -> {
                Expression value = expressions.buildWithoutFields(syntax);
                if (isZero(value)) {
                    throw Problems.invalid("a quantum cannot be zero", location);
                }
                put(name, value, location);
            }
            case "o", "min", "max" -> put(name, expressions.buildWithoutFields(syntax), location);
            case "tei", "tef" -> put(name, expressions.build(syntax), location);
            case "de" -> remarks.ignored(name, location);
            case "byte_order" -> readByteOrder(syntax.getText(), location);
            case "decoder" -> decoder = expressions.decoder(syntax.getText(), location).orElse(null);
            default -> throw Problems.invalid(
                    Problems.quoted(name) + " is not the name of a specification", location);
        }
    }

    /**
     * Keeps a value.
     *
     * @param name name of the specification
     * @param value the value
     * @param location place of the specification
     */
    private void put(String name, Expression value, SourceLocation location) {
        if (values.put(name, value) != null) {
            throw Problems.invalid("'" + name + "' is given twice", location);
        }
        if (TRANSFORMATIONS.contains(name)) {
            boolean isExpression = EXPRESSIONS.contains(name);
            if (transformations.stream().anyMatch(one -> isExpression || EXPRESSIONS.contains(one))) {
                throw Problems.invalid("'" + name + "' and another transformation apply to the same value", location);
            }
            transformations.add(name);
            if (isExpression && !isAlwaysInvertible(value)) {
                remarks.add(DiagnosticCode.TRANSFORMATION_NOT_INVERTIBLE,
                        "several raw values can give the same value of '" + name + "': encoding may refuse it",
                        location);
            }
        }
    }

    /**
     * Tells whether a type that is not a number accepts a specification of its value.
     *
     * @param name name of the specification
     * @return true for the bounds of an enum or of a boolean, and for the {@code ns} of a text
     */
    private boolean accepts(String name) {
        boolean hasBounds = shape.category() == TypeShape.Category.ENUM || shape.isBasic(BasicType.Kind.BOOLEAN);
        return hasBounds && BOUNDS.contains(name) || "ns".equals(name) && shape.isBasic(BasicType.Kind.TEXT);
    }

    /**
     * Tells whether a specification is accepted without any effect (AMB-59).
     *
     * @param name name of the specification
     * @return true if it is
     */
    private boolean ignores(String name) {
        return switch (shape.category()) {
            case ENUM -> "ns".equals(name);
            case STRUCT, BITFIELD -> HARMLESS.contains(name);
            case BASIC -> switch (shape.basic().orElseThrow().kind()) {
                case BOOLEAN -> "ns".equals(name);
                case BYTES -> HARMLESS.contains(name);
                case SKIPPED -> "spare".equals(shape.root()) && HARMLESS.contains(name) && !"ns".equals(name);
                default -> false;
            };
            default -> false;
        };
    }

    /**
     * Creates the failure of a specification that the type does not accept.
     *
     * @param name name of the specification
     * @param location its place
     * @return the failure, to be thrown
     */
    private static CodecFailure refused(String name, SourceLocation location) {
        return Problems.because("ns".equals(name) ? ErrorCode.INVALID_NO_STATEMENT : ErrorCode.INVALID_DEFINITION,
                "'" + name + "' does not suit this type", location);
    }

    /**
     * Reads a byte order.
     *
     * @param order the value as it is written
     * @param location place of the specification
     */
    private void readByteOrder(String order, SourceLocation location) {
        byteOrder = switch (order) {
            case "big_endian" -> ByteOrder.BIG_ENDIAN;
            case "little_endian" -> ByteOrder.LITTLE_ENDIAN;
            case "as_host" -> ByteOrder.AS_HOST;
            default -> throw Problems.invalid(Problems.quoted(order) + " is not a byte order", location);
        };
        if (byteOrder == ByteOrder.AS_HOST) {
            remarks.machineDependent(order, location);
        }
        // A smaller value may fit in one byte, where the order has no effect: its position tells (AMB-04).
        if (byteOrder == ByteOrder.LITTLE_ENDIAN && shape.bits() > Byte.SIZE && shape.bits() % Byte.SIZE != 0) {
            throw Problems.because(ErrorCode.UNSUPPORTED_BYTE_ORDER,
                    "little endian needs a whole number of bytes, not " + shape.bits() + " bits", location);
        }
    }

    /**
     * Tells whether an expression is a zero written plainly.
     *
     * @param value the expression
     * @return true for 0, 0.0 and the like
     */
    private static boolean isZero(Expression value) {
        return value instanceof Expression.IntegerValue integer && integer.value() == 0
                || value instanceof Expression.FloatValue number && Double.compare(Math.abs(number.value()), 0) == 0;
    }

    /**
     * Finds the name in a word that also holds its punctuation, such as {@code : min =}.
     *
     * @param word text of the word
     * @return the name
     */
    private static String nameIn(String word) {
        return word.replaceAll("[^a-z_]", "");
    }
}
