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
package io.github.fsoaidev.wsgdcodec.spi;

import java.io.IOException;
import java.io.InputStream;

/**
 * Gives access to description files.
 *
 * <p>An implementation is code of the application. It must check the names itself, since they come from
 * the description. If threads load descriptions at the same time from one source, it must allow that.
 */
@FunctionalInterface
public interface DescriptionSource {

    /**
     * Opens a file. The library reads it once, and closes the stream.
     *
     * @param name name given to the library for the protocol file. For an included file, its path from the same
     *     root, with {@code /} between the folders: the name written in the description is a path from the folder of
     *     the file that includes it. Never {@code null}
     * @return the content of the file, never {@code null}
     * @throws IOException if the file is missing, refused or unreadable
     */
    InputStream open(String name) throws IOException;
}
