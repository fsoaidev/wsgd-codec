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

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.failure.SafeText;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.NoViableAltException;
import org.antlr.v4.runtime.Parser;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.misc.IntervalSet;

/**
 * Stops the analysis at the first error (FR-DSC-003).
 */
final class SyntaxErrorListener extends BaseErrorListener {

    /** Beyond this number, the list of expected words would not help. */
    private static final int MAXIMUM_EXPECTED = 5;

    /** Text being parsed. */
    private final SourceText source;

    /**
     * Creates a listener for one analysis.
     *
     * @param source text being parsed
     */
    SyntaxErrorListener(SourceText source) {
        this.source = source;
    }

    /**
     * Reports the error as a failure. ANTLR never gets the chance to repair anything.
     *
     * @param recognizer the parser; lexers never report an error, because they accept any character
     * @param offendingSymbol first faulty word
     * @param line not used: the word knows its line
     * @param charPositionInLine not used: the word knows its column
     * @param message text of ANTLR, not used because it holds raw input
     * @param exception tells how the error was found, or {@code null}
     */
    @Override
    public void syntaxError(
            Recognizer<?, ?> recognizer,
            Object offendingSymbol,
            int line,
            int charPositionInLine,
            String message,
            RecognitionException exception) {
        Token token = (Token) offendingSymbol;
        String text = "unexpected " + describe(token) 
                + (recognizer instanceof Parser parser ? expected(parser, exception) : "");
        throw CodecFailure.because(ErrorCode.SYNTAX_ERROR, text)
                .location(source.locate(token))
                .build();
    }

    /**
     * Shows a word on one line.
     *
     * @param token the word
     * @return its safe text between quotes, or what it stands for if it is not visible
     */
    private static String describe(Token token) {
        if (token.getType() == Token.EOF) {
            return "end of text";
        }
        String text = token.getText();
        return text.isBlank() ? "end of line" : "'" + SafeText.of(text) + "'";
    }

    /**
     * Lists what could have been accepted.
     *
     * @param parser parser, at the place of the error
     * @param exception tells how the error was found, or {@code null}
     * @return the end of the sentence, or nothing if the list is too long or not known
     */
    private static String expected(Parser parser, RecognitionException exception) {
        // The parser read ahead and is still at an earlier word: its list would not match the faulty one.
        if (exception instanceof NoViableAltException ahead && ahead.getStartToken() != ahead.getOffendingToken()) {
            return "";
        }
        IntervalSet types = parser.getExpectedTokens();
        if (types.size() > MAXIMUM_EXPECTED) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (int type : types.toList()) {
            names.add(type == Token.EOF ? "end of text" : readable(parser.getVocabulary().getDisplayName(type)));
        }
        return ", expected " + String.join(" or ", names);
    }

    /**
     * Makes the name of a kind of word easier to read.
     *
     * @param name the word itself between quotes, or a name of the grammar such as {@code OPEN_BRACE}
     * @return the same quotes, or the name in small letters
     */
    private static String readable(String name) {
        return name.startsWith("'") ? name : name.toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
