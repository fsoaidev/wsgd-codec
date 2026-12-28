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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import org.antlr.v4.runtime.Token;

/**
 * Text to parse, with its place in the file it comes from.
 *
 * <p>Columns count characters as Unicode does: a character outside the basic plane counts for one.
 *
 * @param text the text
 * @param start place of its first character
 */
public record SourceText(String text, SourceLocation start) {

    /**
     * The whole text of a file.
     *
     * @param file name of the file
     * @param text content of the file
     * @return the text, placed at line 1 and column 1
     */
    public static SourceText ofFile(String file, String text) {
        return new SourceText(text, new SourceLocation(file, 1, 1));
    }

    /**
     * Gives the place of a word in its file.
     *
     * @param token a word of this text, or its end
     * @return the location
     */
    public SourceLocation locate(Token token) {
        return new SourceLocation(start.file(), token.getLine(), token.getCharPositionInLine() + 1);
    }

    /**
     * Gives the content of one word, to be parsed by another grammar.
     *
     * @param token a word of this text
     * @return the text of the word, with its place in the file
     */
    public SourceText part(Token token) {
        return new SourceText(token.getText(), locate(token));
    }
}
