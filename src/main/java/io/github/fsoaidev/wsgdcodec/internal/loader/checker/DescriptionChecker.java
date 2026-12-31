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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.WsgdFileParser.SettingContext;
import io.github.fsoaidev.wsgdcodec.internal.loader.parser.DescriptionParser;
import io.github.fsoaidev.wsgdcodec.internal.loader.parser.SourceText;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import java.util.List;
import java.util.function.Consumer;

/**
 * Builds and checks one description, file after file. Used by one thread.
 */
public final class DescriptionChecker {

    /** What the files share. */
    private final LoadContext context;

    /** Reads the settings of the protocol file. */
    private final LayoutBuilder layout;

    /**
     * Creates a builder.
     *
     * @param protocolFile the protocol file
     * @param parser parses the values of the settings
     * @param options options of the application
     * @param diagnostics receives the diagnostics
     */
    public DescriptionChecker(
            SourceText protocolFile, DescriptionParser parser, CodecOptions options,
            Consumer<Diagnostic> diagnostics) {
        this.context = new LoadContext(new Registry(), new Remarks(diagnostics), options);
        this.layout = new LayoutBuilder(protocolFile, parser, context);
    }

    /**
     * Reads the settings of the protocol file. Called first.
     *
     * @param settings the settings, in the order of the file
     */
    public void readSettings(List<SettingContext> settings) {
        layout.read(settings);
    }

    /**
     * Prepares the reading of the definitions of one file.
     *
     * @param file the file
     * @return a builder that adds them to this description
     */
    public DefinitionBuilder definitionsOf(SourceText file) {
        return new DefinitionBuilder(file, context);
    }

    /**
     * Ends the description, and checks what needs all of it. Called last.
     *
     * @return the description
     */
    public Description build() {
        context.registry().checkAliases();
        MessageLayout message = layout.build();
        Description description = context.registry().toDescription(layout.protocol(), message);
        context.registry().checkUses();
        ScopeChecker.check(message, context.registry());
        if (!context.registry().hasByteOrder()) {
            OrderChecker.find(description.types().values(), message).ifPresent(place ->
                    context.remarks().add(DiagnosticCode.BYTE_ORDER_NOT_STATED,
                            "a message can hold this field before any byte order: little endian is assumed", place));
        }
        return description;
    }
}
