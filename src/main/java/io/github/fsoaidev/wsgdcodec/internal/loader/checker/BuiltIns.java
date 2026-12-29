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
package io.github.fsoaidev.wsgdcodec.internal.loader.checker;

import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import java.util.Set;

/**
 * Names that the language defines itself, besides the basic types.
 */
final class BuiltIns {

    /** Functions (F-48 to F-52, F-58). */
    static final Set<String> FUNCTIONS = Set.of(
            "print", "to_string", "to_numeric", "to_float", "to_integer", "getenv",
            "date.get_string_from_days", "date.get_string_from_seconds",
            "string.length", "string.find", "string.substr", "string.erase", "string.insert", "string.replace",
            "string.replace_all",
            "frame_append_data", "frame_append_hexa_data");

    /** Decoders (F-55, F-56). */
    static final Set<String> DECODERS = Set.of(
            "decoder_base64", "decoder_utf8", "decoder_utf16be", "decoder_utf16le", "decoder_aes");

    /** Decoder that the library refuses to run (EXC-06). */
    static final String REFUSED_DECODER = "decoder_aes";

    /** Value that means no decoder, or no message. */
    static final String NOTHING = "nil";

    /** Constants that depend on the machine (F-42). */
    static final Set<String> MACHINE_CONSTANTS = Set.of("system::os", "system::bits", "system::osbits");

    /** Start of the names of the Wireshark folders (F-43). */
    static final String FOLDER_PREFIX = "shark::";

    /** Constant returned by a search without result (F-50). */
    static final String NOT_FOUND = "string::npos";

    /** First part of the name of global data (W-17). */
    static final String GLOBAL = "global";

    /** Data that only Wireshark has, or that belongs to another message (F-47, F-64). */
    static final Set<String> UNSUPPORTED_VALUES = Set.of("pinfo", "this_msg", NOTHING);

    /** Values that depend on the place where they are used (F-15, F-58). */
    static final Set<String> LOCAL_VALUES = Set.of("this", "internal_frame");

    /** Names that the documentation forbids for a field, apart from the types (AMB-25). */
    private static final Set<String> KEYWORDS = Set.of(
            "this", GLOBAL, "pinfo", "void", "any", "enum", "bitfield", "alias", "break", "call", "case", "const",
            "continue", "default", "do", "else", "function", "hide", "if", "loop_size_bits", "loop_size_bytes",
            "return", "set", "switch_expr", "var", "while");

    /** Types that only a parameter can have (F-46, F-57). */
    static final Set<String> PARAMETER_TYPES = Set.of("any", "frame");

    /** Type of a function that returns nothing. */
    static final String NO_TYPE = "void";

    /** Not used: this class has only constants. */
    private BuiltIns() {
    }

    /**
     * Tells whether the documentation forbids a name for a field.
     *
     * @param name the name
     * @return true for a keyword, and for a type of the language
     */
    static boolean isKeyword(String name) {
        return KEYWORDS.contains(name) || BasicType.of(name).isPresent() || name.matches("(enum|bitfield)\\d+");
    }

    /**
     * Tells whether a constant is built in.
     *
     * @param name full name
     * @return true if a description cannot define it
     */
    static boolean isConstant(String name) {
        return MACHINE_CONSTANTS.contains(name) || name.equals(NOT_FOUND) || name.startsWith(FOLDER_PREFIX);
    }
}
