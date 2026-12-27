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
package io.github.fsoaidev.wsgdcodec.internal.model;

import java.util.Optional;
import java.util.OptionalLong;

/**
 * How to find the content of a message, from the settings of the protocol file.
 *
 * @param headerType name of the type of the header
 * @param identifier field of the header that identifies the message
 * @param totalLength length of the message in bytes, if stated
 * @param headerLength length of the header in bytes, if stated
 * @param trailerLength length of the trailer in bytes, if stated
 * @param fromSide type of a message sent by the side "from", or of any message
 * @param toSide type of a message sent by the side "to", or of any message
 * @param needsDirection true if the two sides have their own type
 * @param globalType name of the structure that holds the global data, if any
 */
public record MessageLayout(
        String headerType,
        Expression.Reference identifier,
        Optional<Expression> totalLength,
        OptionalLong headerLength,
        OptionalLong trailerLength,
        MainType fromSide,
        MainType toSide,
        boolean needsDirection,
        Optional<String> globalType) {

    /**
     * Type applied from the first byte of the message.
     *
     * @param name name of the type
     * @param argument value given to a switch
     */
    public record MainType(String name, Optional<Expression> argument) {
    }
}
