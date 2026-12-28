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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescLexer;
import io.github.fsoaidev.wsgdcodec.testing.Generator;
import io.github.fsoaidev.wsgdcodec.testing.PropertyRunner;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.Token;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Locates the first faulty word of invalid files (FR-DSC-003). The sign {@code @} marks its place in each sample, and
 * is removed before parsing.
 */
class SyntaxErrorTest {

    /** Marks the expected place of the error. */
    private static final String MARK = "@";

    /** Parser under test. */
    private static final DescriptionParser PARSER = new DescriptionParser(200);

    /** Words from which random files are made. */
    private static final List<String> WORDS = List.of(
            "struct", "switch", "switch_expr", "enum8", "bitfield16", "alias", "const", "function", "include", "case",
            "default", "if", "else", "while", "do", "var", "set", "hide", "return", "print", "byte_order", "big_endian",
            "a", "b_1", "uint8", "raw", "12", "0x1f", "1.5e3", "\"t\"", "\"\"", "\"", "{", "}", "(", ")", "[", "]",
            ";", ",", ".", ":", "::", "?", "=", "==", "+", "-", "*", "**", "<", "!", "&&", "{d=", ":d=",
            "{min=", ":max=",
            "%d", "#",
            "\n", "\r\n", "\u00e9", "\uD83D\uDE00", "\u0000", "PROTONAME", "MSG_TOTAL_LENGTH", "STATISTICS",
            "PROTO_TYPE_DEFINITIONS", "DEBUG");

    /** Files of up to 40 random words. */
    private static final Generator<String> RANDOM_FILES = random -> {
        StringBuilder text = new StringBuilder();
        for (int remaining = random.nextInt(40); remaining > 0; remaining--) {
            text.append(WORDS.get(random.nextInt(WORDS.size()))).append(random.nextInt(4) == 0 ? "" : " ");
        }
        return text.toString();
    };

    /**
     * The first faulty word of a format file is located.
     *
     * @param marked file, with the mark before the faulty word
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "struct A { uint8 a; }\n  @} struct B { }",
        "struct A\n{\n  uint8 a\n  @uint8 b;\n}",
        "struct A { uint8 @; }",
        "struct A { uint8 @struct; }",
        "struct @enum8 { }",
        "struct A { uint8 a;@",
        "struct A { uint8 a; }\n# comment\n@uint8 b;",
        "struct A { uint8[@] a; }",
        "struct A { uint8[1@; }",
        "struct A { uint8{@} a; }",
        "struct A { uint8{min=@} a; }",
        "struct A { uint8{min=1@::max=2} a; }",
        "struct A { uint8{d=hex@\n} a; }",
        "struct A { if @a { } }",
        "struct A { if (a) @uint8 b; }",
        "struct A { if (a) { } else @uint8 b; }",
        "struct A { do { } while (a) @}",
        "struct A { @include }",
        "struct A { @include b.fdesc; }",
        "include @;",
        "include a.fdesc\n@struct A { }",
        "enum8 A { b @c 1 }",
        "enum8 A { b 1@, c 2 }",
        "enum8 A as B @{ }",
        "alias A @;",
        "const uint8 a @= 1;",
        "const uint8 a::b = @;",
        "const uint8@[2] a::b = 1;",
        "function void f (@uint8 a) { }",
        "function void f (in uint8 a,@) { }",
        "switch A { @uint8 a; }",
        "switch A { case @(a) : uint8 a; }",
        "switch_expr A { case @1 : uint8 a; }",
        "struct A { set a = b @c; }",
        "struct A { set a = (b + @); }",
        "struct A { set a = b ? c @; }",
        "struct A { set a = @\"open; }\n",
        "struct A { set a = 12@ab; }",
        "struct A { set a = \u00a7; }",
        "struct A { byte_order @middle_endian; }",
        "struct A { output +@; }",
        "struct A { uint8 \uD83D\uDE00; }",
        "@$ struct A { }",
        "struct A { uint8 a; }\r\n\r\n   @)",
        "@{"
    })
    void locatesErrorInFormatFile(String marked) {
        // Three samples name the faulty word by itself instead of a mark.
        String sample = marked.contains(MARK) ? marked
                : marked.replace("\u00a7", MARK + "\u00a7").replace("\uD83D\uDE00", MARK + "\uD83D\uDE00");
        CodecFailure failure = assertThrows(CodecFailure.class, () ->
                PARSER.parseFormatFile(SourceText.ofFile("types.fdesc", sample.replace(MARK, ""))));
        assertEquals(ErrorCode.SYNTAX_ERROR, failure.code());
        assertEquals(markedPlace("types.fdesc", sample), failure.location().orElseThrow(), failure.getMessage());
    }

    /**
     * The first faulty word of a protocol file is located, in the settings as in the definitions.
     *
     * @param marked file, with the mark before the faulty word
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "PROTONAME A\n@PROTONAMES b\n",
        "PROTONAME@\nPROTOABBREV a\n",
        "PROTONAME A\n  PROTOABBREV@",
        "@= 3",
        "STATISTICS @[ \"a\" b ]",
        "STATISTICS \"m\" [ @]",
        "STATISTICS \"m\" [ \"a\" b, \"c\" @[ \"d\" e ] ]",
        "STATISTICS \"m\" [ \"a\" [ \"b\" @[ \"c\" d ] ] ]",
        "STATISTICS \"m\" [ \"a\" b@",
        "STATISTICS \"m\" [ \"a\" b ] @PROTONAME c",
        "STATISTICS \"m\" [ \"a\" @! ]",
        "PROTO_TYPE_DEFINITIONS\ninclude a.fdesc ;\n  struct A { uint8 @; }",
        "PROTO_TYPE_DEFINITIONS struct @{ }",
        "PROTONAME A\r\nPROTO_TYPE_DEFINITIONS\r\n\r\n @)"
    })
    void locatesErrorInProtocolFile(String marked) {
        CodecFailure failure = assertThrows(CodecFailure.class, () ->
                PARSER.parseProtocolFile(SourceText.ofFile("main.wsgd", marked.replace(MARK, ""))));
        assertEquals(ErrorCode.SYNTAX_ERROR, failure.code());
        assertEquals(markedPlace("main.wsgd", marked), failure.location().orElseThrow(), failure.getMessage());
    }

    /** The error of a value points to the protocol file, not to the start of the value. */
    @Test
    void locatesErrorInsideAValue() {
        SourceText file = SourceText.ofFile("main.wsgd", "\n  MSG_TOTAL_LENGTH  size + + * 3\n");
        ProtocolSyntax syntax = PARSER.parseProtocolFile(file);
        SourceText value = file.part(syntax.settings().getFirst().getStop());
        assertEquals("size + + * 3", value.text());
        CodecFailure failure = assertThrows(CodecFailure.class, () -> PARSER.parseExpression(value));
        assertEquals(new SourceLocation("main.wsgd", 2, 30), failure.location().orElseThrow());
        assertThrows(CodecFailure.class, () -> PARSER.parseMainType(value));
    }

