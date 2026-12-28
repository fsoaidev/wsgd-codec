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
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescLexer;
import java.util.ArrayDeque;
import java.util.Deque;
import org.antlr.v4.runtime.Token;

/**
 * Measures the nesting depth of a text on its words, before the parser runs (QR-SEC-002, TH-01).
 *
 * <p>The parser is recursive, and so is its look-ahead: a check made while parsing could come too late. In
 * the grammar, every nesting starts with a word that this class counts.
 */
final class NestingGuard {

    /** Highest depth accepted. */
    private final long maximumDepth;

    /**
     * Creates a guard.
     *
     * @param maximumDepth highest depth accepted
     */
    NestingGuard(long maximumDepth) {
        this.maximumDepth = maximumDepth;
    }

    /**
     * Refuses a text that is nested too deeply. Unbalanced words are left to the parser.
     *
     * @param tokens every word of the text
     * @param source text that holds them
     */
    void check(Iterable<? extends Token> tokens, SourceText source) {
        Deque<Integer> open = new ArrayDeque<>();
        for (Token token : tokens) {
            int type = token.getType();
            if (opensLevel(type)) {
                open.push(type);
                if (open.size() > maximumDepth) {
                    throw tooDeep(source.locate(token));
                }
            } else if (closesLevel(type)) {
                // A '?' without ':' is an error, but must not make the depth wrong.
                while (isWaitingForColon(open)) {
                    open.pop();
                }
                open.poll();
            } else if (type == FdescLexer.COLON && isWaitingForColon(open)) {
                // A colon also ends a case, or separates attributes: only a '?' waits for it.
                open.pop();
            }
        }
    }

    /**
     * Creates the failure.
     *
     * @param place word that opens one level too many
     * @return the failure
     */
    private CodecFailure tooDeep(SourceLocation place) {
        return CodecFailure.because(
                        ErrorCode.LIMIT_EXCEEDED, "the text has more than " + maximumDepth + " levels of nesting")
                .limit(Limit.TEXT_NESTING)
                .location(place)
                .build();
    }

    /**
     * Tells whether a word opens a level.
     *
     * @param type kind of the word
     * @return true if it does
     */
    private static boolean opensLevel(int type) {
        return switch (type) {
            case FdescLexer.OPEN_PARENTHESIS, FdescLexer.OPEN_BRACKET, FdescLexer.OPEN_BRACE,
                    FdescLexer.OPEN_FREE_TEXT, FdescLexer.QUESTION -> true;
            default -> false;
        };
    }

    /**
     * Tells whether a word closes the last bracket.
     *
     * @param type kind of the word
     * @return true if it does
     */
    private static boolean closesLevel(int type) {
        return switch (type) {
            case FdescLexer.CLOSE_PARENTHESIS, FdescLexer.CLOSE_BRACKET, FdescLexer.CLOSE_BRACE -> true;
            default -> false;
        };
    }

    /**
     * Tells whether the last level was opened by a {@code ?}.
     *
     * @param open kinds of the words that opened the current levels
     * @return true if it was
     */
    private static boolean isWaitingForColon(Deque<Integer> open) {
        return !open.isEmpty() && open.peek() == FdescLexer.QUESTION;
    }
}
