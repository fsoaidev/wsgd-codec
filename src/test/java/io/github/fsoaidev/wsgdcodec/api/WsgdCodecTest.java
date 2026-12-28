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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.loader.DescriptionLoader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Loads descriptions through the public API (FR-DSC-001, FR-DSC-009, FR-DIA-002, FR-DIA-004, QR-PER-002).
 */
class WsgdCodecTest {

    /** Protocol file of a small original description. */
    private static final String PROTOCOL = """
            PROTONAME Greenhouse sensors
            PROTOABBREV greenhouse   # comment
            MSG_HEADER_TYPE Header
            MSG_ID_FIELD_NAME kind
            MSG_MAIN_TYPE Report
            MSG_TITLE kind
            PROTO_TYPE_DEFINITIONS
            include greenhouse.fdesc;
            """;

    /** Format file of the same description. */
    private static final String FORMAT = """
            byte_order as_host;
            struct Header { uint8 kind; }
            struct Report { Header header; uint8{ns=255} humidity; }
            """;

    /** Folder of the test. */
    @TempDir
    private Path folder;

    /**
     * A path gives a codec, with the names and the diagnostics of the description.
     *
     * @throws IOException if the files cannot be written
     */
    @Test
    void loadsPath() throws IOException {
        WsgdCodec codec = WsgdCodec.load(write(PROTOCOL, FORMAT));
        assertEquals(new ProtocolInfo("Greenhouse sensors", "", "greenhouse"), codec.protocol());
        assertEquals(List.of(DiagnosticCode.IGNORED_CONSTRUCT, DiagnosticCode.MACHINE_DEPENDENT),
                codec.loadDiagnostics().kept().stream().map(Diagnostic::code).toList());
        assertEquals(1, codec.loadDiagnostics().infoCount());
        assertEquals(CodecOptions.defaults().limit(Limit.TEXT_NESTING), codec.options().limit(Limit.TEXT_NESTING));
    }

    /**
     * The three names are given as they are written (FR-DSC-009).
     *
     * @throws IOException if the files cannot be written
     */
    @Test
    void givesProtocolNames() throws IOException {
        String names = "PROTONAME Greenhouse, 2nd floor\nPROTOSHORTNAME Green House\nPROTOABBREV green.house\n";
        Path file = write(names + PROTOCOL.substring(PROTOCOL.indexOf("MSG_HEADER_TYPE")), FORMAT);
        assertEquals(new ProtocolInfo("Greenhouse, 2nd floor", "Green House", "green.house"),
                WsgdCodec.load(file).protocol());
    }

    /**
     * The options are used, and given back.
     *
     * @throws IOException if the files cannot be written
     */
    @Test
    void usesOptions() throws IOException {
        Path file = write("# \u00e9t\u00e9\n" + PROTOCOL, FORMAT);
        CodecOptions options = CodecOptions.defaults()
                .withDescriptionCharset(StandardCharsets.US_ASCII).withLimit(Limit.KEPT_DIAGNOSTICS, 1);
        WsgdCodec codec = WsgdCodec.load(file, options);
        assertSame(options, codec.options());
        assertEquals(List.of(DiagnosticCode.MALFORMED_TEXT),
                codec.loadDiagnostics().kept().stream().map(Diagnostic::code).toList());
        assertEquals(2, codec.loadDiagnostics().warningCount());
        assertEquals(1, codec.loadDiagnostics().infoCount());
    }

    /**
     * The files are not read again after the loading.
     *
     * @throws IOException if the files cannot be written or deleted
     */
    @Test
    void readsFilesOnce() throws IOException {
        Path file = write(PROTOCOL, FORMAT);
        WsgdCodec codec = WsgdCodec.load(file);
        Files.delete(file);
        Files.delete(folder.resolve("greenhouse.fdesc"));
        assertEquals("greenhouse", codec.protocol().abbreviation());
    }

