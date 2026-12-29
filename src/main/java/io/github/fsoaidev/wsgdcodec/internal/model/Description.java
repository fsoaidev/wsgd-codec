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

import io.github.fsoaidev.wsgdcodec.api.ProtocolInfo;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Checked description. Threads can share it (QR-REL-002).
 *
 * @param protocol names stated by the protocol file
 * @param message how to find the content of a message
 * @param byteOrder byte order at the start of a message, if one is stated outside the types
 * @param types types defined by the description, by name
 * @param functions functions defined by the description, by name
 * @param constants constants defined by the description, by name
 * @param usedNames names of fields that the expressions use: the last part of each name, with the largest number of
 *     parts
 */
public record Description(
        ProtocolInfo protocol,
        MessageLayout message,
        Optional<ByteOrder> byteOrder,
        Map<String, TypeDefinition> types,
        Map<String, FunctionDefinition> functions,
        Map<String, ConstantDefinition> constants,
        Map<String, Integer> usedNames) {

    /** Copies the maps. */
    public Description {
        // Not Map.copyOf: its search time is not bounded when an attacker chooses names whose hash codes are
        // equal (CWE-407). A hash map stays fast, since it can sort such names.
        types = Collections.unmodifiableMap(new LinkedHashMap<>(types));
        functions = Collections.unmodifiableMap(new LinkedHashMap<>(functions));
        constants = Collections.unmodifiableMap(new LinkedHashMap<>(constants));
        usedNames = Collections.unmodifiableMap(new LinkedHashMap<>(usedNames));
    }
}
