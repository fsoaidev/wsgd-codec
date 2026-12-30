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
package io.github.fsoaidev.wsgdcodec.api;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostics;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.decoder.MessageDecoder;
import io.github.fsoaidev.wsgdcodec.internal.diagnostics.DiagnosticCollector;
import io.github.fsoaidev.wsgdcodec.internal.encoder.MessageEncoder;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ConstantCalculator;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.failure.SafeText;
import io.github.fsoaidev.wsgdcodec.internal.loader.DescriptionLoader;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.spi.DescriptionSource;
import java.nio.ByteBuffer;
import java.nio.ReadOnlyBufferException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.StringJoiner;

/**
 * A loaded description with its options. Decodes and encodes messages.
 *
 * <p>Immutable: threads can share it. The files of the description are read once, by {@code load}.
 *
 * <p>This version handles messages of a fixed structure. An operation that reaches a construct of a later version
 * fails with the code {@link ErrorCode#UNSUPPORTED_CONSTRUCT}, and loading announces it with a warning.
 */
public final class WsgdCodec {

    /** Names stated by the description. */
    private final ProtocolInfo protocol;

    /** Decodes the messages. */
    private final MessageDecoder decoder;

    /** Encodes the messages. */
    private final MessageEncoder encoder;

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
        this.protocol = description.protocol();
        this.decoder = new MessageDecoder(description, options);
        this.encoder = new MessageEncoder(description, options);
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
        return load(DescriptionSources.ofDirectory(folder), Objects.toString(file.getFileName(), ""), options);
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
            Description description = ConstantCalculator.calculate(
                    DescriptionLoader.load(source, protocolFile, options, diagnostics), options, diagnostics::add);
            return new WsgdCodec(description, diagnostics.snapshot(), options);
        } catch (CodecFailure failure) {
            DescriptionException exception = new DescriptionException(details(failure, diagnostics.snapshot()));
            exception.setStackTrace(failure.getStackTrace());
            throw exception;
        }
    }

    /**
     * Decodes one message, from the position of a buffer.
     *
     * <p>The limit is at or after the end of the message. After success, the position is at the end of the message.
     * After a failure, it has not moved. Nothing else changes in the buffer, and its byte order has no effect.
     *
     * <p>The header is read alone first. A failure found there gives the key from the header type, such as
     * {@code kind}, even if the map would hold {@code header.kind}.
     *
     * <p>If a single field of the header chooses the content of the message, the map gives its value with the key
     * {@code @id} too, before the others: see {@link DecodeResult}.
     *
     * @param buffer holds the message
     * @return the values and the diagnostics, never {@code null}
     * @throws DecodeException if the message cannot be decoded, or if the description needs a direction
     * @throws NullPointerException if an argument is {@code null}
     */
    public DecodeResult decode(ByteBuffer buffer) {
        return decode(buffer, Optional.empty());
    }

    /**
     * Decodes one message sent in the given direction. The direction has no effect if the description has a single
     * main type. Otherwise same as {@link #decode(ByteBuffer)}.
     *
     * @param buffer holds the message
     * @param direction side that sent the message
     * @return the values and the diagnostics, never {@code null}
     * @throws DecodeException if the message cannot be decoded
     * @throws NullPointerException if an argument is {@code null}
     */
    public DecodeResult decode(ByteBuffer buffer, MessageDirection direction) {
        return decode(buffer, Optional.of(direction));
    }

    /**
     * Encodes one message, at the position of a buffer.
     *
     * <p>The keys and the types are those that {@link #decode(ByteBuffer)} gives: see {@link DecodeResult}. Any integer
     * type of Java is accepted in place of {@code Long}, {@code BigInteger} included, and any integer type or
     * {@code Float} in place of {@code Double}. An enum takes the name of a member, or an integer.
     *
     * <p>If the header chooses the content of the message, the key {@code @id} must give the message identifier, and
     * the library writes it in its field. The key of this field is not needed: if it is there, it must hold the same
     * identifier. A map given by {@link #decode(ByteBuffer)} suits. If several fields of the header choose the content,
     * or none, the message cannot be encoded.
     *
     * <p>A value that is absent or {@code null} is written as the no-statement value of the field, or as 0 if it has
     * none. The total length needs no value: it is computed. A key that matches no field gives a diagnostic.
     *
     * <p>After success, the position is just after the message. After a failure, it has not moved, but the bytes
     * between it and the limit may have changed. The byte order of the buffer has no effect.
     *
     * @param values the values by key, never changed. A value may be {@code null}
     * @param buffer receives the message
     * @return the size of the message and the diagnostics, never {@code null}
     * @throws EncodeException if the message cannot be encoded, or if the description needs a direction
     * @throws ReadOnlyBufferException if the buffer is read-only
     * @throws NullPointerException if an argument is {@code null}
     */
    public EncodeResult encode(Map<String, ?> values, ByteBuffer buffer) {
        return encode(values, buffer, Optional.empty());
    }

    /**
     * Encodes one message sent in the given direction. The direction has no effect if the description has a single
     * main type. Otherwise same as {@link #encode(Map, ByteBuffer)}.
     *
     * @param values the values by key, never changed. A value may be {@code null}
     * @param buffer receives the message
     * @param direction side that sends the message
     * @return the size of the message and the diagnostics, never {@code null}
     * @throws EncodeException if the message cannot be encoded
     * @throws ReadOnlyBufferException if the buffer is read-only
     * @throws NullPointerException if an argument is {@code null}
     */
    public EncodeResult encode(Map<String, ?> values, ByteBuffer buffer, MessageDirection direction) {
        return encode(values, buffer, Optional.of(direction));
    }

    /**
     * Names stated by the description.
     *
     * @return the names, empty for those that are not stated, never {@code null}
     */
    public ProtocolInfo protocol() {
        return protocol;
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
     * Decodes one message.
     *
     * @param buffer holds the message
     * @param direction side that sent the message, if it is given
     * @return the result
     */
    private DecodeResult decode(ByteBuffer buffer, Optional<MessageDirection> direction) {
        DiagnosticCollector diagnostics = new DiagnosticCollector(options.limit(Limit.KEPT_DIAGNOSTICS));
        try {
            SequencedMap<String, Object> values = new LinkedHashMap<>();
            int size = decoder.decode(buffer, direction, values, diagnostics::add);
            DecodeResult result = new DecodeResult(values, diagnostics.snapshot());
            buffer.position(buffer.position() + size);
            return result;
        } catch (CodecFailure failure) {
            DecodeException exception = new DecodeException(details(failure, diagnostics.snapshot()));
            exception.setStackTrace(failure.getStackTrace());
            throw exception;
        }
    }

    /**
     * Encodes one message.
     *
     * @param values the values by key
     * @param buffer receives the message
     * @param direction side that sends the message, if it is given
     * @return the result
     */
    private EncodeResult encode(Map<String, ?> values, ByteBuffer buffer, Optional<MessageDirection> direction) {
        Objects.requireNonNull(values, "values");
        if (buffer.isReadOnly()) {
            throw new ReadOnlyBufferException();
        }
        DiagnosticCollector diagnostics = new DiagnosticCollector(options.limit(Limit.KEPT_DIAGNOSTICS));
        try {
            int size = encoder.encode(values, buffer, direction, diagnostics::add);
            EncodeResult result = new EncodeResult(size, diagnostics.snapshot());
            buffer.position(buffer.position() + size);
            return result;
        } catch (CodecFailure failure) {
            EncodeException exception = new EncodeException(details(failure, diagnostics.snapshot()));
            exception.setStackTrace(failure.getStackTrace());
            throw exception;
        }
    }

    /**
     * Turns an internal failure into what a public exception needs (ADR 0023).
     *
     * @param failure the failure
     * @param diagnostics diagnostics emitted before it
     * @return the details
     */
    private static ErrorDetails details(CodecFailure failure, Diagnostics diagnostics) {
        StringJoiner summary = new StringJoiner(", ").add(failure.code().name());
        failure.key().ifPresent(key -> summary.add("key '" + SafeText.of(key) + "'"));
        failure.bitOffset().ifPresent(offset -> summary.add("bit " + offset));
        failure.location().ifPresent(place -> summary.add(
                SafeText.of(place.file()) + ":" + place.line() + ":" + place.column()));
        return new ErrorDetails(failure.code(), failure.getMessage(), summary.toString(), failure.limit(),
                failure.location(),
                failure.key(), failure.bitOffset(), diagnostics, failure.getCause());
    }
}