    /** The text of an error names the faulty word, and what was expected if the choice is short. */
    @Test
    void explainsTheError() {
        assertEquals("unexpected '}', expected semicolon", messageOf("struct A { break }"));
        assertEquals("unexpected end of text, expected identifier", messageOf("alias"));
        assertEquals("unexpected end of text", messageOf("struct"));
        assertEquals("unexpected 'x', expected 'as_host' or 'big_endian' or 'little_endian'",
                messageOf("byte_order x;"));
        assertEquals("unexpected ')'", messageOf(")"));
        CodecFailure line = assertThrows(CodecFailure.class, () ->
                PARSER.parseProtocolFile(SourceText.ofFile("a", "PROTONAME\n")));
        assertEquals("unexpected end of line, expected value text", line.getMessage());
    }

    /** The listener does not depend on the kind of recognizer. */
    @Test
    void acceptsAnyRecognizer() {
        SyntaxErrorListener listener = new SyntaxErrorListener(SourceText.ofFile("a", "x"));
        FdescLexer lexer = new FdescLexer(CharStreams.fromString("x"));
        Token word = lexer.nextToken();
        CodecFailure failure = assertThrows(CodecFailure.class, () ->
                listener.syntaxError(lexer, word, 1, 0, "", null));
        assertEquals("unexpected 'x'", failure.getMessage());
    }

    /** A faulty word cannot forge a line, nor give an endless text (QR-SEC-008). */
    @Test
    void escapesTheFaultyWord() {
        assertEquals("unexpected '\\u{1B}'", messageOf("\u001b"));
        assertTrue(messageOf("struct A { break " + "x".repeat(5_000)).length() < 300);
    }

    /** Any text gives a syntax tree or the documented failure, and nothing on the console (QR-REL-001). */
    @Test
    void endsWithATreeOrAFailure() {
        ByteArrayOutputStream console = new ByteArrayOutputStream();
        PrintStream output = System.out;
        PrintStream errors = System.err;
        try (PrintStream capture = new PrintStream(console, true, StandardCharsets.UTF_8)) {
            System.setOut(capture);
            System.setErr(capture);
            PropertyRunner.forAll(RANDOM_FILES, text -> {
                SourceText file = SourceText.ofFile("random", text);
                attempt(() -> PARSER.parseFormatFile(file));
                attempt(() -> PARSER.parseProtocolFile(file));
                attempt(() -> PARSER.parseExpression(file));
                attempt(() -> PARSER.parseMainType(file));
            });
        } finally {
            System.setOut(output);
            System.setErr(errors);
        }
        assertEquals("", console.toString(StandardCharsets.UTF_8));
    }

    /**
     * Runs an analysis that may fail, but only in the documented way.
     *
     * @param analysis the analysis
     */
    private static void attempt(Runnable analysis) {
        try {
            analysis.run();
        } catch (CodecFailure failure) {
            assertEquals(ErrorCode.SYNTAX_ERROR, failure.code());
            assertTrue(failure.location().isPresent());
        }
    }

    /**
     * Gives the text of the error of a format file.
     *
     * @param text content of the file
     * @return the text of the error
     */
    private static String messageOf(String text) {
        return assertThrows(CodecFailure.class, () -> PARSER.parseFormatFile(SourceText.ofFile("a", text)))
                .getMessage();
    }

    /**
     * Computes the place of the mark.
     *
     * @param file name of the file
     * @param marked content with the mark
     * @return the location of the character that follows the mark
     */
    private static SourceLocation markedPlace(String file, String marked) {
        String before = marked.substring(0, marked.indexOf(MARK));
        int lineStart = before.lastIndexOf('\n') + 1;
        return new SourceLocation(file, (int) before.chars().filter(one -> one == '\n').count() + 1,
                before.length() - lineStart + 1);
    }
}
