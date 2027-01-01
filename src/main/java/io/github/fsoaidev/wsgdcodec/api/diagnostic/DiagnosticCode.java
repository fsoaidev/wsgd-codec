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
package io.github.fsoaidev.wsgdcodec.api.diagnostic;

/**
 * Stable codes of the diagnostics. Programs should test the code, never the text.
 *
 * <p>A minor version may add constants: a {@code switch} on them needs a {@code default} branch.
 */
public enum DiagnosticCode {

    /** A construct has no effect in the library. */
    IGNORED_CONSTRUCT(DiagnosticLevel.INFO),

    /** Bits that are not 0 were skipped; encoding would write 0. */
    DISCARDED_BITS(DiagnosticLevel.INFO),

    /** An {@code error} or {@code fatal} command was reached. */
    REPORTED_BY_DESCRIPTION(DiagnosticLevel.WARNING),

    /** A construct will stop any operation that reaches it. */
    UNSUPPORTED_CONSTRUCT(DiagnosticLevel.WARNING),

    /** A length may have to be given when encoding. */
    LENGTH_MAY_BE_REQUIRED(DiagnosticLevel.WARNING),

    /** Several raw values can give the same value, so encoding may refuse it. */
    TRANSFORMATION_NOT_INVERTIBLE(DiagnosticLevel.WARNING),

    /** A field of several bytes can be read before any byte order is stated: little endian is assumed. */
    BYTE_ORDER_NOT_STATED(DiagnosticLevel.WARNING),

    /** A specification, or a case that follows {@code default}, has no effect here. */
    IGNORED_SPECIFICATION(DiagnosticLevel.WARNING),

    /** The documentation of WSGD forbids this name, or this repetition of a name. */
    DISCOURAGED_NAME(DiagnosticLevel.WARNING),

    /** The result depends on the machine. */
    MACHINE_DEPENDENT(DiagnosticLevel.WARNING),

    /** A description file, or a text of a message, does not match its charset. */
    MALFORMED_TEXT(DiagnosticLevel.WARNING),

    /** The message ends before the end mark of a text. */
    UNTERMINATED_TEXT(DiagnosticLevel.WARNING),

    /** A decoded value is outside its ranges. */
    VALUE_OUT_OF_RANGE(DiagnosticLevel.WARNING),

    /** A number is not a member of its enum. */
    UNKNOWN_ENUM_VALUE(DiagnosticLevel.WARNING),

    /** A boolean is neither 0 nor 1. */
    UNUSUAL_BOOLEAN(DiagnosticLevel.WARNING),

    /** No case of a switch matches, and there is no default. */
    NO_MATCHING_CASE(DiagnosticLevel.WARNING),

    /** Bytes remain at the end of the message. */
    REMAINING_BYTES(DiagnosticLevel.WARNING),

    /** The last iteration of a loop went past the size of this loop, or this size is negative: the loop is skipped. */
    LOOP_SIZE_EXCEEDED(DiagnosticLevel.WARNING),

    /** A size is negative or is not an integer: the field is skipped. */
    INVALID_SIZE(DiagnosticLevel.WARNING),

    /** The header does not have the stated length. */
    HEADER_LENGTH_MISMATCH(DiagnosticLevel.WARNING),

    /** A length in the map was wrong and was computed. */
    LENGTH_REPLACED(DiagnosticLevel.WARNING),

    /** A key matches no field of the message. */
    UNUSED_KEY(DiagnosticLevel.WARNING),

    /** The 0 written for a missing value breaks a rule. */
    INVALID_DEFAULT(DiagnosticLevel.WARNING);

    /** Level of every diagnostic with this code. */
    private final DiagnosticLevel level;

    /**
     * Creates a constant.
     *
     * @param level level of every diagnostic with this code
     */
    DiagnosticCode(DiagnosticLevel level) {
        this.level = level;
    }

    /**
     * Level of every diagnostic with this code.
     *
     * @return the level, never {@code null}
     */
    public DiagnosticLevel level() {
        return level;
    }
}
