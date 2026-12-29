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
import java.io.Serial;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Failure of an operation. Created by the library only.
 *
 * <p>The message is in English, may change between versions, and never holds message content. Control
 * characters are escaped in it. The key and the location are exact instead: escape them before writing
 * them to a log.
 *
 * <p>The serialized form is not part of the API. It leaves out the diagnostics.
 */
public abstract sealed class WsgdException extends RuntimeException
        permits DescriptionException, DecodeException, EncodeException {

    /** Version of the serialized form. */
    @Serial
    private static final long serialVersionUID = 1L;

    /** Value of {@link #offset} when the offset is not known. */
    private static final long UNKNOWN_OFFSET = -1;

    /** Stable code. */
    private final ErrorCode code;

    /** The details for people. */
    private final String summary;

    /** Limit that was exceeded, or {@code null}. */
    private final Limit exceededLimit;

    /** Place in the description, or {@code null}. */
    private final SourceLocation place;

    /** Key of the field, or {@code null}. */
    private final String fieldKey;

    /** Offset from the first bit of the message, or {@link #UNKNOWN_OFFSET}. */
    private final long offset;

    /** Diagnostics emitted before the failure, or {@code null} after a serialization. */
    private final transient Diagnostics earlierDiagnostics;

    /**
     * Creates an exception.
     *
     * @param details everything that is known about the failure
     */
    WsgdException(ErrorDetails details) {
        super(details.text(), details.cause());
        code = details.code();
        summary = details.summary();
        exceededLimit = details.limit().orElse(null);
        place = details.location().orElse(null);
        fieldKey = details.key().orElse(null);
        offset = details.bitOffset().orElse(UNKNOWN_OFFSET);
        earlierDiagnostics = details.diagnostics();
    }

    /**
     * Stable code of the error.
     *
     * @return the code, never {@code null}
     */
    public ErrorCode code() {
        return code;
    }

    /**
     * The limit that was exceeded, if the code is {@link ErrorCode#LIMIT_EXCEEDED}.
     *
     * @return the limit, or empty for any other code; never {@code null}
     */
    public Optional<Limit> limit() {
        return Optional.ofNullable(exceededLimit);
    }

    /**
     * Place in the description.
     *
     * @return the location, or empty if it is not known; never {@code null}
     */
    public Optional<SourceLocation> location() {
        return Optional.ofNullable(place);
    }

    /**
     * Key of the field.
     *
     * @return the key, or empty if it is not known; never {@code null}
     */
    public Optional<String> key() {
        return Optional.ofNullable(fieldKey);
    }

    /**
     * Offset from the first bit of the message.
     *
     * @return the offset, or empty if it is not known; never {@code null}
     */
    public OptionalLong bitOffset() {
        return offset == UNKNOWN_OFFSET ? OptionalLong.empty() : OptionalLong.of(offset);
    }

    /**
     * Diagnostics emitted before the failure.
     *
     * @return the diagnostics, never {@code null}
     */
    public Diagnostics diagnostics() {
        return earlierDiagnostics == null ? new Diagnostics(List.of(), 0, 0) : earlierDiagnostics;
    }

    /**
     * Gives the name of the class, the message, then what is known of the code, the key, the offset and the place.
     *
     * <p>Names are escaped and cut, unlike those of {@link #key()} and {@link #location()}: this text can go to a log.
     *
     * @return one line of text, never {@code null}
     */
    @Override
    public String toString() {
        return super.toString() + " (" + summary + ")";
    }
}
