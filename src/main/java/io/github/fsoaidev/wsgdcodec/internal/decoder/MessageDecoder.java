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
package io.github.fsoaidev.wsgdcodec.internal.decoder;

import io.github.fsoaidev.wsgdcodec.CodecOptions;
import io.github.fsoaidev.wsgdcodec.Diagnostic;
import io.github.fsoaidev.wsgdcodec.ErrorCode;
import io.github.fsoaidev.wsgdcodec.MessageDirection;
import io.github.fsoaidev.wsgdcodec.internal.converter.EnumConverter;
import io.github.fsoaidev.wsgdcodec.internal.converter.TextConverter;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.ByteOrder;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Decodes the messages of one description. Threads can share it: each message has its own state (QR-REL-002).
 */
public final class MessageDecoder {

    /** How to find the content of a message. */
    private final MessageLayout layout;

    /** What every message shares. */
    private final Shared shared;

    /**
     * What the messages of one description share. Nothing in it changes.
     *
     * @param types finds the types
     * @param enums finds the names of the values of the enums
     * @param texts converts the texts
     * @param options options of the application
     * @param firstOrder byte order at the start of each message
     */
    record Shared(
            TypeResolver types, EnumConverter enums, TextConverter texts, CodecOptions options, ByteOrder firstOrder) {
    }

    /**
     * Prepares the decoding.
     *
     * @param description the description
     * @param options options of the application
     */
    public MessageDecoder(Description description, CodecOptions options) {
        layout = description.message();
        shared = new Shared(new TypeResolver(description.types()), new EnumConverter(description.types().values()),
                new TextConverter(options.stringCharset()), options,
                description.byteOrder().orElse(ByteOrder.BIG_ENDIAN));
    }

    /**
     * Decodes one message (FR-DEC-001).
     *
     * @param buffer holds the message, from its position to its limit; never changed, not even its position
     * @param direction side that sent the message, if the caller gives it
     * @param values receives the values by key, in the order of the message; empty at first
     * @param diagnostics receives the diagnostics
     * @return the size of the message in bytes
     */
    public int decode(
            ByteBuffer buffer, Optional<MessageDirection> direction, Map<String, Object> values,
            Consumer<Diagnostic> diagnostics) {
        if (layout.needsDirection() && direction.isEmpty()) {
            throw CodecFailure.because(ErrorCode.DIRECTION_REQUIRED,
                    "the description has one main type for each direction: the direction must be given").build();
        }
        if (layout.totalLength().isPresent()) {
            throw CodecFailure.because(ErrorCode.UNSUPPORTED_CONSTRUCT, "MSG_TOTAL_LENGTH is not supported yet")
                    .location(layout.totalLength().get().location()).build();
        }
        MessageLayout.MainType main = direction.equals(Optional.of(MessageDirection.TO))
                ? layout.toSide() : layout.fromSide();
        new ContentDecoder(shared, buffer, values, diagnostics).decode(shared.types().find(main.name()));
        // Without a stated length, the message ends at the limit (FR-DEC-006).
        return buffer.remaining();
    }
}
