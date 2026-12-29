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

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.failure.SafeText;

/**
 * Creates the failures of the checks.
 */
final class Problems {

    /** Not used: this class has only static methods. */
    private Problems() {
    }

    /**
     * A definition breaks a rule of the language.
     *
     * @param text explanation, where names went through {@link #quoted}
     * @param location place of the fault
     * @return the failure, to be thrown
     */
    static CodecFailure invalid(String text, SourceLocation location) {
        return because(ErrorCode.INVALID_DEFINITION, text, location);
    }

    /**
     * A name is used but not defined.
     *
     * @param what kind of the name
     * @param name the name
     * @param location place of its use
     * @return the failure, to be thrown
     */
    static CodecFailure undefined(String what, String name, SourceLocation location) {
        return because(ErrorCode.UNDEFINED_NAME, what + " " + quoted(name) + " is not defined", location);
    }

    /**
     * A name is defined, but never before the place that uses it (FR-DSC-004).
     *
     * @param name the name
     * @param location place of the use
     * @return the failure, to be thrown
     */
    static CodecFailure unreachable(String name, SourceLocation location) {
        return because(ErrorCode.UNDEFINED_NAME,
                "nothing defines the field " + quoted(name) + " before this place", location);
    }

    /**
     * A name is defined twice.
     *
     * @param what kind of the name
     * @param name the name
     * @param location place of the second definition
     * @return the failure, to be thrown
     */
    static CodecFailure duplicate(String what, String name, SourceLocation location) {
        return because(ErrorCode.DUPLICATE_NAME, what + " " + quoted(name) + " is already defined", location);
    }

    /**
     * Any located failure.
     *
     * @param code its code
     * @param text explanation, where names went through {@link #quoted}
     * @param location place of the fault
     * @return the failure, to be thrown
     */
    static CodecFailure because(ErrorCode code, String text, SourceLocation location) {
        return CodecFailure.because(code, text).location(location).build();
    }

    /**
     * Shows a name in a text.
     *
     * @param name the name
     * @return its safe form, between quotes
     */
    static String quoted(String name) {
        return "'" + SafeText.of(name) + "'";
    }
}
