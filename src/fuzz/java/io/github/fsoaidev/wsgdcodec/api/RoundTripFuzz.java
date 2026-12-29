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
import java.util.Collections;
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
        ByteBuffer buffer = ByteBuffer.allocate(1024);
        EncodeResult encoded;
        try {
            encoded = codec.encode(decoded.values(), buffer, direction);
        } catch (EncodeException e) {
            // Without an offset, no message was chosen: the case that was decoded does not hold the identifier, and a
            // key of the same name can have another type in another case.
            check(ALLOWED.contains(e.code()) || e.bitOffset().isEmpty()
                    || designatesAnother(codec, message, decoded.values(), direction),
                    "a decoded map is refused: " + e);
            return;
        }
        if (encoded.writtenBytes() == 0) {
            return;
        }
        Map<String, Object> again = codec.decode(buffer.flip(), direction).values();
        if (isAnotherMessage(message, buffer, decoded.values(), again)) {
            return;
        }
        List<DiagnosticCode> remarks = encoded.diagnostics().kept().stream().map(Diagnostic::code).toList();
        check(remarks.stream().noneMatch(UNEXPECTED::contains), "unexpected remark: " + remarks);
        // The length was wrong in the message, or its content has another size once it is written again.
        if (!remarks.contains(DiagnosticCode.LENGTH_REPLACED)) {
            String before = show(decoded.values());
            String after = show(again);
            check(before.equals(after), "the values change: " + before + " / " + after);
        }
    }

    /**
     * Recognizes the only accepted difference: the case that was decoded does not hold the identifier, and one of its
     * keys is the identifier of another case. The map designates this other message, and nothing in it tells so.
     *
     * @param message the first message
     * @param buffer holds the second one, from its first byte
     * @param before values of the first one
     * @param after values of the second one
     * @return true if the two have neither the same identifier nor the same keys
     */
    private static boolean isAnotherMessage(
            byte[] message, ByteBuffer buffer, Map<String, Object> before, Map<String, Object> after) {
        // The identifier is always at the start of the header, and has two bytes at most.
        int compared = Math.min(2, Math.min(message.length, buffer.limit()));
        boolean isSameStart = Arrays.equals(message, 0, compared, buffer.array(), 0, compared);
        return !isSameStart && !before.keySet().equals(after.keySet());
    }

    /**
     * Proves that the map designates another message, when its encoding fails: one of its entries is enough to choose
     * a message that starts with other bytes.
     *
     * @param codec the codec
     * @param message the first message
     * @param values its values
     * @param direction side that sends the message
     * @return true if there is such an entry
     */
    private static boolean designatesAnother(
            WsgdCodec codec, byte[] message, Map<String, Object> values, MessageDirection direction) {
        try {
            codec.encode(Map.of(), ByteBuffer.allocate(1024), direction);
            // The map chooses nothing here: a refusal has another cause.
            return false;
        } catch (EncodeException e) {
            if (e.code() != ErrorCode.IDENTIFIER_REQUIRED) {
                return false;
            }
        }
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            ByteBuffer buffer = ByteBuffer.allocate(1024);
            int written;
            try {
                written = codec.encode(
                        Collections.singletonMap(entry.getKey(), entry.getValue()), buffer, direction).writtenBytes();
            } catch (EncodeException e) {
                // What precedes the failure is written. If the content is too short for a header, this is all of it.
                written = e.code() == ErrorCode.LENGTH_INCONSISTENT ? 1 : (int) e.bitOffset().orElse(0) / Byte.SIZE;
            }
            int compared = Math.min(2, Math.min(message.length, written));
            if (!Arrays.equals(message, 0, compared, buffer.array(), 0, compared)) {
                return true;
            }
        }
        return false;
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
