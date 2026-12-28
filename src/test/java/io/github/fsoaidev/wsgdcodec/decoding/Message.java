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
package io.github.fsoaidev.wsgdcodec.decoding;

import io.github.fsoaidev.wsgdcodec.api.DecodeResult;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostics;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Loads small original descriptions, and shows what a message holds (QR-LEG-001).
 */
final class Message {

    /** Name of the only file. */
    static final String FILE = "sample.wsgd";

    /** Settings and definitions that every description needs. */
    private static final String START = """
            MSG_HEADER_TYPE Header
            MSG_ID_FIELD_NAME kind
            MSG_MAIN_TYPE Body
            PROTO_TYPE_DEFINITIONS
            struct Header { uint8 kind; }
            """;

    /** Number of lines before the definitions under test. */
    static final int FIRST_LINES = 5;

    /** Not used: this class has only static methods. */
    private Message() {
    }

    /**
     * Loads a whole protocol file.
     *
     * @param text its text
     * @param options the options
     * @return the codec
     */
    static WsgdCodec load(String text, CodecOptions options) {
        return WsgdCodec.load(_ -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), FILE, options);
    }

    /**
     * Loads a description.
     *
     * @param definitions the definitions, with the main type {@code Body}
     * @return the codec
     */
    static WsgdCodec codec(String definitions) {
        return load(START + definitions, CodecOptions.defaults());
    }

    /**
     * Loads a description.
     *
     * @param definitions the definitions, with the main type {@code Body}
     * @param options the options
     * @return the codec
     */
    static WsgdCodec codec(String definitions, CodecOptions options) {
        return load(START + definitions, options);
    }

    /**
     * Loads a description whose main type is a structure.
     *
     * @param order byte order outside the types
     * @param content content of the main type
     * @return the codec
     */
    static WsgdCodec body(String order, String content) {
        return codec("byte_order " + order + "_endian;\nstruct Body { " + content + " }");
    }

    /**
     * Creates a buffer.
     *
     * @param hexadecimal its bytes, separated by spaces or not
     * @return the buffer
     */
    static ByteBuffer bytes(String hexadecimal) {
        return ByteBuffer.wrap(HexFormat.of().parseHex(hexadecimal.replace(" ", "")));
    }

    /**
     * Decodes a message, and shows its values.
     *
     * @param codec the codec
     * @param hexadecimal the message
     * @return the entries, as {@link #show(Map)} gives them
     */
    static String decode(WsgdCodec codec, String hexadecimal) {
        return show(codec.decode(bytes(hexadecimal)).values());
    }

    /**
     * Shows a map without losing the types of the values.
     *
     * @param values the map
     * @return the entries, in order
     */
    static String show(Map<String, Object> values) {
        StringJoiner text = new StringJoiner(", ");
        values.forEach((key, value) -> text.add(key + "=" + switch (value) {
            case null -> "null";
            case Long number -> number.toString();
            case Double number -> number + "d";
            case Boolean flag -> flag.toString();
            case String word -> "'" + word + "'";
            case byte[] raw -> "<" + HexFormat.of().formatHex(raw) + ">";
            default -> throw new AssertionError("unexpected type: " + value.getClass());
        }));
        return text.toString();
    }

    /**
     * Shows diagnostics.
     *
     * @param diagnostics the diagnostics
     * @return for each one its code, its key if it has one, and its offset
     */
    static String show(Diagnostics diagnostics) {
        StringJoiner text = new StringJoiner(", ");
        for (Diagnostic one : diagnostics.kept()) {
            text.add(one.code() + one.key().map(key -> " " + key).orElse("") + "@" + one.bitOffset().orElseThrow());
        }
        return text.toString();
    }

    /**
     * Shows a whole result.
     *
     * @param result the result
     * @return the values, then the diagnostics
     */
    static String show(DecodeResult result) {
        return show(result.values()) + " | " + show(result.diagnostics());
    }
}
