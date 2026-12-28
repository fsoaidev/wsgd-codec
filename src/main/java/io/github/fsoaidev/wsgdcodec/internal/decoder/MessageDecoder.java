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

import io.github.fsoaidev.wsgdcodec.api.MessageDirection;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.HeaderValues;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription.MainType;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.SwitchTable;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Consumer;

/**
 * Decodes the messages of one description. Threads can share it: each message has its own state (QR-REL-002).
 */
public final class MessageDecoder {

    /** What every message shares. */
    private final PreparedDescription description;

    /**
     * Prepares the decoding.
     *
     * @param description the description
     * @param options options of the application
     */
    public MessageDecoder(Description description, CodecOptions options) {
        this.description = new PreparedDescription(description, options);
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
        MainType main = description.mainType(direction);
        MessageLayout layout = description.layout();
        HeaderValues found = new HeaderValues(description.options());
        long headerBits = readHeader(buffer, found, diagnostics);
        checkHeaderLength(headerBits, diagnostics);
        // Without a stated length, the message ends at the limit (FR-DEC-006).
        int size = layout.totalLength().isEmpty() ? buffer.remaining()
                : new TotalLength(found).calculate(layout.totalLength().get(),
                        Math.ceilDiv(headerBits, Byte.SIZE), buffer.remaining());
        ContentDecoder content = new ContentDecoder(
                description, buffer.slice(buffer.position(), size), values, (_, _, _) -> { }, diagnostics);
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
            return new ContentDecoder(description, buffer, new HashMap<>(), found, _ -> { })
                    .decodeHeader(description.header());
        } catch (CodecFailure _) {
            return new ContentDecoder(description, buffer, new HashMap<>(), found, diagnostics)
                    .decodeHeader(description.header());
        }
    }

    /**
     * Compares the size of the header with the one stated by the description (FR-DEC-024).
     *
     * @param headerBits size of the header in bits
     * @param diagnostics receives the diagnostic
     */
    private void checkHeaderLength(long headerBits, Consumer<Diagnostic> diagnostics) {
        OptionalLong stated = description.layout().headerLength();
        // Divided, since a product could overflow.
        if (stated.isPresent() && (headerBits % Byte.SIZE != 0
                || headerBits / Byte.SIZE != stated.getAsLong())) {
            diagnostics.accept(new Diagnostic(DiagnosticCode.HEADER_LENGTH_MISMATCH,
                    "the header has " + headerBits + " bits, and the description states "
                            + stated.getAsLong() + " bytes",
                    description.header().definition().map(TypeDefinition::location), Optional.empty(),
                    OptionalLong.of(headerBits)));
        }
    }

    /**
     * Chooses the content of the message.
     *
     * @param main a switch on a value
     * @param found values of the header
     * @return the case, or empty if no case matches
     */
    private Optional<SwitchTable.Choice> choose(MainType main, HeaderValues found) {
        // The loader refuses a switch on a value that receives none.
        Expression selector = main.selector().orElseThrow();
        Object value = selector instanceof Expression.Reference field
                ? found.find(field).content()
                : description.plainValues().find(selector).orElseThrow(() -> HeaderValues.unsupported(selector));
        return main.table().orElseThrow().find(value);
    }
}
