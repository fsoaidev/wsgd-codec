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
package io.github.fsoaidev.wsgdcodec.internal.loader.reader;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.failure.SafeText;
import io.github.fsoaidev.wsgdcodec.spi.DescriptionSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Consumer;

/**
 * Reads the files of one description, within the limits.
 */
public final class SourceReader {

    /** Largest array that every virtual machine can create. */
    private static final long LARGEST_ARRAY = Integer.MAX_VALUE - 8L;

    /** Bytes that some editors write before a text in UTF-8. In another charset, they would be three characters. */
    private static final byte[] BYTE_ORDER_MARK = {(byte) 0xef, (byte) 0xbb, (byte) 0xbf};

    /** Gives the files. */
    private final DescriptionSource source;

    /** Charset of the files. */
    private final Charset charset;

    /** Highest size of a file, in bytes. */
    private final int maximumSize;

    /** Receives the diagnostics. */
    private final Consumer<Diagnostic> diagnostics;

    /**
     * Creates a reader.
     *
     * @param source gives the files
     * @param options charset and limits
     * @param diagnostics receives the diagnostics
     */
    public SourceReader(DescriptionSource source, CodecOptions options, Consumer<Diagnostic> diagnostics) {
        this.source = source;
        this.charset = options.descriptionCharset();
        this.maximumSize = (int) Math.min(options.limit(Limit.DESCRIPTION_FILE_SIZE), LARGEST_ARRAY - 1);
        this.diagnostics = diagnostics;
    }

    /**
     * Reads a file.
     *
     * @param name name given to the source
     * @param place place that asks for the file; empty for the protocol file
     * @return the file
     */
    public SourceFile read(String name, Optional<SourceLocation> place) {
        try {
            if (source instanceof DirectorySource directory) {
                Path file = directory.locate(name).orElseThrow(() -> failure(ErrorCode.INCLUDE_REFUSED,
                        quoted(name) + " leads out of the root folder", place).build());
                try (InputStream content = DirectorySource.open(file)) {
                    return new SourceFile(file.toString(), text(name, content, place));
                }
            }
            try (InputStream content = requireStream(source.open(name))) {
                return new SourceFile(name, text(name, content, place));
            }
        } catch (IOException e) {
            throw failure(ErrorCode.SOURCE_UNREADABLE, "cannot read " + quoted(name), place).causedBy(e);
        }
    }

    /**
     * Finds the name of an included file from the root folder. The name written is a path from the folder of the file
     * that includes it, where a backslash separates folders as {@code /} does (AMB-18).
     *
     * @param written the name written
     * @param includer name of the file that holds the include, from the root folder
     * @return the name, with {@code /} only, and without any {@code .} or {@code ..} that can be avoided; an absolute
     *     path stays absolute
     */
    public static String resolve(String written, String includer) {
        // First of all: every check that follows sees the same path on each system (TH-04).
        String path = written.replace('\\', '/');
        if (path.matches("(?s)/.*|[A-Za-z]:.*")) {
            return path;
        }
        String base = includer.replace('\\', '/');
        String folder = base.substring(0, base.lastIndexOf('/') + 1);
        Deque<String> parts = new ArrayDeque<>();
        for (String part : (folder + path).split("/", -1)) {
            if ("..".equals(part) && !parts.isEmpty() && !"..".equals(parts.getLast())) {
                parts.removeLast();
            } else if (!".".equals(part)) {
                parts.addLast(part);
            }
        }
        return String.join("/", parts);
    }

    /**
     * Refuses a missing stream, which a source of the application may give by mistake.
     *
     * @param stream the stream, or {@code null}
     * @return the stream
     * @throws IOException if there is none
     */
    private static InputStream requireStream(InputStream stream) throws IOException {
        if (stream == null) {
            throw new IOException("the description source gave no stream");
        }
        return stream;
    }

    /**
     * Reads a text. Bytes that do not suit the charset are replaced, and the first ones are reported
     * (FR-CFG-005).
     *
     * @param name name of the file
     * @param content content of the file
     * @param place place that asks for the file
     * @return the text
     * @throws IOException if the content is unreadable
     */
    private String text(String name, InputStream content, Optional<SourceLocation> place) throws IOException {
        // One byte more than allowed, to notice a file that is too large without reading all of it.
        byte[] bytes = content.readNBytes(maximumSize + 1);
        if (bytes.length > maximumSize) {
            throw failure(ErrorCode.LIMIT_EXCEEDED, quoted(name) + " has more than " + maximumSize + " bytes", place)
                    .limit(Limit.DESCRIPTION_FILE_SIZE)
                    .build();
        }
        int start = isMarked(bytes) && !StandardCharsets.UTF_8.equals(charset) ? BYTE_ORDER_MARK.length : 0;
        ByteBuffer kept = ByteBuffer.wrap(bytes, start, bytes.length - start);
        CharsetDecoder decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        CharBuffer valid = CharBuffer.allocate((int) Math.ceil(bytes.length * (double) decoder.maxCharsPerByte()));
        if (decoder.decode(kept, valid, true).isError()) {
            diagnostics.accept(new Diagnostic(
                    DiagnosticCode.MALFORMED_TEXT,
                    "some bytes do not suit the charset " + charset.name() + ", and were replaced",
                    Optional.of(endOf(name, valid.flip().toString())),
                    Optional.empty(),
                    OptionalLong.empty()));
        }
        return new String(bytes, start, bytes.length - start, charset);
    }

    /**
     * Tells whether a file starts with the mark that some editors write before a text in UTF-8.
     *
     * @param bytes the file
     * @return true if it does
     */
    private static boolean isMarked(byte[] bytes) {
        return bytes.length >= BYTE_ORDER_MARK.length
                && Arrays.equals(bytes, 0, BYTE_ORDER_MARK.length, BYTE_ORDER_MARK, 0, BYTE_ORDER_MARK.length);
    }

    /**
     * Gives the place that follows a text.
     *
     * @param name name of the file
     * @param text start of the file
     * @return the location of the next character
     */
    private static SourceLocation endOf(String name, String text) {
        int lineStart = text.lastIndexOf('\n') + 1;
        int line = 1 + (int) text.chars().filter(one -> one == '\n').count();
        return new SourceLocation(name, line, 1 + text.codePointCount(lineStart, text.length()));
    }

    /**
     * Prepares a failure.
     *
     * @param code its code
     * @param text its text
     * @param place place that asks for the file
     * @return the builder
     */
    private static CodecFailure.Builder failure(ErrorCode code, String text, Optional<SourceLocation> place) {
        return CodecFailure.because(code, text).location(place.orElse(null));
    }

    /**
     * Shows a name in a text.
     *
     * @param name the name
     * @return its safe form, between quotes
     */
    private static String quoted(String name) {
        return "'" + SafeText.of(name) + "'";
    }
}
