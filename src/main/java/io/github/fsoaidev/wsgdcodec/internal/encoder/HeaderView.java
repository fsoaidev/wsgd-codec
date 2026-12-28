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

import io.github.fsoaidev.wsgdcodec.internal.evaluator.PreparedDescription;

/**
 * Gives the values that a reader of the header alone gets, from the bits of the content. The same bits can have
 * another type, and another byte order, in the two.
 *
 * @param description what the messages of the description share
 */
record HeaderView(PreparedDescription description) {

    /**
     * Gives a value as the expressions of the protocol file see it.
     *
     * @param content field of the content
     * @param header field of the header, which takes the same bits
     * @param bits bits of the field of the content; those above its size have no effect
     * @return a {@code Long} or a {@code Double}
     */
    Number read(FieldPlace.Field content, FieldPlace.Field header, long bits) {
        return description.value(header.type(), convert(content, header, bits)).inExpressions();
    }

    /**
     * Turns the bits of one field into those of the other one, in either direction.
     *
     * @param content field of the content
     * @param header field of the header, which takes the same bits
     * @param bits the bits
     * @return the bits, without any other above them
     */
    static long convert(FieldPlace.Field content, FieldPlace.Field header, long bits) {
        int size = content.type().bits();
        long value = bits & -1L >>> Long.SIZE - size;
        // The order has no effect inside one byte. Otherwise the field fills whole bytes: see isSameAs.
        return content.order() == header.order() || content.place().unitBits() <= Byte.SIZE
                ? value : Long.reverseBytes(value) >>> Long.SIZE - size;
    }
}
