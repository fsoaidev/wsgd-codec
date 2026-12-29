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
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ContentWalker;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription.MainType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.SwitchTable;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Unsupported;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Encodes the messages of one description. Threads can share it: each message has its own state (QR-REL-002).
 */
public final class MessageEncoder {

    /** What every message shares. */
    private final PreparedDescription description;

    /** What encoding needs to know of the messages of each side, by the byte order in effect at their first byte. */
    private final Map<ByteOrder, Side> fromSides = new ConcurrentHashMap<>();

    /** The same for the messages sent by the side "to", if they are not the same. */
    private final Map<ByteOrder, Side> toSides = new ConcurrentHashMap<>();

    /** Byte order at the end of the header, or {@code null} before the first message. */
    private volatile HeaderOrder headerOrder;

    /**
     * What is known of the messages of one side.
     *
     * @param chooser chooses their content
     * @param length finds their length
     */
    private record Side(ContentChooser chooser, LengthFinder length) {
    }

    /**
     * Byte order at the end of the header.
     *
     * @param order the order
     * @param isSure false if a condition of the header can change it
     */
    private record HeaderOrder(ByteOrder order, boolean isSure) {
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
        Map<ByteOrder, Side> sides = direction.equals(Optional.of(MessageDirection.TO)) ? toSides : fromSides;
        HeaderOrder start = headerOrder();
        if (start.isSure()) {
            return encoder(sides, main, start.order(), given, buffer, diagnostics).run();
        }
        // A value of the header decides of the order with which the whole message is read, header included. Both orders
        // are tried apart: the right one is the one that the header then gives.
        CodecFailure failure = null;
        for (ByteOrder order : List.of(start.order(), opposite(start.order()))) {
            try {
                if (isRight(sides, main, order, given, buffer.remaining())) {
                    return encoder(sides, main, order, given, buffer, diagnostics).run();
                }
            } catch (CodecFailure e) {
                failure = failure == null ? e : failure;
            }
        }
        throw failure != null ? failure
                : Unsupported.because("a header whose byte order depends on this order itself")
                        .location(description.header().definition().orElseThrow().location()).build();
    }

    /**
     * Finds the byte order at the end of the header. This is searched for the first message, then kept.
     *
     * @return the order
     */
    private HeaderOrder headerOrder() {
        HeaderOrder known = headerOrder;
        if (known == null) {
            ContentWalker walker = new FieldFinder(
                    description, List.of(), List.of(), description.firstOrder()).walker();
            try {
                walker.walk(description.header());
            } catch (CodecFailure _) {
                // The choice of the content meets the same construct, and tells its place.
            }
            known = new HeaderOrder(walker.order(), walker.isOrderSure());
            headerOrder = known;
        }
        return known;
    }

    /**
     * Gives the other byte order.
     *
     * @param order an order
     * @return the other one
     */
    private static ByteOrder opposite(ByteOrder order) {
        return order == ByteOrder.BIG_ENDIAN ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN;
    }

    /**
     * Writes a message apart, and tells whether a reader would read it with the same byte order.
     *
     * @param sides what is known of the messages of this side
     * @param main their main type
     * @param order byte order in effect at the first byte
     * @param values values by key
     * @param space number of bytes that the message can take
     * @return true if the header gives this order
     */
    private boolean isRight(
            Map<ByteOrder, Side> sides, MainType main, ByteOrder order, Map<String, Object> values, int space) {
        Encoding trial = encoder(sides, main, order, values, ByteBuffer.allocate(space), _ -> { });
        trial.run();
        return trial.encoder().orderOfHeader().equals(order);
    }

    /**
     * Prepares the encoding of a message.
     *
     * @param sides what is known of the messages of this side
     * @param main their main type
     * @param order byte order in effect at the first byte
     * @param values values by key
     * @param buffer receives the message
     * @param diagnostics receives the diagnostics
     * @return the encoding, ready to be run
     */
    private Encoding encoder(
            Map<ByteOrder, Side> sides, MainType main, ByteOrder order, Map<String, Object> values, ByteBuffer buffer,
            Consumer<Diagnostic> diagnostics) {
        Side side = sides.computeIfAbsent(order, one -> new Side(
                new ContentChooser(description, main, one), new LengthFinder(description, main, one)));
        Optional<SwitchTable.Choice> choice = side.chooser().choose(values);
        // First, since it names the place if the header itself is not supported.
        long headerBits = side.chooser().headerBits();
        return new Encoding(new ContentEncoder(
                description, buffer, order, values, side.length().find(choice), diagnostics), main, choice, headerBits);
    }

    /**
     * Encoding of one message, ready to be run once.
     *
     * @param encoder writes the message
     * @param main its main type
     * @param choice its content, if the main type is a switch
     * @param headerBits smallest size of the header
     */
    private record Encoding(
            ContentEncoder encoder, MainType main, Optional<SwitchTable.Choice> choice, long headerBits) {

        /**
         * Writes the message.
         *
         * @return its size in bytes
         */
        int run() {
            return encoder.encode(main, choice, headerBits);
        }
    }
}
