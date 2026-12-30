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
package io.github.fsoaidev.wsgdcodec.internal.evaluator;

import java.nio.ByteOrder;

/**
 * Command of the header that changes the byte order, with its place. It applies from there on in the main type too,
 * which starts again from the first byte (ADR 0006).
 *
 * @param texts what precedes the place and has no fixed size, as {@link FieldHandler#texts()} gives it; empty in a
 *     message, where every size is known
 * @param position number of bits since then
 * @param order the new order
 */
public record OrderChange(String texts, long position, ByteOrder order) {

    /**
     * Tells whether another place comes after the command. The first reading of the header has met the same texts.
     *
     * @param otherTexts what precedes this place and has no fixed size
     * @param otherPosition number of bits since then
     * @return true if the command applies there
     */
    boolean isBefore(String otherTexts, long otherPosition) {
        return otherTexts.length() > texts.length() || otherTexts.equals(texts) && otherPosition >= position;
    }
}
