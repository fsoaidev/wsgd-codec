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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.abort;

import io.github.fsoaidev.wsgdcodec.api.DescriptionSources;
import io.github.fsoaidev.wsgdcodec.spi.DescriptionSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Reads files inside a folder only (QR-SEC-004, CWE-22, CWE-59).
 */
class DirectorySourceTest {

    /** Content of the files that may be read. */
    private static final byte[] CONTENT = {1, 2, 3};

    /** Folder of the test. */
    @TempDir
    private Path folder;

    /** Root folder given to the source. */
    private Path root;

    /** Source under test. */
    private DescriptionSource source;

    /**
     * Creates a file inside the root, and others outside.
     *
     * @throws IOException if they cannot be created
     */
    @BeforeEach
    void createFiles() throws IOException {
        root = Files.createDirectories(folder.resolve("root"));
        Files.createDirectories(root.resolve("sub"));
        Files.write(root.resolve("a.fdesc"), CONTENT);
        Files.write(root.resolve("sub/b.fdesc"), CONTENT);
        Files.write(folder.resolve("secret"), new byte[] {9});
        Files.createDirectories(folder.resolve("root-2"));
        Files.write(folder.resolve("root-2/secret"), new byte[] {9});
        source = DescriptionSources.ofDirectory(root);
    }

    /**
     * Names that stay inside the root are read.
     *
     * @param name the name
     * @throws IOException if the file cannot be read
     */
    @ParameterizedTest
    @ValueSource(strings = {"a.fdesc", "sub/b.fdesc", "./a.fdesc", "sub/../a.fdesc", "../root/a.fdesc"})
    void readsFilesInside(String name) throws IOException {
        try (InputStream content = source.open(name)) {
            assertArrayEquals(CONTENT, content.readAllBytes());
        }
    }

    /**
     * Names that leave the root are refused, whether the file exists or not.
     *
     * @param name the name
     */
    @ParameterizedTest
    @ValueSource(strings = {"../secret", "../missing", "sub/../../secret", "../root-2/secret", "..", "../.."})
    void refusesParents(String name) {
        assertThrows(AccessDeniedException.class, () -> source.open(name));
    }

    /** An absolute name is refused, even if it leads inside the root. */
    @Test
    void refusesAbsoluteNames() {
        assertThrows(AccessDeniedException.class, () -> source.open(folder.resolve("secret").toString()));
        assertThrows(AccessDeniedException.class, () -> source.open(root.resolve("a.fdesc").toString()));
    }

    /** What is not a file, or cannot be one, is an input error. */
    @Test
    void reportsUnreadableNames() {
        for (String name : List.of("missing", "sub", "", ".", "a\0b")) {
            IOException error = assertThrows(IOException.class, () -> source.open(name), name);
            assertEquals(false, error instanceof AccessDeniedException, name);
        }
    }

    /**
     * A link is followed only if it leads inside the root.
     *
     * @throws IOException if a link cannot be read
     */
    @Test
    void followsLinksInsideOnly() throws IOException {
        link("inside", Path.of("sub", "b.fdesc"));
        link("outside", folder.resolve("secret"));
        link("folder", folder);
        link("loop", Path.of("loop"));
        try (InputStream content = source.open("inside")) {
            assertArrayEquals(CONTENT, content.readAllBytes());
        }
        assertThrows(AccessDeniedException.class, () -> source.open("outside"));
        assertThrows(AccessDeniedException.class, () -> source.open("folder/secret"));
        assertThrows(IOException.class, () -> source.open("loop"));
    }

    /**
     * The root itself may be a link.
     *
     * @throws IOException if a file cannot be read
     */
    @Test
    void acceptsLinkAsRoot() throws IOException {
        link("../link", root);
        try (InputStream content = DescriptionSources.ofDirectory(folder.resolve("link")).open("a.fdesc")) {
            assertArrayEquals(CONTENT, content.readAllBytes());
        }
    }

    /**
     * A file replaced by a link after the check is not opened.
     *
     * @throws IOException if the test files cannot be changed
     */
    @Test
    void refusesLinkPutAfterTheCheck() throws IOException {
        Path found = new DirectorySource(root).locate("a.fdesc").orElseThrow();
        Files.delete(root.resolve("a.fdesc"));
        link("a.fdesc", folder.resolve("secret"));
        assertThrows(IOException.class, () -> DirectorySource.open(found).close());
    }

    /**
     * Creates a link in the root, or skips the test where the system does not allow it.
     *
     * @param name name of the link
     * @param target what it leads to
     */
    private void link(String name, Path target) {
        try {
            Files.createSymbolicLink(root.resolve(name), target);
        } catch (IOException | UnsupportedOperationException e) {
            abort("this system does not allow links: " + e);
        }
    }
}
