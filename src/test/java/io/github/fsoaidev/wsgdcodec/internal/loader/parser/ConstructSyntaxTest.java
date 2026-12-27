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
package io.github.fsoaidev.wsgdcodec.internal.loader.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Parses every construct of the matrix (FR-DSC-002).
 */
class ConstructSyntaxTest {

    /** Row of the matrix. */
    private static final Pattern ROW = Pattern.compile("(?m)^\\| ([WF]-\\d\\d) \\|");

    /** Parser under test. */
    private static final DescriptionParser PARSER = new DescriptionParser(200);

    /**
     * Every row of the matrix has a sample, in the same order.
     *
     * @throws IOException if the matrix cannot be read
     */
    @Test
    void everyRowOfTheMatrixHasASample() throws IOException {
        String matrix = Files.readString(Path.of("docs", "requirements", "construct-matrix.md"));
        List<String> rows = ROW.matcher(matrix).results().map(row -> row.group(1)).toList();
        assertEquals(85, rows.size());
        assertEquals(rows, Stream.concat(ConstructSamples.PROTOCOL.stream(), ConstructSamples.FORMAT.stream())
                .map(ConstructSamples.Sample::id).toList());
    }

    /**
     * A protocol file is parsed, and the construct is recognised as such.
     *
     * @param sample the sample
     */
    @ParameterizedTest
    @FieldSource("io.github.fsoaidev.wsgdcodec.internal.loader.parser.ConstructSamples#PROTOCOL")
    void parsesProtocolConstruct(ConstructSamples.Sample sample) {
        ProtocolSyntax syntax = PARSER.parseProtocolFile(SourceText.ofFile("sample.wsgd", sample.text()));
        Set<String> found = new HashSet<>();
        syntax.definitions().forEach(definition -> found.addAll(rules(definition)));
        syntax.settings().forEach(setting -> found.addAll(rules(setting)));
        if (!syntax.definitions().isEmpty()) {
            found.add("typeSection");
        }
        assertTrue(found.contains(sample.rule()), () -> sample.rule() + " is not among " + found);
    }

    /**
     * A format file is parsed, and the construct is recognised as such.
     *
     * @param sample the sample
     */
    @ParameterizedTest
    @FieldSource("io.github.fsoaidev.wsgdcodec.internal.loader.parser.ConstructSamples#FORMAT")
    void parsesFormatConstruct(ConstructSamples.Sample sample) {
        Set<String> found = rules(PARSER.parseFormatFile(SourceText.ofFile("sample.fdesc", sample.text())));
        assertTrue(found.contains(sample.rule()), () -> sample.rule() + " is not among " + found);
    }

    /**
     * Values of settings are read by the second grammar.
     *
     * @param text name of a main type, as in the setting
     */
    @ParameterizedTest
    @ValueSource(strings = {"Any_message(kind)", "Any_message ( header.kind + 1 )", "Preamble"})
    void parsesMainTypes(String text) {
        assertEquals(text.replace(" ", ""),
                PARSER.parseMainType(SourceText.ofFile("a.wsgd", text)).getText().replace("<EOF>", ""));
    }

    /** The priorities are those of the C language, and the power binds tighter (AMB-11). */
    @Test
    void appliesPriorities() {
        assertEquals("((a+(b*c))==(d<<1))", grouped("a + b * c == d << 1"));
        assertEquals("(((a&(b==c))^d)|e)", grouped("a & b == c ^ d | e"));
        assertEquals("((a&&b)||(c&&d))", grouped("a && b || c && d"));
        assertEquals("((a-b)-c)", grouped("a - b - c"));
        assertEquals("(a*b**c)", grouped("a * b ** c"));
        assertEquals("((a<b)==(c>=d))", grouped("a < b == c >= d"));
        assertEquals("((a%b)/c)", grouped("a % b / c"));
    }

    /** A file may be empty, start with a byte order mark, or use either form of line end. */
    @Test
    void acceptsUnusualFiles() {
        assertEquals(0, PARSER.parseFormatFile(SourceText.ofFile("a.fdesc", "")).definition().size());
        assertEquals(1, PARSER.parseFormatFile(SourceText.ofFile("a.fdesc", "\uFEFFstruct A { }")).definition().size());
        ProtocolSyntax syntax = PARSER.parseProtocolFile(SourceText.ofFile(
                "a.wsgd", "\uFEFF\r\nPROTONAME A b  \r\n\r\nPROTOABBREV c"));
        assertEquals(2, syntax.settings().size());
        assertEquals(0, syntax.definitions().size());
        assertEquals(0, PARSER.parseProtocolFile(SourceText.ofFile("a.wsgd", "")).settings().size());
        assertEquals(0, PARSER.parseProtocolFile(SourceText.ofFile("a.wsgd", "PROTO_TYPE_DEFINITIONS"))
                .definitions().size());
    }

    /**
     * Shows how an expression is grouped.
     *
     * @param text the expression
     * @return the expression, with parentheses around each operation of two operands
     */
    private static String grouped(String text) {
        return grouped(PARSER.parseExpression(SourceText.ofFile("a.wsgd", text)).expression().operation(0));
    }

    /**
     * Shows how an operation is grouped.
     *
     * @param operation the operation
     * @return its text, with parentheses
     */
    private static String grouped(FdescParser.OperationContext operation) {
        return operation instanceof FdescParser.BinaryOperationContext binary
                ? "(" + grouped(binary.operation(0)) + binary.getChild(1).getText() + grouped(binary.operation(1)) + ")"
                : operation.getText();
    }

    /**
     * Lists the rules used in a tree.
     *
     * @param root top of the tree
     * @return names of the rules and of their alternatives, starting with a lower case letter
     */
    private static Set<String> rules(ParserRuleContext root) {
        Set<String> names = new HashSet<>();
        Deque<ParseTree> waiting = new ArrayDeque<>(List.of(root));
        while (!waiting.isEmpty()) {
            ParseTree tree = waiting.pop();
            if (tree instanceof ParserRuleContext) {
                String name = tree.getClass().getSimpleName().replace("Context", "");
                names.add(Character.toLowerCase(name.charAt(0)) + name.substring(1));
            }
            for (int index = 0; index < tree.getChildCount(); index++) {
                waiting.push(tree.getChild(index));
            }
        }
        return names;
    }
}
