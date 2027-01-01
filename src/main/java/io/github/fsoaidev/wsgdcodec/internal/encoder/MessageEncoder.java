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
import io.github.fsoaidev.wsgdcodec.internal.evaluator.OrderChange;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription.MainType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Unsupported;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Encodes the messages of one description. Threads can share it: each message has its own state (QR-REL-002).
 */
public final class MessageEncoder {

    /** What every message shares. */
    private final PreparedDescription description;

    /**
     * Largest number of times that a message is written. Each time settles one command at least of a header whose
     * conditions change the byte order.
     */
    private static final int LARGEST_ATTEMPTS = 8;

    /** What encoding needs to know of the messages of each side. */
    private final Map<MessageDirection, Side> sides = new ConcurrentHashMap<>();

    /**
     * What is known of the messages of one side.
     *
     * @param chooser chooses their content
     * @param length finds their length
     */
    private record Side(ContentChooser chooser, LengthFinder length) {
    }

    /**
     * Prepares the encoding.
     *
     * @param description the description
     * @param options options of the application
     */
    public MessageEncoder(Description description, CodecOptions options) {
        this.description = new PreparedDescription(description, options);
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
        // Seen as objects: a map made without generics can hold keys of any type.
        for (Object key : ((Map<?, ?>) values).keySet()) {
            if (key == null) {
                throw CodecFailure.because(ErrorCode.INVALID_KEY, "a key of the map is null").build();
            }
            if (!(key instanceof String)) {
                throw CodecFailure.because(ErrorCode.INVALID_KEY, "a key of the map is not a String").build();
            }
        }
        // A copy: another map could change meanwhile, or have its own idea of what equal keys are.
        Map<String, Object> given = new LinkedHashMap<>(values);
        // Without a direction, there is only one main type.
        Side side = sides.computeIfAbsent(direction.orElse(MessageDirection.FROM),
                _ -> new Side(new ContentChooser(description, main), new LengthFinder(description, main)));
        Optional<ContentChooser.Chosen> chosen = side.chooser().choose(given);
        // First, since it names the place if the header itself is not supported.
        long headerBits = side.chooser().headerBits();
        Set<LengthFinder.Mark> marks = side.length().find(chosen.map(ContentChooser.Chosen::choice));
        // Only the commands whose place is known, up to the first one that depends on the message.
        List<OrderChange> known = side.chooser().headerOrders();
        List<OrderChange> orders = known.stream().takeWhile(one -> one.texts().isEmpty()).toList();
        boolean isWrittenOnce = known.size() == orders.size();
        for (int attempt = 0; attempt < LARGEST_ATTEMPTS; attempt++) {
            // Kept until the message is right, if it can be written again.
            List<Diagnostic> kept = new ArrayList<>();
            ContentEncoder encoder = new ContentEncoder(description, buffer, orders, given, chosen, marks,
                    isWrittenOnce ? diagnostics : kept::add);
            OptionalInt size;
            try {
                size = encoder.encode(main, headerBits);
            } catch (CodecFailure failure) {
                kept.forEach(diagnostics);
                throw failure;
            }
            if (size.isPresent()) {
                kept.forEach(diagnostics);
                return size.getAsInt();
            }
            orders = encoder.headerOrders();
        }
        throw Unsupported.because("a header whose conditions change the byte order so many times")
                .location(description.header().definition().orElseThrow().location()).build();
    }
}
