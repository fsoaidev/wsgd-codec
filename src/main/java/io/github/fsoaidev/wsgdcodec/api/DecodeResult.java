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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostics;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.SequencedMap;

/**
 * Result of decoding.
 *
 * <p>A key that is absent stands for a field that is not in the message. A key that is present with the value
 * {@code null} stands for a field that holds its no-statement value.
 *
 * <table>
 * <caption>Java types of the values</caption>
 * <tr><th>Type in the description</th><th>Type in the map</th></tr>
 * <tr><td>Integer and {@code char}, also with a quantum and an offset that are integers</td><td>{@link Long}</td></tr>
 * <tr><td>Float, and integer with another quantum or offset</td><td>{@link Double}</td></tr>
 * <tr><td>{@code bool}</td><td>{@link Boolean}</td></tr>
 * <tr><td>{@code string}, {@code string_nl}</td><td>{@link String}</td></tr>
 * <tr><td>Enum</td><td>{@link String}, the name of the member; {@link Long} if no member has the value</td></tr>
 * <tr><td>{@code raw}</td><td>{@code byte[]}</td></tr>
 * </table>
 *
 * <p>A key is the path of a field from the main type:
 *
 * <ul>
 * <li>{@code header.kind}: a field in a structure;
 * <li>{@code row[0][2]}: an element of an array, from 0;
 * <li>{@code point#2.x}: the second field named {@code point} at the same place;
 * <li>{@code x}: a field in a structure without a name, which adds nothing to the path.
 * </ul>
 *
 * <p>The keys that start with {@code @} are reserved for the library. The only one is {@code @id}, the message
 * identifier. It comes first, if a single field of the header chooses the content of the message, and holds the value
 * of this field, which also has its own key.
 *
 * <p>Created by the library only. A minor version may add components: do not call the constructor, and do not use a
 * record pattern.
 *
 * @param values values by key, in the order of the message; the map cannot be modified, never {@code null}
 * @param diagnostics diagnostics emitted while decoding, never {@code null}
 */
public record DecodeResult(SequencedMap<String, Object> values, Diagnostics diagnostics) {

    /**
     * Copies the map. The arrays of bytes that it holds are not copied.
     *
     * @throws NullPointerException if an argument is {@code null}
     */
    public DecodeResult {
        values = new LinkedHashMap<>(values);
        Objects.requireNonNull(diagnostics, "diagnostics");
    }

    /**
     * Values by key, in the order of the message.
     *
     * @return the map, which cannot be modified, never {@code null}
     */
    @Override
    public SequencedMap<String, Object> values() {
        return Collections.unmodifiableSequencedMap(values);
    }

    /**
     * Gives the number of values and the diagnostics. The values are left out, since this text often goes to a log. To
     * show them, ask for {@link #values()}.
     *
     * @return the text, without any content of the message, never {@code null}
     */
    @Override
    public String toString() {
        return "DecodeResult[values=" + values.size() + ", diagnostics=" + diagnostics + "]";
    }
}
