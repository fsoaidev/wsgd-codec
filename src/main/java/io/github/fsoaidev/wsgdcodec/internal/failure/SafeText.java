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
package io.github.fsoaidev.wsgdcodec.internal.failure;

/**
 * Makes names from the input safe to show in a text (QR-SEC-008).
 */
public final class SafeText {

    /** Longest result. */
    public static final int MAXIMUM_LENGTH = 200;

    /** Ends a name that was cut. */
    private static final String CUT_MARK = "...";

    /** Not used: this class has only static methods. */
    private SafeText() {
    }

    /**
     * Gives a form of a name that stays on one line and shows every character.
     *
     * <p>Control characters, line separators, invisible formatting characters, lone surrogates and the
     * backslash are escaped. A result of more than {@link #MAXIMUM_LENGTH} characters is cut, and then ends
     * with three dots. An escape is never cut in the middle.
     *
     * @param name name taken from the input
     * @return the safe form, of at most {@link #MAXIMUM_LENGTH} characters
     */
    public static String of(String name) {
        StringBuilder safe = new StringBuilder();
        int lengthIfCut = 0;
        int index = 0;
        while (index < name.length()) {
            int character = name.codePointAt(index);
            index += Character.charCount(character);
            safe.append(isUnsafe(character) ? escape(character) : Character.toString(character));
            if (safe.length() > MAXIMUM_LENGTH) {
                safe.setLength(lengthIfCut);
                return safe.append(CUT_MARK).toString();
            }
            if (safe.length() <= MAXIMUM_LENGTH - CUT_MARK.length()) {
                lengthIfCut = safe.length();
            }
        }
        return safe.toString();
    }

    /**
     * Tells whether a character must be escaped.
     *
     * @param character code point
     * @return true for a character that could change the layout of a text, or be mistaken for an escape
     */
    private static boolean isUnsafe(int character) {
        return character == '\\' || switch (Character.getType(character)) {
            case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                    Character.SURROGATE -> true;
            default -> false;
        };
    }

    /**
     * Writes a character as an escape.
     *
     * @param character code point
     * @return a double backslash, or the number of the character in hexadecimal
     */
    private static String escape(int character) {
        return character == '\\' ? "\\\\" : String.format("\\u{%X}", character);
    }
}
