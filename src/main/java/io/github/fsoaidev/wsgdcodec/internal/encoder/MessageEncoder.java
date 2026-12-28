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
package io.github.fsoaidev.wsgdcodec.internal.encoder;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.MessageDirection;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription.MainType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.SwitchTable;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Unsupported;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Encodes the messages of one description. Threads can share it: each message has its own state (QR-REL-002).
 */
public final class MessageEncoder {

    /** What every message shares. */
    private final PreparedDescription description;

    /** Chooses the content of the messages sent by the side "from", or of any message. */
    private final ContentChooser fromSide;

    /** Chooses the content of the messages sent by the side "to", or of any message. */
    private final ContentChooser toSide;

    /**
     * Prepares the encoding.
     *
     * @param description the description
     * @param options options of the application
     */
    public MessageEncoder(Description description, CodecOptions options) {
        this.description = new PreparedDescription(description, options);
        fromSide = new ContentChooser(
                this.description, this.description.mainType(Optional.of(MessageDirection.FROM)));
        toSide = new ContentChooser(this.description, this.description.mainType(Optional.of(MessageDirection.TO)));
    }

    /**
     * Encodes one message (FR-ENC-001).
     *
     * @param values values by key, never changed
     * @param buffer receives the message, from its position; its position is never changed
     * @param direction side that sends the message, if the caller gives it
     * @param diagnostics receives the diagnostics
     * @return the size of the message in bytes
     */
    public int encode(
            Map<String, ?> values, ByteBuffer buffer, Optional<MessageDirection> direction,
            Consumer<Diagnostic> diagnostics) {
        MainType main = description.mainType(direction);
        // A copy: another map could change meanwhile, or have its own idea of what equal keys are.
        Map<String, Object> given = new LinkedHashMap<>(values);
        if (given.containsKey(null)) {
            throw CodecFailure.because(ErrorCode.INVALID_KEY, "a key of the map is null").build();
        }
        Optional<Expression> length = description.layout().totalLength();
        if (length.isPresent()) {
            throw Unsupported.because("the total length, when encoding").location(length.get().location()).build();
        }
        ContentChooser chooser = direction.equals(Optional.of(MessageDirection.TO)) ? toSide : fromSide;
        Optional<SwitchTable.Choice> choice = chooser.choose(given);
        return new ContentEncoder(description, buffer, given, diagnostics)
                .encode(main.type(), choice, chooser.headerBits());
    }
}
