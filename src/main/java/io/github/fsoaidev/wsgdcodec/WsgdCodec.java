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
package io.github.fsoaidev.wsgdcodec;

import io.github.fsoaidev.wsgdcodec.internal.diagnostics.DiagnosticCollector;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.loader.DescriptionLoader;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import java.nio.file.Path;
import java.util.Objects;

/**
 * A loaded description with its options.
 *
 * <p>Immutable: threads can share it. The files of the description are read once, by {@code load}.
 *
 * <p>This version checks descriptions. Decoding comes with version 0.2.0, and encoding with version 0.3.0.
 */
public final class WsgdCodec {

    /** The description. */
    private final Description description;

    /** Diagnostics emitted while loading. */
    private final Diagnostics loadDiagnostics;

    /** Options of the application. */
    private final CodecOptions options;

    /**
     * Creates a codec.
     *
     * @param description the description
     * @param loadDiagnostics diagnostics emitted while loading
     * @param options options of the application
     */
    private WsgdCodec(Description description, Diagnostics loadDiagnostics, CodecOptions options) {
        this.description = description;
        this.loadDiagnostics = loadDiagnostics;
        this.options = options;
    }

    /**
     * Loads a description with the default options.
     *
     * <p>Included files are searched from the folder of the protocol file, and must be inside it. This applies to
     * the files that links lead to, protocol file included.
     *
     * @param protocolFile the protocol file ({@code .wsgd})
     * @return a codec, ready to use, never {@code null}
     * @throws DescriptionException if a file cannot be read, or if the description is wrong
     * @throws NullPointerException if an argument is {@code null}
     */
    public static WsgdCodec load(Path protocolFile) {
        return load(protocolFile, CodecOptions.defaults());
    }

    /**
     * Loads a description with the given options.
     *
     * <p>Included files are searched from the folder of the protocol file, and must be inside it. This applies to
     * the files that links lead to, protocol file included.
     *
     * @param protocolFile the protocol file ({@code .wsgd})
     * @param options the options
     * @return a codec, ready to use, never {@code null}
     * @throws DescriptionException if a file cannot be read, or if the description is wrong
     * @throws NullPointerException if an argument is {@code null}
     */
    public static WsgdCodec load(Path protocolFile, CodecOptions options) {
        Path file = protocolFile.toAbsolutePath().normalize();
        // The root of the file system has no parent and no name. It is a folder, so reading it fails below.
        Path folder = Objects.requireNonNullElse(file.getParent(), file);
        return load(DescriptionSource.ofDirectory(folder), Objects.toString(file.getFileName(), ""), options);
    }

    /**
     * Loads a description from any source, for example class path resources.
     *
     * @param source gives the files
     * @param protocolFile name of the protocol file, given to the source
     * @param options the options
     * @return a codec, ready to use, never {@code null}
     * @throws DescriptionException if a file cannot be read, or if the description is wrong
     * @throws NullPointerException if an argument is {@code null}
     */
    public static WsgdCodec load(DescriptionSource source, String protocolFile, CodecOptions options) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(protocolFile, "protocolFile");
        DiagnosticCollector diagnostics = new DiagnosticCollector(options.limit(Limit.KEPT_DIAGNOSTICS));
        try {
            Description description = DescriptionLoader.load(source, protocolFile, options, diagnostics);
            return new WsgdCodec(description, diagnostics.snapshot(), options);
        } catch (CodecFailure failure) {
            DescriptionException exception = new DescriptionException(details(failure, diagnostics.snapshot()));
            exception.setStackTrace(failure.getStackTrace());
            throw exception;
        }
    }

    /**
     * Names stated by the description.
     *
     * @return the names, empty for those that are not stated, never {@code null}
     */
    public ProtocolInfo protocol() {
        return description.protocol();
    }

    /**
     * Diagnostics emitted while loading.
     *
     * @return the diagnostics, in the order in which they arose, never {@code null}
     */
    public Diagnostics loadDiagnostics() {
        return loadDiagnostics;
    }

    /**
     * Options used by this codec.
     *
     * @return the options, never {@code null}
     */
    public CodecOptions options() {
        return options;
    }

    /**
     * Turns an internal failure into what a public exception needs (ADR 0023).
     *
     * @param failure the failure
     * @param diagnostics diagnostics emitted before it
     * @return the details
     */
    private static ErrorDetails details(CodecFailure failure, Diagnostics diagnostics) {
        return new ErrorDetails(failure.code(), failure.getMessage(), failure.limit(), failure.location(),
                failure.key(), failure.bitOffset(), diagnostics, failure.getCause());
    }
}
