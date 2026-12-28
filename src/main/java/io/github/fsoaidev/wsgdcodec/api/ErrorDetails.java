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
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * What the entry points give to create a public exception. Not public: only the library creates one.
 *
 * @param code stable code
 * @param text explanation for people, with names already escaped
 * @param summary the other details for people, on one line, with names already escaped
 * @param limit limit that was exceeded, if any
 * @param location place in the description, if known
 * @param key key of the field, if known
 * @param bitOffset offset from the first bit of the message, if known
 * @param diagnostics diagnostics emitted before the failure
 * @param cause external cause, or {@code null} if there is none
 */
record ErrorDetails(
        ErrorCode code,
        String text,
        String summary,
        Optional<Limit> limit,
        Optional<SourceLocation> location,
        Optional<String> key,
        OptionalLong bitOffset,
        Diagnostics diagnostics,
        Throwable cause) {
}
