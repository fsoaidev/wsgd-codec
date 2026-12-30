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

import static io.github.fsoaidev.wsgdcodec.api.Descriptions.check;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decodes any message, encodes the map, and decodes the result: the values are the same (FR-ENC-020, FR-ENC-014).
 *
 * <p>The messages come from the fuzzer, so their bytes may differ after a round trip: discarded bits, bytes that
 * remain, end of a line. The comparison of the bytes is a property test, on messages without any of these.
 */
class RoundTripFuzz {

    /** Reasons to refuse a map that comes from a message. The others would be faults of the library. */
    private static final Set<ErrorCode> ALLOWED = EnumSet.of(
            ErrorCode.UNSUPPORTED_CONSTRUCT, ErrorCode.LIMIT_EXCEEDED, ErrorCode.VALUE_OUT_OF_RANGE,
            ErrorCode.VALUE_DOES_NOT_FIT, ErrorCode.IDENTIFIER_REQUIRED, ErrorCode.NO_MATCHING_CASE,
            ErrorCode.LENGTH_INCONSISTENT);

    /** Remarks that a map that comes from a message never deserves. */
    private static final Set<DiagnosticCode> UNEXPECTED =
            EnumSet.of(DiagnosticCode.UNUSED_KEY, DiagnosticCode.INVALID_DEFAULT);

    /**
     * Goes from a message to a map, and back.
     *
     * @param data bytes chosen by the fuzzer
     */
    @FuzzTest(maxDuration = "1h")
    void givesTheSameValues(FuzzedDataProvider data) {
        CodecOptions options = Descriptions.options(data);
        MessageDirection direction = data.pickValue(MessageDirection.values());
        int size = 64 - data.consumeInt(0, 64);
        byte[] message = Arrays.copyOf(data.consumeBytes(size), size);
        WsgdCodec codec = Descriptions.loadPlain(data, options).orElse(null);
        if (codec == null) {
            return;
        }
        DecodeResult decoded;
        try {
            decoded = codec.decode(ByteBuffer.wrap(message), direction);
        } catch (DecodeException _) {
            return;
        }
        ByteBuffer buffer = bufferFor(message.length, decoded);
        if (decoded.values().containsValue(true)) {
            // Any number but 0 is true, and is written as 1: another one can choose another content (AMB-03).
            // The message written holds only 0 and 1, so it is the one that must not change.
            try {
                codec.encode(decoded.values(), buffer, direction);
            } catch (EncodeException _) {
                return;
            }
            if (buffer.position() == 0) {
                return;
            }
            decoded = codec.decode(buffer.flip(), direction);
            buffer = bufferFor(buffer.limit(), decoded);
        }
        EncodeResult encoded;
        try {
            encoded = codec.encode(decoded.values(), buffer, direction);
        } catch (EncodeException e) {
            // The content can depend on a length. One that is equal to its no-statement value is null in the map. One
            // that did not suit the message, which has a remark then, is replaced (ADR 0030).
            boolean isLength = e.code() == ErrorCode.LENGTH_REQUIRED && hasNullLength(decoded)
                    || e.code() == ErrorCode.BRANCH_CHANGED_BY_LENGTH && decoded.diagnostics().warningCount() > 0;
            check(isLength || ALLOWED.contains(e.code()), "a decoded map is refused: " + e);
            // With an identifier, a decoded map always names its message.
            check(e.code() != ErrorCode.IDENTIFIER_REQUIRED || decoded.values().get("@id") == null,
                    "the identifier of a decoded map is refused: " + e);
            return;
        }
        if (encoded.writtenBytes() == 0) {
            return;
        }
        Map<String, Object> again = codec.decode(buffer.flip(), direction).values();
        List<DiagnosticCode> remarks = encoded.diagnostics().kept().stream().map(Diagnostic::code).toList();
        check(remarks.stream().noneMatch(UNEXPECTED::contains), "unexpected remark: " + remarks);
        String before = show(decoded.values());
        String after = show(again);
        // The length was wrong in the message, or its content has another size once it is written again. The library
        // says nothing if the map gives no length, which is what a no-statement value looks like.
        if (!before.equals(after)) {
            check(remarks.contains(DiagnosticCode.LENGTH_REPLACED) || hasNullLength(decoded),
                    "the values change: " + before + " / " + after);
            checkStable(codec, again, Arrays.copyOf(buffer.array(), encoded.writtenBytes()), direction);
        }
    }

    /**
     * Checks that a message written by the library does not change when it is written again.
     *
     * @param codec the codec
     * @param values its values
     * @param message the message
     * @param direction side that sends it
     */
    private static void checkStable(
            WsgdCodec codec, Map<String, Object> values, byte[] message, MessageDirection direction) {
        ByteBuffer buffer = ByteBuffer.allocate(message.length + 1024);
        try {
            codec.encode(values, buffer, direction);
        } catch (EncodeException e) {
            check(ALLOWED.contains(e.code()) || e.code() == ErrorCode.LENGTH_REQUIRED,
                    "a message of the library is refused: " + e);
            return;
        }
        byte[] again = Arrays.copyOf(buffer.array(), buffer.position());
        check(Arrays.equals(message, again), "a message of the library changes: " + Arrays.toString(message) + " / "
                + Arrays.toString(again));
    }

    /**
     * Tells whether a field that can give the total length is equal to its no-statement value.
     *
     * @param decoded the values
     * @return true if it is
     */
    private static boolean hasNullLength(DecodeResult decoded) {
        return decoded.values().entrySet().stream()
                .anyMatch(entry -> entry.getValue() == null && entry.getKey().endsWith("size"));
    }

    /**
     * Makes a buffer that is large enough for a message once it is written again.
     *
     * @param size size of the message
     * @param decoded its values
     * @return the buffer. Each text that had no end mark gets one (AMB-05)
     */
    private static ByteBuffer bufferFor(int size, DecodeResult decoded) {
        return ByteBuffer.allocate(size + decoded.values().size() + 1024);
    }

    /**
     * Shows a map, content of the arrays included.
     *
     * @param values the map
     * @return its entries, in order
     */
    private static String show(Map<String, Object> values) {
        StringBuilder text = new StringBuilder();
        values.forEach((key, value) -> text.append(key).append('=')
                .append(value instanceof byte[] bytes ? Arrays.toString(bytes) : value).append(','));
        return text.toString();
    }
}
