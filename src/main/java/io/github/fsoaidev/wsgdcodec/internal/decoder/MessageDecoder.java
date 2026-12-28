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

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.MessageDirection;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.internal.converter.EnumConverter;
import io.github.fsoaidev.wsgdcodec.internal.converter.TextConverter;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.ByteOrder;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Consumer;

/**
 * Decodes the messages of one description. Threads can share it: each message has its own state (QR-REL-002).
 */
public final class MessageDecoder {

    /** How to find the content of a message. */
    private final MessageLayout layout;

    /** What every message shares. */
    private final Shared shared;

    /** Gives the values that need no calculation. */
    private final PlainValues plainValues;

    /** Type of the header. */
    private final ResolvedType header;

    /** Main type of a message sent by the side "from", or of any message. */
    private final Entrance fromSide;

    /** Main type of a message sent by the side "to", or of any message. */
    private final Entrance toSide;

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
     * Main type, ready to be used.
     *
     * @param type the type
     * @param selector value given to the switch, if it is one
     * @param table cases of the switch, if it compares a value
     */
    private record Entrance(ResolvedType type, Optional<Expression> selector, Optional<SwitchTable> table) {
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
        plainValues = new PlainValues(shared.types(), shared.enums());
        header = shared.types().find(layout.headerType());
        fromSide = entrance(layout.fromSide());
        toSide = entrance(layout.toSide());
    }

    /**
     * Prepares a main type.
     *
     * @param main the main type
     * @return the same, ready to be used
     */
    private Entrance entrance(MessageLayout.MainType main) {
        ResolvedType type = shared.types().find(main.name());
        Optional<SwitchTable> table = type.definition().orElseThrow() instanceof TypeDefinition.Switch one
                && one.onValue() ? Optional.of(new SwitchTable(one.cases(), plainValues)) : Optional.empty();
        return new Entrance(type, main.argument().or(() -> type.argument().flatMap(Extent::value)), table);
    }

    /**
     * Decodes one message (FR-DEC-001): its header alone, then all of it from its first byte (FR-DEC-004).
     *
     * @param buffer holds the message, from its position; never changed, not even its position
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
        HeaderValues found = new HeaderValues(new LimitGuard(shared.options()));
        long headerBits = readHeader(buffer, found, diagnostics);
        checkHeaderLength(headerBits, diagnostics);
        // Without a stated length, the message ends at the limit (FR-DEC-006).
        int size = layout.totalLength().isEmpty() ? buffer.remaining()
                : new TotalLength(found).calculate(layout.totalLength().get(),
                        Math.ceilDiv(headerBits, Byte.SIZE), buffer.remaining());
        Entrance main = direction.equals(Optional.of(MessageDirection.TO)) ? toSide : fromSide;
        ContentDecoder content = new ContentDecoder(
                shared, buffer.slice(buffer.position(), size), values, (_, _, _) -> { }, diagnostics);
        if (main.table().isEmpty()) {
            content.decode(main.type());
        } else {
            content.decode(main.type(), choose(main, found));
        }
        return size;
    }

    /**
     * Reads the header alone. Its values and its diagnostics come with the main type, which starts from the same
     * byte. If this reading fails, there is no main type, so it is done again to give them.
     *
     * @param buffer holds the message
     * @param found receives the values of the header
     * @param diagnostics receives the diagnostics, only if the reading fails
     * @return the size of the header in bits
     */
    private long readHeader(ByteBuffer buffer, HeaderValues found, Consumer<Diagnostic> diagnostics) {
        try {
            return new ContentDecoder(shared, buffer, new HashMap<>(), found, _ -> { }).decodeHeader(header);
        } catch (CodecFailure _) {
            return new ContentDecoder(shared, buffer, new HashMap<>(), found, diagnostics).decodeHeader(header);
        }
    }

    /**
     * Compares the size of the header with the one stated by the description (FR-DEC-024).
     *
     * @param headerBits size of the header in bits
     * @param diagnostics receives the diagnostic
     */
    private void checkHeaderLength(long headerBits, Consumer<Diagnostic> diagnostics) {
        // Divided, since a product could overflow.
        if (layout.headerLength().isPresent() && (headerBits % Byte.SIZE != 0
                || headerBits / Byte.SIZE != layout.headerLength().getAsLong())) {
            diagnostics.accept(new Diagnostic(DiagnosticCode.HEADER_LENGTH_MISMATCH,
                    "the header has " + headerBits + " bits, and the description states "
                            + layout.headerLength().getAsLong() + " bytes",
                    header.definition().map(TypeDefinition::location), Optional.empty(),
                    OptionalLong.of(headerBits)));
        }
    }

    /**
     * Chooses the content of the message.
     *
     * @param main a switch on a value
     * @param found values of the header
     * @return the content, or empty if no case matches
     */
    private Optional<List<Statement>> choose(Entrance main, HeaderValues found) {
        // The loader refuses a switch on a value that receives none.
        Expression selector = main.selector().orElseThrow();
        Object value = selector instanceof Expression.Reference field
                ? found.find(field).content()
                : plainValues.find(selector).orElseThrow(() -> HeaderValues.unsupported(selector));
        return main.table().orElseThrow().find(value);
    }
}
