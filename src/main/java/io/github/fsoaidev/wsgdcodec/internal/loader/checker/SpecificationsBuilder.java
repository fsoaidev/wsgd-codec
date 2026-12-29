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
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.AttributeContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.AttributesContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.ExpressionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.NextAttributeContext;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.ByteOrder;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import java.util.ArrayList;
import java.util.HashMap;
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

    /** Specifications that need an integer or a float, without {@code ns}, which has its own code. */
    private static final Set<String> NUMERIC = Set.of("q", "o", "tei", "tef", "min", "max");

    /** Specifications that an enum accepts too (AMB-31). */
    private static final Set<String> BOUNDS = Set.of("min", "max");

    /** Builds the values. */
    private final ExpressionBuilder expressions;

    /** Receives the diagnostics. */
    private final Remarks remarks;

    /** The type that has the specifications. */
    private final TypeShape shape;

    /** Values found so far, by name. */
    private final Map<String, Expression> values = new HashMap<>();

    /** Ranges found so far. */
    private final List<Specifications.Range> ranges = new ArrayList<>();

    /** Byte order, or {@code null}. */
    private ByteOrder byteOrder;

    /** Name of the decoder, or {@code null}. */
    private String decoder;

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
                ranges,
                Optional.ofNullable(byteOrder),
                Optional.ofNullable(decoder));
    }

    /**
     * Reads one group. Its bounds form one range (AMB-08).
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
        Optional<Expression> minimum = Optional.ofNullable(values.remove("min"));
        Optional<Expression> maximum = Optional.ofNullable(values.remove("max"));
        if (minimum.isPresent() || maximum.isPresent()) {
            ranges.add(new Specifications.Range(minimum, maximum));
        }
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
        boolean isEnum = shape.category() == TypeShape.Category.ENUM;
        if (NUMERIC.contains(name) && !shape.isNumber() && !(isEnum && BOUNDS.contains(name))) {
            throw Problems.invalid("'" + name + "' needs an integer or a float", location);
        }
        if ("decoder".equals(name)) {
            remarks.notYet("a decoder", location);
        }
        switch (name) {
            case "ns" -> {
                Expression value = expressions.buildWithoutFields(syntax);
                if (isEnum) {
                    remarks.add(DiagnosticCode.IGNORED_SPECIFICATION, "'ns' has no effect on an enum", location);
                    return;
                }
                checkNoStatement(value, location);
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
        if ("tei".equals(name) || "tef".equals(name)) {
            remarks.notYet("a value of '" + name + "' that must be calculated", location);
        }
        if (values.put(name, value) != null) {
            throw Problems.invalid("'" + name + "' is given twice", location);
        }
    }

    /**
     * Checks a no-statement value (FR-DSC-010). A value that must be calculated is checked just
     * after the loading (ADR 0029).
     *
     * @param value the value
     * @param location place of the specification
     */
    private void checkNoStatement(Expression value, SourceLocation location) {
        BasicType type = shape.basic().filter(BasicType::isNumber).orElseThrow(() -> Problems.because(
                ErrorCode.INVALID_NO_STATEMENT, "'ns' needs an integer or a float", location));
        boolean possible = switch (value) {
            case Expression.IntegerValue number -> !type.isInteger() || type.canHold(number.value());
            case Expression.FloatValue _ -> !type.isInteger();
            case Expression.TextValue _ -> false;
            default -> true;
        };
        if (!possible) {
            throw Problems.because(ErrorCode.INVALID_NO_STATEMENT, "the value of 'ns' does not fit the type", location);
        }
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
