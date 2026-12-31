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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.DescriptionSources;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.diagnostics.DiagnosticCollector;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.spi.DescriptionSource;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Reads texts from a source, and reports what goes wrong (FR-CFG-005, QR-SEC-002, ADR 0023).
 */
class SourceReaderTest {

    /** Place that asks for a file. */
    private static final SourceLocation PLACE = new SourceLocation("a.wsgd", 7, 1);

    /** Receives the diagnostics. */
    private final DiagnosticCollector diagnostics = new DiagnosticCollector(10);

    /** A text is read in the charset of the options. */
    @Test
    void readsCharset() {
        for (Charset charset : List.of(StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1, StandardCharsets.UTF_16)) {
            assertEquals("d\u00e9but", read("d\u00e9but".getBytes(charset), charset));
        }
        assertEquals("", read(new byte[0], StandardCharsets.UTF_8));
        assertEquals(List.of(), diagnostics.snapshot().kept());
    }

    /** Bytes that do not suit the charset are replaced, and the first ones are located. */
    @Test
    void reportsMalformedText() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.writeBytes("# one\n# \ud83c\udf31 ".getBytes(StandardCharsets.UTF_8));
        bytes.writeBytes("\u00e9t\u00e9".getBytes(StandardCharsets.ISO_8859_1));
        assertEquals("# one\n# \ud83c\udf31 \ufffdt\ufffd", read(bytes.toByteArray(), StandardCharsets.UTF_8));
        List<Diagnostic> kept = diagnostics.snapshot().kept();
        assertEquals(1, kept.size());
        assertEquals(DiagnosticCode.MALFORMED_TEXT, kept.getFirst().code());
        // The plant counts for one character.
        assertEquals(Optional.of(new SourceLocation("a.fdesc", 2, 5)), kept.getFirst().location());
    }

    /**
     * The name of an included file is a path from the folder of the file that includes it (AMB-18).
     *
     * @param written the name written
     * @param includer the file that includes it
     * @param expected the name from the root
     */
    @ParameterizedTest
    @CsvSource({
        "b.fdesc, a.wsgd, b.fdesc", "sub/b.fdesc, a.wsgd, sub/b.fdesc", "b.fdesc, sub/a.fdesc, sub/b.fdesc",
        "../b.fdesc, sub/a.fdesc, b.fdesc", "./b.fdesc, sub/./a.fdesc, sub/b.fdesc", "../b.fdesc, a.wsgd, ../b.fdesc",
        "../../b.fdesc, sub/a.fdesc, ../b.fdesc", "../../b.fdesc, ../a.fdesc, ../../../b.fdesc",
        "b.fdesc, sub\\a.fdesc, sub/b.fdesc", "/b.fdesc, sub/a.fdesc, /b.fdesc", "\\b.fdesc, sub/a.fdesc, /b.fdesc",
        "C:/b.fdesc, sub/a.fdesc, C:/b.fdesc", "sub\\b.fdesc, a.wsgd, sub/b.fdesc", "a\\..\\b.fdesc, c.wsgd, b.fdesc",
        "a\\..\\..\\b.fdesc, c.wsgd, ../b.fdesc", "..\\/b.fdesc, a.wsgd, ..//b.fdesc",
        "C:\\b.fdesc, a.wsgd, C:/b.fdesc", "\\\\server\\b.fdesc, a.wsgd, //server/b.fdesc"
    })
    void resolvesNames(String written, String includer, String expected) {
        assertEquals(expected, SourceReader.resolve(written, includer));
    }

    /** A character cut by the end of the file is malformed too. */
    @Test
    void reportsCutCharacter() {
        assertEquals("a\ufffd", read(new byte[] {'a', (byte) 0xc3}, StandardCharsets.UTF_8));
        assertEquals(Optional.of(new SourceLocation("a.fdesc", 1, 2)),
                diagnostics.snapshot().kept().getFirst().location());
    }

    /** An input error, when opening or later, becomes the cause of the failure. */
    @Test
    void reportsInputErrors() {
        IOException error = new IOException("broken");
        DescriptionSource closed = name -> {
            throw error;
        };
        CodecFailure atOpen = failure(closed);
        assertEquals(ErrorCode.SOURCE_UNREADABLE, atOpen.code());
        assertEquals(Optional.of(PLACE), atOpen.location());
        assertSame(error, atOpen.getCause());
        AtomicBoolean isClosed = new AtomicBoolean();
        CodecFailure atRead = failure(name -> new InputStream() {
            /** Always fails. */
            @Override
            public int read() throws IOException {
                throw error;
            }

            /** Records the call. */
            @Override
            public void close() {
                isClosed.set(true);
            }
        });
        assertSame(error, atRead.getCause());
        assertTrue(isClosed.get());
    }

    /** A missing stream is an input error. */
    @Test
    void reportsMissingStream() {
        CodecFailure failure = failure(name -> null);
        assertEquals(ErrorCode.SOURCE_UNREADABLE, failure.code());
        assertInstanceOf(IOException.class, failure.getCause());
    }

    /** The unchecked exceptions of the application pass unchanged. */
    @Test
    void letsApplicationExceptionsPass() {
        IllegalStateException error = new IllegalStateException("application");
        assertSame(error, assertThrows(IllegalStateException.class, () -> reader(name -> {
            throw error;
        }, CodecOptions.defaults()).read("a.fdesc", Optional.empty())));
    }

    /**
     * A name that leaves the folder is refused, and two names of one file have one identity.
     *
     * @param folder folder of the test
     * @throws IOException if the test files cannot be created
     */
    @Test
    void readsFolder(@TempDir Path folder) throws IOException {
        Files.createDirectory(folder.resolve("sub"));
        Files.writeString(folder.resolve("a.fdesc"), "text");
        DescriptionSource source = DescriptionSources.ofDirectory(folder);
        SourceReader reader = reader(source, CodecOptions.defaults());
        SourceFile first = reader.read("a.fdesc", Optional.empty());
        assertEquals("text", first.text());
        assertEquals(first, reader.read("sub/../a.fdesc", Optional.empty()));
        CodecFailure refused = assertThrows(CodecFailure.class, () -> reader.read("../a", Optional.of(PLACE)));
        assertEquals(ErrorCode.INCLUDE_REFUSED, refused.code());
        assertEquals(Optional.of(PLACE), refused.location());
        assertEquals("'../a' leads out of the root folder", refused.getMessage());
        CodecFailure missing = assertThrows(CodecFailure.class, () -> reader.read("b", Optional.empty()));
        assertEquals(ErrorCode.SOURCE_UNREADABLE, missing.code());
        assertEquals(Optional.empty(), missing.location());
    }

    /** A large file is not read beyond the limit. */
    @Test
    void stopsReadingAtTheLimit() {
        CodecOptions options = CodecOptions.defaults().withLimit(Limit.DESCRIPTION_FILE_SIZE, 10);
        // An endless file.
        SourceReader reader = reader(name -> new InputStream() {
            /** Always gives a letter. */
            @Override
            public int read() {
                return 'a';
            }
        }, options);
        CodecFailure failure = assertThrows(CodecFailure.class, () -> reader.read("a", Optional.empty()));
        assertEquals(ErrorCode.LIMIT_EXCEEDED, failure.code());
        assertEquals(Optional.of(Limit.DESCRIPTION_FILE_SIZE), failure.limit());
    }

    /**
     * Reads bytes.
     *
     * @param bytes content of a file
     * @param charset charset of the options
     * @return the text
     */
    private String read(byte[] bytes, Charset charset) {
        return reader(name -> new ByteArrayInputStream(bytes), CodecOptions.defaults().withDescriptionCharset(charset))
                .read("a.fdesc", Optional.empty()).text();
    }

    /**
     * Reads a source that fails.
     *
     * @param source the source
     * @return the failure
     */
    private CodecFailure failure(DescriptionSource source) {
        SourceReader reader = reader(source, CodecOptions.defaults());
        return assertThrows(CodecFailure.class, () -> reader.read("a.fdesc", Optional.of(PLACE)));
    }

    /**
     * Creates a reader.
     *
     * @param source the source
     * @param options the options
     * @return the reader
     */
    private SourceReader reader(DescriptionSource source, CodecOptions options) {
        return new SourceReader(source, options, diagnostics::add);
    }
}
