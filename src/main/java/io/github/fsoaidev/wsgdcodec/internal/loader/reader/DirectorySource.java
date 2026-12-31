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

import io.github.fsoaidev.wsgdcodec.internal.failure.SafeText;
import io.github.fsoaidev.wsgdcodec.spi.DescriptionSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Reads files below a folder, and refuses any name that leads out of it, links included (TH-04).
 *
 * <p>The application may call {@link #open} itself: it only throws standard exceptions (ADR 0023).
 */
public final class DirectorySource implements DescriptionSource {

    /** The root folder. */
    private final Path root;

    /**
     * Creates a source. The folder is not read yet.
     *
     * @param root the root folder
     */
    public DirectorySource(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    /**
     * Opens a file of the folder.
     *
     * @param name path of the file, from the root folder
     * @return its content
     * @throws AccessDeniedException if the name leads out of the folder
     * @throws IOException if the file is missing or unreadable
     */
    @Override
    public InputStream open(String name) throws IOException {
        Path file = locate(name).orElseThrow(() ->
                new AccessDeniedException(SafeText.of(name), null, "leads out of the root folder"));
        return open(file);
    }

    /**
     * Opens a file that {@link #locate} found.
     *
     * @param file real path of the file
     * @return its content
     * @throws IOException if the file is unreadable
     */
    static InputStream open(Path file) throws IOException {
        // A link put in place of the file after the check is refused.
        return Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Finds a file of the folder.
     *
     * @param name path of the file, from the root folder
     * @return its real path, or empty if the name leads out of the folder
     * @throws IOException if the file is missing or unreadable
     */
    Optional<Path> locate(String name) throws IOException {
        if (name.matches("(?s)[A-Za-z]:.*")) {
            // A drive of Windows. Another system would search a folder of this name.
            return Optional.empty();
        }
        Path wanted = resolve(name);
        // Checked before touching the disk: nothing is learnt about files outside the folder.
        if (!wanted.startsWith(root)) {
            return Optional.empty();
        }
        // Then with every link followed. The caller opens the path that was checked, not the name.
        Path real = wanted.toRealPath();
        if (!real.startsWith(root.toRealPath())) {
            return Optional.empty();
        }
        if (!Files.isRegularFile(real)) {
            // A folder, or a pipe that could block for ever.
            throw new NoSuchFileException(SafeText.of(name), null, "not a regular file");
        }
        return Optional.of(real);
    }

    /**
     * Turns a name into a path.
     *
     * @param name path of the file, from the root folder
     * @return the absolute path, without {@code ..}; may lie outside the folder
     * @throws NoSuchFileException if the system cannot have a file of this name
     */
    private Path resolve(String name) throws NoSuchFileException {
        try {
            // An absolute name replaces the root, and is then refused, even if it leads into the folder.
            Path path = root.getFileSystem().getPath(name);
            return path.isAbsolute() ? path.getRoot() : root.resolve(path).normalize();
        } catch (InvalidPathException e) {
            NoSuchFileException failure = new NoSuchFileException(SafeText.of(name), null, "impossible name");
            failure.initCause(e);
            throw failure;
        }
    }
}
