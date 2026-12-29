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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Consumer;

/**
 * Emits the diagnostics of the loading.
 */
final class Remarks {

    /** Receives the diagnostics. */
    private final Consumer<Diagnostic> diagnostics;

    /**
     * Creates an emitter.
     *
     * @param diagnostics receives the diagnostics
     */
    Remarks(Consumer<Diagnostic> diagnostics) {
        this.diagnostics = diagnostics;
    }

    /**
     * A construct has no effect (FR-DSC-005, FR-DSC-008).
     *
     * @param construct keyword of the construct
     * @param location its place
     */
    void ignored(String construct, SourceLocation location) {
        add(DiagnosticCode.IGNORED_CONSTRUCT, "'" + construct + "' has no effect in this library", location);
    }

    /**
     * A construct will stop the operations that reach it (FR-DSC-006).
     *
     * @param construct keyword of the construct
     * @param location its place
     */
    void unsupported(String construct, SourceLocation location) {
        add(DiagnosticCode.UNSUPPORTED_CONSTRUCT,
                "'" + construct + "' is not supported: an operation that reaches it will fail", location);
    }

    /**
     * A construct will stop the operations that reach it, until a later version handles it (FR-DSC-006).
     *
     * @param construct the construct
     * @param location its place
     */
    void notYet(String construct, SourceLocation location) {
        add(DiagnosticCode.UNSUPPORTED_CONSTRUCT,
                construct + " is not supported yet: an operation that reaches it will fail", location);
    }

    /**
     * Several fields give a length, so the content does not tell their values (FR-ENC-005).
     *
     * @param location place of the length
     */
    void lengthMayBeRequired(SourceLocation location) {
        add(DiagnosticCode.LENGTH_MAY_BE_REQUIRED,
                "several fields give the length: encoding can calculate one of them, and needs the others", location);
    }

    /**
     * A result depends on the machine (FR-CFG-004).
     *
     * @param construct keyword of the construct
     * @param location its place
     */
    void machineDependent(String construct, SourceLocation location) {
        add(DiagnosticCode.MACHINE_DEPENDENT, "'" + construct + "' depends on the machine", location);
    }

    /**
     * Reports a name that the documentation forbids (AMB-25).
     *
     * @param name name of a field, of a variable or of a parameter
     * @param location its place
     */
    void checkName(String name, SourceLocation location) {
        if (BuiltIns.isKeyword(name)) {
            add(DiagnosticCode.DISCOURAGED_NAME, "the documentation of WSGD forbids the name '" + name + "'", location);
        }
    }

    /**
     * Any located diagnostic.
     *
     * @param code its code
     * @param text explanation
     * @param location its place
     */
    void add(DiagnosticCode code, String text, SourceLocation location) {
        diagnostics.accept(new Diagnostic(
                code, text, Optional.of(location), Optional.empty(), OptionalLong.empty()));
    }
}
