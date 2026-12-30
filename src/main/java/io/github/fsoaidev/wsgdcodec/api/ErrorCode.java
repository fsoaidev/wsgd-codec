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
package io.github.fsoaidev.wsgdcodec.api;

/**
 * Stable codes of the errors. Programs should test the code, never the text.
 *
 * <p>A minor version may add constants: a {@code switch} on them needs a {@code default} branch.
 */
public enum ErrorCode {

    /** A file is missing or cannot be read. Used when loading. */
    SOURCE_UNREADABLE,

    /** The text breaks the grammar. Used when loading. */
    SYNTAX_ERROR,

    /** A name is used but not defined. Used when loading. */
    UNDEFINED_NAME,

    /** A type, constant or function is defined twice. Used when loading. */
    DUPLICATE_NAME,

    /**
     * A definition breaks a rule, such as a zero quantum, or a mandatory keyword is missing. Used when
     * loading.
     */
    INVALID_DEFINITION,

    /** {@code ns} is not allowed on the type, or does not fit it. Used when loading. */
    INVALID_NO_STATEMENT,

    /** A file includes itself. Used when loading. */
    INCLUDE_CYCLE,

    /** An include leads out of the root folder. Used when loading. */
    INCLUDE_REFUSED,

    /** A limit was reached; see {@code WsgdException.limit()}. Used when loading, decoding or encoding. */
    LIMIT_EXCEEDED,

    /** A construct that is excluded, or not handled yet, was reached. Used when decoding or encoding. */
    UNSUPPORTED_CONSTRUCT,

    /** Little endian on several bytes that are not whole. Used when loading, decoding or encoding. */
    UNSUPPORTED_BYTE_ORDER,

    /** The description needs a direction. Used when decoding or encoding. */
    DIRECTION_REQUIRED,

    /** {@code getenv} asked for a name that is not allowed. Used when decoding or encoding. */
    ENVIRONMENT_REFUSED,

    /** An expression has no result, such as a division by zero. Used when loading, decoding or encoding. */
    EVALUATION_FAILED,

    /** An integer result exceeds 64 bits. Used when loading, decoding or encoding. */
    ARITHMETIC_OVERFLOW,

    /** A printf conversion is not supported. Used when loading, decoding or encoding. */
    INVALID_FORMAT,

    /** A command moves out of the message. Used when decoding or encoding. */
    POSITION_OUT_OF_MESSAGE,

    /** {@code [+]} has no element. Used when decoding or encoding. */
    EMPTY_ARRAY,

    /** The message ends inside a field. Used when decoding. */
    TRUNCATED_MESSAGE,

    /** The total length is impossible, or goes past the limit. Used when decoding. */
    INVALID_MESSAGE_LENGTH,

    /** A key is {@code null}, or is not a {@code String}. Used when encoding. */
    INVALID_KEY,

    /** The Java type does not suit the field. Used when encoding. */
    WRONG_VALUE_TYPE,

    /** The name is not a member of the enum. Used when encoding. */
    UNKNOWN_ENUM_MEMBER,

    /** The field cannot hold the value, or a reader would get another one. Used when encoding. */
    VALUE_DOES_NOT_FIT,

    /** The value, once rounded for the field, is outside its ranges. Used when encoding. */
    VALUE_OUT_OF_RANGE,

    /**
     * The key {@code @id} is missing or {@code null}, or the message would not carry its value. Used when encoding.
     */
    IDENTIFIER_REQUIRED,

    /** No case of the main type suits the key {@code @id}, and there is no default. Used when encoding. */
    NO_MATCHING_CASE,

    /** Several lengths are possible, or none can be deduced, and the map gives none. Used when encoding. */
    LENGTH_REQUIRED,

    /** The length does not match the content, or no length matches it. Used when encoding. */
    LENGTH_INCONSISTENT,

    /** A computed length changes a condition already used. Used when encoding. */
    BRANCH_CHANGED_BY_LENGTH,

    /** Two values are written to the same bits. Used when encoding. */
    CONFLICTING_WRITE,

    /** A decoder, internal frame or reading function was reached. Used when encoding. */
    NOT_ENCODABLE,

    /** The message does not fit in the buffer. Used when encoding. */
    BUFFER_TOO_SMALL
}
