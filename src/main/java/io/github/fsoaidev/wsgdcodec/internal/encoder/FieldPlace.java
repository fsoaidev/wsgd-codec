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

import io.github.fsoaidev.wsgdcodec.internal.evaluator.PlainValues;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.ResolvedType;
import java.nio.ByteOrder;
import java.util.Optional;

/**
 * Place of a value in a message, known without its content.
 *
 * <p>A text without a fixed size moves what follows. So the place is a list of texts to go through, then a number of
 * bits.
 *
 * <p>A condition or a loop moves what follows too, by a number of bits that only a message tells. It is in the same
 * list, with its place in the description. So two equal places are the same one in any message, even if nobody can
 * tell where: the same statements, from the first byte, lead to both.
 *
 * @param texts what precedes the last of these texts, conditions and loops, and itself: the bits before each
 *     one, then its mark
 * @param unitStart number of bits between the last of them and the value, or the bitfield that holds it
 * @param unitBits size of this bitfield, or of the value itself; 0 for a text or raw data
 * @param shift number of bits of this bitfield that are lower than the value
 */
record FieldPlace(String texts, long unitStart, int unitBits, int shift) {

    /** Mark of a condition, or of a loop. */
    static final char CONDITION = '?';

    /**
     * Tells whether the place depends on a condition or on a loop.
     *
     * @return true if only a message tells where it is
     */
    boolean isConditional() {
        return texts.indexOf(CONDITION) >= 0;
    }

    /**
     * Tells whether this place comes after another one.
     *
     * @param other the other place
     * @return true if it is certain
     */
    boolean isAfter(FieldPlace other) {
        return texts.length() > other.texts.length()
                || texts.equals(other.texts) && unitStart > other.unitStart;
    }

    /**
     * Value found at a place.
     *
     * @param key its key
     * @param type its type
     * @param order order of its bytes, or of those of its bitfield
     * @param place its place
     */
    record Field(String key, ResolvedType type, ByteOrder order, FieldPlace place) {

        /**
         * Tells whether another value takes the same bits, so that one can be written and the other one read. With two
         * orders, this is true of a value that fills whole bytes, but not of a part of a bitfield.
         *
         * @param other the other value
         * @return true if it does
         */
        boolean isSameAs(Field other) {
            boolean isOrderKnown = order == other.order || place.unitBits() <= Byte.SIZE
                    || place.unitBits() % Byte.SIZE == 0 && type.bits() == place.unitBits();
            return place.equals(other.place) && isOrderKnown && type.isMadeOfBits() == other.type.isMadeOfBits()
                    && (type.isMadeOfBits() ? type.bits() == other.type.bits()
                    : type.name().equals(other.type.name()) && size().equals(other.size()));
        }

        /**
         * Size of a text.
         *
         * @return the size, or empty if it is not fixed
         */
        private Optional<Long> size() {
            return type.argument().map(PlainValues::size);
        }
    }
}
