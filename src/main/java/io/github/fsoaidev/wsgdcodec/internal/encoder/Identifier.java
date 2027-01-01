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

/**
 * Message identifier that the map gives with the key {@code @id} (ADR 0032).
 *
 * @param header its field in the header, from which a reader takes it
 * @param content the same field in the content that is written
 * @param value the value of the map
 * @param bits its bits in the header, if it is made of bits; otherwise 0
 * @param seen the value that a reader of the header gets, for the expressions
 */
record Identifier(FieldPlace.Field header, FieldPlace.Field content, Object value, long bits, Object seen) {

    /**
     * Gives the bits to write in the content.
     *
     * @return the bits, without any other above them
     */
    long contentBits() {
        int size = header.type().bits();
        long value = bits & -1L >>> Long.SIZE - size;
        // The order has no effect inside one byte. Otherwise the field fills whole bytes: see isSameAs.
        return header.order() == content.order() || header.place().unitBits() <= Byte.SIZE
                ? value : Long.reverseBytes(value) >>> Long.SIZE - size;
    }
}
