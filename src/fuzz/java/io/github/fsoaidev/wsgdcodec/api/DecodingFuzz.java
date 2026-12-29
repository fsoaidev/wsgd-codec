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
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Map;

/**
 * Decodes any message with any description: nothing outside the message has an effect, and the only exception allowed
 * is the documented one (QR-REL-001, QR-SEC-001, QR-SEC-002, QR-SEC-003, FR-DEC-022).
 *
 * <p>The descriptions come from {@link Descriptions}. Each message is decoded twice, in the middle of two buffers
 * whose other bytes differ. A read outside the message would give two different results, or a value that the message
 * does not hold.
 */
class DecodingFuzz {

    /** Number of guard bytes on each side of the message. */
    private static final int GUARD = 32;

    /**
     * Decodes a message.
     *
     * @param data bytes chosen by the fuzzer
     */
    @FuzzTest(maxDuration = "1h")
    void decodes(FuzzedDataProvider data) {
        CodecOptions options = Descriptions.options(data);
        MessageDirection direction = data.pickValue(MessageDirection.values());
        // Without data left, a choice gives its lowest value. Short inputs must give long messages, completed with
        // zeros: otherwise most of them would end in the header.
        int size = 64 - data.consumeInt(0, 64);
        byte[] message = Arrays.copyOf(data.consumeBytes(size), size);
        WsgdCodec codec = Descriptions.load(data, options).orElse(null);
        if (codec == null) {
            return;
        }
        String first = decode(codec, message, direction, (byte) 0, false);
        String second = decode(codec, message, direction, (byte) 0xFF, true);
        if (!first.equals(second)) {
            throw new AssertionError("bytes outside the message have an effect: " + first + " / " + second);
        }
    }

    /**
     * Decodes a message placed between guard bytes, and checks the contract of the buffer.
     *
     * @param codec the codec
     * @param message the message
     * @param direction side that sent the message
     * @param guard value of the guard bytes
     * @param isDirect true for a buffer outside the heap
     * @return what the operation gives, as a text
     */
    private static String decode(
            WsgdCodec codec, byte[] message, MessageDirection direction, byte guard, boolean isDirect) {
        byte[] content = new byte[message.length + 2 * GUARD];
        Arrays.fill(content, guard);
        System.arraycopy(message, 0, content, GUARD, message.length);
        ByteBuffer buffer = isDirect ? ByteBuffer.allocateDirect(content.length) : ByteBuffer.allocate(content.length);
        int end = GUARD + message.length;
        buffer.put(content).limit(end).position(GUARD);
        StringBuilder shown = new StringBuilder();
        try {
            DecodeResult result = codec.decode(buffer, direction);
            for (Map.Entry<String, Object> one : result.values().entrySet()) {
                Object value = one.getValue();
                shown.append(one.getKey()).append('=')
                        .append(value instanceof byte[] bytes ? Arrays.toString(bytes) : value).append(',');
            }
            shown.append(result.diagnostics()).append(buffer.position());
            check(buffer.position() >= GUARD && buffer.position() <= end, "the position leaves the message");
        } catch (DecodeException e) {
            shown.append(e.code()).append(e.getMessage()).append(e.key()).append(e.bitOffset()).append(e.location())
                    .append(e.diagnostics());
            check(buffer.position() == GUARD, "a failure moves the position");
            check(e.getMessage().chars().noneMatch(Character::isISOControl), "control character in a message");
            check(e.bitOffset().orElse(0) <= (long) message.length * Byte.SIZE, "the offset leaves the message");
        }
        check(buffer.limit() == end, "the limit changes");
        byte[] after = new byte[content.length];
        buffer.clear().get(after);
        check(Arrays.equals(content, after), "the content changes");
        return shown.toString();
    }
}
