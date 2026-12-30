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

import io.github.fsoaidev.wsgdcodec.internal.bits.BitReader;
import io.github.fsoaidev.wsgdcodec.internal.converter.Converted;
import io.github.fsoaidev.wsgdcodec.internal.converter.TextConverter;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import java.nio.ByteOrder;
import java.util.List;

/**
 * Reads the values that are not members of a bitfield (FR-DEC-002).
 *
 * @param description what the messages of the description share
 * @param reader reads the message
 */
public record ValueReader(PreparedDescription description, BitReader reader) {

    /**
     * Reads a value.
     *
     * @param type its type
     * @param order order of its bytes
     * @return the value
     */
    public FieldValue read(ResolvedType type, ByteOrder order) {
        if (type.isMadeOfBits()) {
            return description.value(type, reader.read(type.bits(), order));
        }
        BasicType.Kind kind = type.basic().orElseThrow().kind();
        if (kind == BasicType.Kind.TEXT) {
            return description.text(type, text(type));
        }
        Converted value =
                new Converted(reader.readBytes(PlainValues.size(type.argument().orElseThrow())), List.of());
        return new FieldValue(value, value.value());
    }

    /**
     * Reads a text (F-07 to F-09).
     *
     * @param type its type
     * @return the text
     */
    private Converted text(ResolvedType type) {
        boolean endsAtLine = type.endsAtLine();
        if (type.argument().isPresent()) {
            return description.texts().fixedSizeText(
                    reader.readTextBytes(PlainValues.size(type.argument().get())), endsAtLine);
        }
        byte[] bytes = reader.readTextBytes(reader.countBytesBefore(0, endsAtLine ? '\n' : 0));
        if (reader.remaining() < Byte.SIZE) {
            return description.texts().unterminatedText(bytes);
        }
        boolean endsWithLine = !reader.skip(Byte.SIZE);
        return description.texts().text(endsWithLine ? TextConverter.withoutCarriageReturn(bytes) : bytes);
    }
}
