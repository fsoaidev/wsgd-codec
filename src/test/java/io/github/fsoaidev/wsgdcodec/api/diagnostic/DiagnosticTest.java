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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.ProtocolInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link Diagnostic}, {@link Diagnostics}, {@link SourceLocation} and {@link ProtocolInfo} (FR-DIA-001,
 * FR-DIA-002, FR-DSC-009).
 */
class DiagnosticTest {

    /** Diagnostic of level INFO. */
    private static final Diagnostic INFO = diagnostic(DiagnosticCode.IGNORED_CONSTRUCT);

    /** Diagnostic of level WARNING. */
    private static final Diagnostic WARNING = diagnostic(DiagnosticCode.MALFORMED_TEXT);

    /** The level comes from the code. */
    @Test
    void takesItsLevelFromItsCode() {
        assertEquals(DiagnosticLevel.INFO, INFO.level());
        assertEquals(DiagnosticLevel.WARNING, WARNING.level());
    }

    /** The one-line form shows the place, but neither the file nor the key, which are not escaped (QR-SEC-008). */
    @Test
    void hidesRawNamesInItsText() {
        Diagnostic located = new Diagnostic(DiagnosticCode.IGNORED_CONSTRUCT, "ignored",
                Optional.of(new SourceLocation("a\nb.fdesc", 12, 3)), Optional.of("x\ny"), OptionalLong.of(8));
        assertEquals("INFO IGNORED_CONSTRUCT at 12:3: ignored", located.toString());
        assertEquals("WARNING MALFORMED_TEXT: text", WARNING.toString());
    }

    /** Nothing in a diagnostic is {@code null}. */
    @Test
    void refusesNullInDiagnostics() {
        Optional<SourceLocation> place = Optional.empty();
        Optional<String> key = Optional.empty();
        OptionalLong offset = OptionalLong.empty();
        DiagnosticCode code = DiagnosticCode.UNUSED_KEY;
        assertThrows(NullPointerException.class, () -> new Diagnostic(null, "", place, key, offset));
        assertThrows(NullPointerException.class, () -> new Diagnostic(code, null, place, key, offset));
        assertThrows(NullPointerException.class, () -> new Diagnostic(code, "", null, key, offset));
        assertThrows(NullPointerException.class, () -> new Diagnostic(code, "", place, null, offset));
        assertThrows(NullPointerException.class, () -> new Diagnostic(code, "", place, key, null));
    }

    /** The list is copied, and cannot be changed. */
    @Test
    void protectsTheList() {
        List<Diagnostic> source = new ArrayList<>(List.of(INFO, WARNING));
        Diagnostics diagnostics = new Diagnostics(source, 1, 1);
        source.clear();
        assertEquals(List.of(INFO, WARNING), diagnostics.kept());
        List<Diagnostic> kept = diagnostics.kept();
        assertThrows(UnsupportedOperationException.class, () -> kept.add(INFO));
    }

    /** A warning counts even if it was not kept. */
    @Test
    void reportsWarningsThatWereNotKept() {
        assertFalse(new Diagnostics(List.of(INFO), 1, 0).hasWarnings());
        assertTrue(new Diagnostics(List.of(INFO), 1, 1).hasWarnings());
    }

    /** The counts cannot be lower than what is kept. */
    @Test
    void refusesImpossibleCounts() {
        List<Diagnostic> both = List.of(INFO, WARNING);
        assertThrows(IllegalArgumentException.class, () -> new Diagnostics(both, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new Diagnostics(both, 1, 0));
    }

    /** Lines and columns start at 1. */
    @Test
    void checksLocations() {
        assertEquals(1, new SourceLocation("a", 1, 1).line());
        assertThrows(IllegalArgumentException.class, () -> new SourceLocation("a", 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new SourceLocation("a", 1, 0));
        assertThrows(NullPointerException.class, () -> new SourceLocation(null, 1, 1));
    }

    /** Protocol names are kept as written, and are never {@code null}. */
    @Test
    void keepsProtocolNamesAsWritten() {
        ProtocolInfo info = new ProtocolInfo("Weather station", "", "wx");
        assertEquals("Weather station", info.name());
        assertEquals("", info.shortName());
        assertEquals("wx", info.abbreviation());
        assertThrows(NullPointerException.class, () -> new ProtocolInfo(null, "", ""));
        assertThrows(NullPointerException.class, () -> new ProtocolInfo("", null, ""));
        assertThrows(NullPointerException.class, () -> new ProtocolInfo("", "", null));
    }

    /**
     * Creates a diagnostic that has only a code and a text.
     *
     * @param code the code
     * @return the diagnostic
     */
    private static Diagnostic diagnostic(DiagnosticCode code) {
        return new Diagnostic(code, "text", Optional.empty(), Optional.empty(), OptionalLong.empty());
    }

    /** The name of a file cannot forge a line of a log (QR-SEC-008). It stays exact for programs. */
    @Test
    void escapesTheFileInTexts() {
        assertEquals("main.wsgd:4:2", new SourceLocation("main.wsgd", 4, 2).toString());
        SourceLocation forged = new SourceLocation("a\nERROR \\ \u2028\u202E\uD800.fdesc", 1, 1);
        assertEquals("a\\u{A}ERROR \\\\ \\u{2028}\\u{202E}\\u{D800}.fdesc:1:1", forged.toString());
        assertEquals("a\nERROR \\ \u2028\u202E\uD800.fdesc", forged.file());
    }
}
