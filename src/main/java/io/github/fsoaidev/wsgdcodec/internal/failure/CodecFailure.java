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
package io.github.fsoaidev.wsgdcodec.internal.failure;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import java.io.Serial;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Stops an operation. The entry point turns it into a public exception, so it never reaches the application.
 */
public final class CodecFailure extends RuntimeException {

    /** Version of the serialized form. */
    @Serial
    private static final long serialVersionUID = 1L;

    /** Stable code. */
    private final ErrorCode code;

    /** Limit that was exceeded, or {@code null}. */
    private final Limit exceededLimit;

    /** Place in the description, or {@code null}. */
    private final SourceLocation place;

    /** Key of the field, or {@code null}. */
    private final String fieldKey;

    /** Offset from the first bit of the message, or {@code null}. */
    private final Long offset;

    /**
     * Creates a failure.
     *
     * @param builder everything that is known, except the cause
     * @param cause external cause, or {@code null}
     */
    private CodecFailure(Builder builder, Throwable cause) {
        super(builder.text, cause);
        code = builder.code;
        exceededLimit = builder.exceededLimit;
        place = builder.place;
        fieldKey = builder.fieldKey;
        offset = builder.offset;
    }

    /**
     * Starts the description of a failure.
     *
     * @param code stable code
     * @param text explanation, where names went through {@link SafeText}
     * @return a builder
     */
    public static Builder because(ErrorCode code, String text) {
        return new Builder(code, text);
    }

    /**
     * Stable code.
     *
     * @return the code
     */
    public ErrorCode code() {
        return code;
    }

    /**
     * Limit that was exceeded.
     *
     * @return the limit, or empty
     */
    public Optional<Limit> limit() {
        return Optional.ofNullable(exceededLimit);
    }

    /**
     * Place in the description.
     *
     * @return the location, or empty
     */
    public Optional<SourceLocation> location() {
        return Optional.ofNullable(place);
    }

    /**
     * Key of the field.
     *
     * @return the key, or empty
     */
    public Optional<String> key() {
        return Optional.ofNullable(fieldKey);
    }

    /**
     * Offset from the first bit of the message.
     *
     * @return the offset, or empty
     */
    public OptionalLong bitOffset() {
        return offset == null ? OptionalLong.empty() : OptionalLong.of(offset);
    }

    /**
     * Adds what the place of its detection did not know.
     *
     * @param location place in the description, if any
     * @param key key of the field, if any
     * @param currentOffset offset to use if the failure has none
     * @return a complete failure, with the same stack trace
     */
    public CodecFailure locatedAt(Optional<SourceLocation> location, Optional<String> key, long currentOffset) {
        CodecFailure complete = because(code, getMessage()).limit(exceededLimit).location(location.orElse(null))
                .key(key.orElse(null)).bitOffset(offset == null ? currentOffset : offset).causedBy(getCause());
        complete.setStackTrace(getStackTrace());
        return complete;
    }

    /**
     * Collects what is known about a failure. Used by one thread, for one failure.
     */
    public static final class Builder {

        /** Stable code. */
        private final ErrorCode code;

        /** Explanation. */
        private final String text;

        /** Limit that was exceeded, or {@code null}. */
        private Limit exceededLimit;

        /** Place in the description, or {@code null}. */
        private SourceLocation place;

        /** Key of the field, or {@code null}. */
        private String fieldKey;

        /** Offset from the first bit of the message, or {@code null}. */
        private Long offset;

        /**
         * Creates a builder.
         *
         * @param code stable code
         * @param text explanation
         */
        private Builder(ErrorCode code, String text) {
            this.code = Objects.requireNonNull(code, "code");
            this.text = Objects.requireNonNull(text, "text");
        }

        /**
         * Sets the limit that was exceeded.
         *
         * @param limit the limit
         * @return this builder
         */
        public Builder limit(Limit limit) {
            exceededLimit = limit;
            return this;
        }

        /**
         * Sets the place in the description.
         *
         * @param location the location
         * @return this builder
         */
        public Builder location(SourceLocation location) {
            place = location;
            return this;
        }

        /**
         * Sets the key of the field.
         *
         * @param key the key, exactly as it is
         * @return this builder
         */
        public Builder key(String key) {
            fieldKey = key;
            return this;
        }

        /**
         * Sets the offset from the first bit of the message.
         *
         * @param bitOffset the offset
         * @return this builder
         */
        public Builder bitOffset(long bitOffset) {
            offset = bitOffset;
            return this;
        }

        /**
         * Creates a failure without an external cause. The caller throws it.
         *
         * @return the failure
         */
        public CodecFailure build() {
            return new CodecFailure(this, null);
        }

        /**
         * Creates a failure with an external cause, such as an input error. The caller throws it.
         *
         * @param cause the cause
         * @return the failure
         */
        public CodecFailure causedBy(Throwable cause) {
            return new CodecFailure(this, cause);
        }
    }
}
