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
            ErrorCode.VALUE_DOES_NOT_FIT, ErrorCode.NO_MATCHING_CASE);

    /** Remarks that a map that comes from a message never deserves. */
    private static final Set<DiagnosticCode> UNEXPECTED =
            EnumSet.of(DiagnosticCode.UNUSED_KEY, DiagnosticCode.INVALID_DEFAULT);

    /** Remarks on a message that is not written again as it is, which can change its content. */
    private static final Set<DiagnosticCode> REWRITTEN = EnumSet.of(
            // Any number but 0 is true, and is written as 1 (AMB-03).
            DiagnosticCode.UNUSUAL_BOOLEAN,
            // The text gets its end mark (AMB-05).
            DiagnosticCode.UNTERMINATED_TEXT);

    /**
     * Goes from a message to a map, and back, then once more.
     *
     * <p>A message without any remark in {@link #REWRITTEN} keeps its values. Whatever the message, the one that the
     * library writes keeps its values and its size.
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
        boolean isKept = isKept(decoded);
        ByteBuffer buffer = bufferFor(message.length, decoded);
        EncodeResult encoded;
        try {
            encoded = codec.encode(decoded.values(), buffer, direction);
        } catch (EncodeException e) {
            // A length that did not suit the message is replaced, and the content can depend on it (ADR 0030).
            check(!isKept || isAllowed(e, decoded)
                    || e.code() == ErrorCode.BRANCH_CHANGED_BY_LENGTH && hasRemarks(decoded),
                    "a decoded map is refused: " + e);
            return;
        }
        if (encoded.writtenBytes() == 0) {
            return;
        }
        DecodeResult again = codec.decode(buffer.flip(), direction);
        if (isKept) {
            checkValues(decoded, encoded, again);
        }
        checkStable(codec, again, encoded.writtenBytes(), direction);
    }

    /**
     * Tells whether a message is written again with the same content.
     *
     * @param decoded its values and its remarks
     * @return false if it can change, or if some remarks are not known
     */
    private static boolean isKept(DecodeResult decoded) {
        List<Diagnostic> kept = decoded.diagnostics().kept();
        // The content does not always hold the header, so nothing is said about an unusual identifier (ADR 0032).
        return !Boolean.TRUE.equals(decoded.values().get("@id"))
                && kept.size() == decoded.diagnostics().infoCount() + decoded.diagnostics().warningCount()
                && kept.stream().map(Diagnostic::code).noneMatch(REWRITTEN::contains);
    }

    /**
     * Tells whether there is anything to say about a message.
     *
     * @param decoded its values and its remarks
     * @return true if there is
     */
    private static boolean hasRemarks(DecodeResult decoded) {
        return decoded.diagnostics().infoCount() + decoded.diagnostics().warningCount() > 0;
    }

    /**
     * Tells whether a map that comes from a message can be refused.
     *
     * @param refusal the failure
     * @param decoded the map
     * @return true if the contract says so
     */
    private static boolean isAllowed(EncodeException refusal, DecodeResult decoded) {
        return switch (refusal.code()) {
            // With an identifier, a decoded map always names its message.
            case IDENTIFIER_REQUIRED -> decoded.values().get("@id") == null;
            // The message itself can be wrong: its size, or the size of one of its loops.
            case LENGTH_INCONSISTENT -> hasRemarks(decoded) || isPaddingLost(refusal, decoded);
            default -> ALLOWED.contains(refusal.code());
        };
    }

    /**
     * Tells whether a failure comes from padding that goes up to the end, such as {@code spare[*]}. It has no key, so
     * the map does not tell its size: the message can become shorter than its header (ADR 0033).
     *
     * @param refusal the failure
     * @param decoded the map
     * @return true if it can
     */
    private static boolean isPaddingLost(EncodeException refusal, DecodeResult decoded) {
        return refusal.key().isPresent()
                ? decoded.values().keySet().stream().noneMatch(key -> key.startsWith(refusal.key().get()))
                : refusal.getMessage().contains("a header has at least")
                // The same, if the size of the header depends on a condition.
                || refusal.getMessage().contains("does not hold a whole header");
    }

    /**
     * Checks that the values do not change.
     *
     * @param decoded values of the first message
     * @param encoded what the library says when it writes them
     * @param again values of the message written
     */
    private static void checkValues(DecodeResult decoded, EncodeResult encoded, DecodeResult again) {
        List<DiagnosticCode> remarks = encoded.diagnostics().kept().stream().map(Diagnostic::code).toList();
        check(remarks.stream().noneMatch(UNEXPECTED::contains), "unexpected remark: " + remarks);
        String before = show(decoded.values());
        String after = show(again.values());
        // A length can be wrong in the message, which has a remark then. The library says so when it replaces it,
        // except if the map does not give it: this is what a no-statement value looks like.
        boolean isLengthReplaced = remarks.contains(DiagnosticCode.LENGTH_REPLACED)
                || decoded.values().containsValue(null) && hasRemarks(decoded);
        check(isLengthReplaced || before.equals(after), "the values change: " + before + " / " + after);
    }

    /**
     * Checks that the values of a message written by the library do not change when it is written again. Its bytes can:
     * a missing text is made of zeros, and an empty one can have a line feed.
     *
     * @param codec the codec
     * @param decoded its values
     * @param size its size
     * @param direction side that sends it
     */
    private static void checkStable(WsgdCodec codec, DecodeResult decoded, int size, MessageDirection direction) {
        ByteBuffer buffer = bufferFor(size, decoded);
        try {
            EncodeResult encoded = codec.encode(decoded.values(), buffer, direction);
            check(encoded.diagnostics().kept().stream().map(Diagnostic::code).noneMatch(UNEXPECTED::contains),
                    "unexpected remark on a message of the library: " + encoded.diagnostics());
        } catch (EncodeException e) {
            check(isAllowed(e, decoded), "a message of the library is refused: " + e);
            return;
        }
        check(size == buffer.position(), "a message of the library has another size: " + size + " / "
                + buffer.position());
        String before = show(decoded.values());
        String after = show(codec.decode(buffer.flip(), direction).values());
        check(before.equals(after), "a message of the library changes: " + before + " / " + after);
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
