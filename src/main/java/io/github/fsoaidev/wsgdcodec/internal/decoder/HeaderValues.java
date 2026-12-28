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
package io.github.fsoaidev.wsgdcodec.internal.decoder;

import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.util.ArrayList;
import java.util.List;

/**
 * Values of the header of one message, as the settings of the protocol file see them. Used by one thread.
 */
final class HeaderValues implements ValueObserver {

    /** Values, in the order of the message. */
    private final List<Value> values = new ArrayList<>();

    /** Counts the searches. */
    private final LimitGuard limits;

    /**
     * Creates an empty header.
     *
     * @param limits counts the searches
     */
    HeaderValues(LimitGuard limits) {
        this.limits = limits;
    }

    /**
     * Value of one field.
     *
     * @param key its key
     * @param content the value, as {@link ValueObserver} gives it
     * @param bitOffset offset of its first bit
     */
    record Value(String key, Object content, long bitOffset) {
    }

    /**
     * Keeps a value.
     *
     * @param key key of the field
     * @param value the value
     * @param bitOffset offset of its first bit
     */
    @Override
    public void accept(String key, Object value, long bitOffset) {
        values.add(new Value(key, value, bitOffset));
    }

    /**
     * Finds a field by its full name, or by the end of it. The last one that matches wins (F-45).
     *
     * @param reference the name
     * @return its value
     */
    Value find(Expression.Reference reference) {
        // An expression can hold any number of names.
        limits.countSteps(values.size());
        String name = nameOf(reference);
        for (Value value : values.reversed()) {
            // The number that makes a key unique is not a part of the name.
            String key = value.key().replaceAll("#\\d+", "");
            if (key.equals(name) || key.endsWith("." + name)) {
                if (value.content() instanceof byte[]) {
                    // Raw data has no value in an expression (F-10).
                    break;
                }
                return value;
            }
        }
        throw unsupported(reference);
    }

    /**
     * Creates the failure of a value that cannot be used here.
     *
     * @param expression the value
     * @return the failure, to be thrown
     */
    static CodecFailure unsupported(Expression expression) {
        return ContentDecoder.because("a value that is neither a simple field of the header nor a plain one")
                .location(expression.location()).build();
    }

    /**
     * Writes a name as the keys do.
     *
     * @param reference the name
     * @return the text
     */
    private static String nameOf(Expression.Reference reference) {
        StringBuilder name = new StringBuilder();
        for (Expression.Segment segment : reference.segments()) {
            if (!name.isEmpty()) {
                name.append('.');
            }
            name.append(segment.name());
            for (Expression index : segment.indexes()) {
                if (!(index instanceof Expression.IntegerValue number)) {
                    throw unsupported(index);
                }
                name.append('[').append(number.value()).append(']');
            }
        }
        return name.toString();
    }
}
