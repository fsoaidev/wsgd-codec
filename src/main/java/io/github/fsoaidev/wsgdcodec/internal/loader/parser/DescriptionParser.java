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

import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescLexer;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.FormatFileContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.MainTypeContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.SingleExpressionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.WsgdFileLexer;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.WsgdFileParser;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.WsgdFileParser.ProtocolFileContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.WsgdFileParser.TypeSectionContext;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.Lexer;
import org.antlr.v4.runtime.Parser;
import org.antlr.v4.runtime.tree.TerminalNode;

/**
 * Parses descriptions (FR-DSC-002, FR-DSC-003). Holds no state, so that threads can share it.
 *
 * <p>Every method throws a {@code CodecFailure}: {@code SYNTAX_ERROR} at the first faulty word, or
 * {@code LIMIT_EXCEEDED} if the text is nested too deeply.
 */
public final class DescriptionParser {

    /** Checks the depth of a text before it is parsed. */
    private final NestingGuard nesting;

    /**
     * Creates a parser.
     *
     * @param maximumNesting highest nesting depth accepted
     */
    public DescriptionParser(long maximumNesting) {
        nesting = new NestingGuard(maximumNesting);
    }

    /**
     * Parses a protocol file, and the definitions it holds.
     *
     * @param source content of the file
     * @return its syntax
     */
    public ProtocolSyntax parseProtocolFile(SourceText source) {
        CommonTokenStream tokens = read(new WsgdFileLexer(CharStreams.fromString(source.text())), source);
        ProtocolFileContext file = stopAtFirstError(new WsgdFileParser(tokens), source).protocolFile();
        return new ProtocolSyntax(file.setting(), parseFormatFile(types(file.typeSection(), source)).definition());
    }

    /**
     * Parses a format file.
     *
     * @param source content of the file
     * @return its syntax
     */
    public FormatFileContext parseFormatFile(SourceText source) {
        return fdesc(source).formatFile();
    }

    /**
     * Parses an expression that stands alone, such as a message length.
     *
     * @param source the expression
     * @return its syntax
     */
    public SingleExpressionContext parseExpression(SourceText source) {
        return fdesc(source).singleExpression();
    }

    /**
     * Parses the name of a main type, with its parameter if it has one.
     *
     * @param source the value of the setting
     * @return its syntax
     */
    public MainTypeContext parseMainType(SourceText source) {
        return fdesc(source).mainType();
    }

    /**
     * Finds the text of the definitions of a protocol file.
     *
     * @param section section of the definitions, or {@code null}
     * @param source content of the file
     * @return the text, empty if there is none
     */
    private static SourceText types(TypeSectionContext section, SourceText source) {
        TerminalNode text = section == null ? null : section.TYPES_TEXT();
        return text == null ? new SourceText("", source.start()) : source.part(text.getSymbol());
    }

    /**
     * Prepares the parser of the second grammar.
     *
     * @param source text to parse
     * @return the parser
     */
    private FdescParser fdesc(SourceText source) {
        CommonTokenStream tokens = read(new FdescLexer(CharStreams.fromString(source.text())), source);
        nesting.check(tokens.getTokens(), source);
        return stopAtFirstError(new FdescParser(tokens), source);
    }

    /**
     * Reads every word of a text.
     *
     * @param lexer lexer of the text
     * @param source text to read
     * @return the words, placed in the file
     */
    private static CommonTokenStream read(Lexer lexer, SourceText source) {
        // No listener: the lexers accept any character, and would otherwise write to the console.
        lexer.removeErrorListeners();
        lexer.setLine(source.start().line());
        lexer.setCharPositionInLine(source.start().column() - 1);
        CommonTokenStream tokens = new CommonTokenStream(lexer);
        tokens.fill();
        return tokens;
    }

    /**
     * Makes a parser throw at the first error.
     *
     * @param <T> type of the parser
     * @param parser the parser
     * @param source text to parse
     * @return the same parser
     */
    private static <T extends Parser> T stopAtFirstError(T parser, SourceText source) {
        // Also removes the listener that writes to the console.
        parser.removeErrorListeners();
        parser.addErrorListener(new SyntaxErrorListener(source));
        return parser;
    }
}
