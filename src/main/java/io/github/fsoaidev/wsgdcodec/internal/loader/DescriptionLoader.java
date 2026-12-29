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
package io.github.fsoaidev.wsgdcodec.internal.loader;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.diagnostics.DiagnosticCollector;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.failure.SafeText;
import io.github.fsoaidev.wsgdcodec.internal.loader.checker.DefinitionBuilder;
import io.github.fsoaidev.wsgdcodec.internal.loader.checker.DescriptionChecker;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.DefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser.IncludeDefinitionContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.parser.DescriptionParser;
import io.github.fsoaidev.wsgdcodec.internal.loader.parser.ProtocolSyntax;
import io.github.fsoaidev.wsgdcodec.internal.loader.parser.SourceText;
import io.github.fsoaidev.wsgdcodec.internal.loader.reader.SourceFile;
import io.github.fsoaidev.wsgdcodec.internal.loader.reader.SourceReader;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.spi.DescriptionSource;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Optional;

/**
 * Loads one description: reads its files, checks them and builds the model (FR-DSC-001). Used once.
 */
public final class DescriptionLoader {

    /** Reads the files. */
    private final SourceReader reader;

    /** Parses the files. */
    private final DescriptionParser parser;

    /** Options of the application. */
    private final CodecOptions options;

    /** Receives the diagnostics. */
    private final DiagnosticCollector diagnostics;

    /** Files being read: each one includes the next one. */
    private final Deque<OpenFile> openFiles = new ArrayDeque<>();

    /** Number of files included so far. */
    private long includedFiles;

    /**
     * Creates a loader.
     *
     * @param source gives the files
     * @param options options of the application
     * @param diagnostics receives the diagnostics
     */
    private DescriptionLoader(DescriptionSource source, CodecOptions options, DiagnosticCollector diagnostics) {
        this.reader = new SourceReader(source, options, diagnostics::add);
        this.parser = new DescriptionParser(options.limit(Limit.TEXT_NESTING));
        this.options = options;
        this.diagnostics = diagnostics;
    }

    /**
     * File whose definitions are being read.
     *
     * @param name its name, from the root folder
     * @param identity tells whether two names lead to the same file
     * @param text its text
     * @param builder builds its definitions
     * @param remaining definitions still to read
     */
    private record OpenFile(
            String name, String identity, SourceText text, DefinitionBuilder builder,
            Iterator<DefinitionContext> remaining) {
    }

    /**
     * Loads a description.
     *
     * @param source gives the files
     * @param protocolFile name of the protocol file, given to the source
     * @param options options of the application
     * @param diagnostics receives the diagnostics
     * @return the description
     */
    public static Description load(
            DescriptionSource source, String protocolFile, CodecOptions options, DiagnosticCollector diagnostics) {
        return new DescriptionLoader(source, options, diagnostics).load(protocolFile);
    }

    /**
     * Loads a description.
     *
     * @param protocolFile name of the protocol file
     * @return the description
     */
    private Description load(String protocolFile) {
        SourceFile file = reader.read(protocolFile, Optional.empty());
        SourceText text = SourceText.ofFile(protocolFile, file.text());
        ProtocolSyntax syntax = parser.parseProtocolFile(text);
        DescriptionChecker checker = new DescriptionChecker(text, parser, options, diagnostics::add);
        checker.readSettings(syntax.settings());
        openFiles.push(new OpenFile(
                protocolFile, file.identity(), text, checker.definitionsOf(text), syntax.definitions().iterator()));
        readDefinitions(checker);
        return checker.build();
    }

    /**
     * Reads the definitions of the open files, and of those they include, in the order of the text.
     *
     * <p>A loop, so that a high limit on the number of files does not exhaust the stack.
     *
     * @param checker builds the description
     */
    private void readDefinitions(DescriptionChecker checker) {
        while (!openFiles.isEmpty()) {
            OpenFile current = openFiles.peek();
            if (!current.remaining().hasNext()) {
                openFiles.pop();
            } else {
                DefinitionContext definition = current.remaining().next();
                if (definition instanceof IncludeDefinitionContext include) {
                    openFiles.push(include(include, current.text().locate(include.getStart()), checker));
                } else {
                    current.builder().build(definition);
                }
            }
        }
    }

    /**
     * Opens an included file (F-36).
     *
     * @param syntax the include
     * @param location its place
     * @param checker builds the description
     * @return the file, ready to be read
     */
    private OpenFile include(
            IncludeDefinitionContext syntax, SourceLocation location, DescriptionChecker checker) {
        long maximum = options.limit(Limit.INCLUDED_FILES);
        includedFiles++;
        if (includedFiles > maximum) {
            throw CodecFailure.because(ErrorCode.LIMIT_EXCEEDED, "more than " + maximum + " files are included")
                    .limit(Limit.INCLUDED_FILES).location(location).build();
        }
        String written = syntax.getChild(1).getText();
        String name = SourceReader.resolve(
                syntax.QUOTED_FILE_NAME() == null ? written : written.substring(1, written.length() - 1),
                openFiles.element().name());
        SourceFile file = reader.read(name, Optional.of(location));
        if (openFiles.stream().anyMatch(one -> one.identity().equals(file.identity()))) {
            throw CodecFailure.because(ErrorCode.INCLUDE_CYCLE, "'" + SafeText.of(name) + "' includes itself")
                    .location(location).build();
        }
        SourceText text = SourceText.ofFile(name, file.text());
        return new OpenFile(name, file.identity(), text, checker.definitionsOf(text),
                parser.parseFormatFile(text).definition().iterator());
    }
}
