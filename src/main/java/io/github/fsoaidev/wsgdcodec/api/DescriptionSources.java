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

import io.github.fsoaidev.wsgdcodec.internal.loader.reader.DirectorySource;
import io.github.fsoaidev.wsgdcodec.spi.DescriptionSource;
import java.nio.file.Path;

/**
 * Gives the sources of description files that the library provides.
 */
public final class DescriptionSources {

    /** Not used: this class has only static methods. */
    private DescriptionSources() {
    }

    /**
     * Reads files below a folder, and refuses any name that leads out of it, links included.
     *
     * <p>The method {@code open} of this source gives an {@link java.nio.file.AccessDeniedException} for such a
     * name.
     *
     * @param root the folder
     * @return the source, never {@code null}
     * @throws NullPointerException if the folder is {@code null}
     */
    public static DescriptionSource ofDirectory(Path root) {
        return new DirectorySource(root);
    }
}