    /**
     * A failure gives its code, its place, the diagnostics emitted before it, and where it arose.
     *
     * @throws IOException if the files cannot be written
     */
    @Test
    void reportsFailure() throws IOException {
        Path file = write(PROTOCOL, FORMAT + "struct Bad { Missing a; }");
        DescriptionException error = assertThrows(DescriptionException.class, () -> WsgdCodec.load(file));
        assertEquals(ErrorCode.UNDEFINED_NAME, error.code());
        assertEquals(Optional.of(new SourceLocation("greenhouse.fdesc", 4, 14)), error.location());
        assertEquals("type 'Missing' is not defined", error.getMessage());
        assertEquals(List.of(DiagnosticCode.IGNORED_CONSTRUCT, DiagnosticCode.MACHINE_DEPENDENT),
                error.diagnostics().kept().stream().map(Diagnostic::code).toList());
        assertNull(error.getCause());
        assertTrue(Arrays.stream(error.getStackTrace())
                .anyMatch(one -> one.getClassName().equals(DescriptionLoader.class.getName())));
    }

    /** A file that cannot be read gives its cause. */
    @Test
    void reportsUnreadableFile() {
        DescriptionException missing = assertThrows(DescriptionException.class,
                () -> WsgdCodec.load(folder.resolve("missing.wsgd")));
        assertEquals(ErrorCode.SOURCE_UNREADABLE, missing.code());
        assertInstanceOf(NoSuchFileException.class, missing.getCause());
        for (Path path : List.of(folder, folder.toAbsolutePath().getRoot(), Path.of(""))) {
            assertEquals(ErrorCode.SOURCE_UNREADABLE,
                    assertThrows(DescriptionException.class, () -> WsgdCodec.load(path)).code());
        }
    }

    /**
     * An include that leaves the folder is refused (QR-SEC-004).
     *
     * @throws IOException if the files cannot be written
     */
    @Test
    void refusesIncludeOutsideTheFolder() throws IOException {
        Path file = write(PROTOCOL + "include ../secret.fdesc;", FORMAT);
        DescriptionException error = assertThrows(DescriptionException.class, () -> WsgdCodec.load(file));
        assertEquals(ErrorCode.INCLUDE_REFUSED, error.code());
        assertEquals(Optional.of(new SourceLocation("greenhouse.wsgd", 9, 1)), error.location());
    }

    /** A source of the application gives the files. */
    @Test
    void loadsSource() {
        assertEquals("greenhouse", WsgdCodec.load(WsgdCodecTest::open, "greenhouse.wsgd", CodecOptions.defaults())
                .protocol().abbreviation());
    }

    /** Missing arguments are refused. */
    @Test
    void refusesNull() {
        CodecOptions options = CodecOptions.defaults();
        assertThrows(NullPointerException.class, () -> WsgdCodec.load(null));
        assertThrows(NullPointerException.class, () -> WsgdCodec.load(Path.of("a.wsgd"), null));
        assertThrows(NullPointerException.class, () -> WsgdCodec.load(null, "greenhouse.wsgd", options));
        assertThrows(NullPointerException.class, () -> WsgdCodec.load(WsgdCodecTest::open, null, options));
        assertThrows(NullPointerException.class, () -> WsgdCodec.load(WsgdCodecTest::open, "greenhouse.wsgd", null));
        assertThrows(NullPointerException.class, () -> DescriptionSources.ofDirectory(null));
    }

    /**
     * Threads that load the same description at the same time get the same result (QR-REL-002, QR-REL-003).
     *
     * @throws Exception if a thread fails
     */
    @Test
    void loadsInSeveralThreads() throws Exception {
        Callable<List<Object>> loading = () -> {
            WsgdCodec codec = WsgdCodec.load(WsgdCodecTest::open, "greenhouse.wsgd", CodecOptions.defaults());
            return List.of(codec.protocol(), codec.loadDiagnostics());
        };
        List<Object> expected = loading.call();
        try (ExecutorService threads = Executors.newFixedThreadPool(8)) {
            for (Future<List<Object>> result : threads.invokeAll(Collections.nCopies(200, loading))) {
                assertEquals(expected, result.get());
            }
        }
    }

    /**
     * Writes a description.
     *
     * @param protocol text of the protocol file
     * @param format text of the format file
     * @return the protocol file
     * @throws IOException if a file cannot be written
     */
    private Path write(String protocol, String format) throws IOException {
        Files.writeString(folder.resolve("greenhouse.fdesc"), format);
        return Files.writeString(folder.resolve("greenhouse.wsgd"), protocol);
    }

    /**
     * Opens a file of the description from memory.
     *
     * @param name name of the file
     * @return its content
     */
    private static InputStream open(String name) {
        String text = name.endsWith(".wsgd") ? PROTOCOL : FORMAT;
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
