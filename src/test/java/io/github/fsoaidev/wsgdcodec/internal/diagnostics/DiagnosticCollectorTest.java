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
package io.github.fsoaidev.wsgdcodec.internal.diagnostics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostics;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link DiagnosticCollector} (FR-DIA-002, QR-SEC-010).
 */
class DiagnosticCollectorTest {

    /** The first diagnostics are kept in order, and all are counted by level. */
    @Test
    void keepsTheFirstAndCountsAll() {
        DiagnosticCollector collector = new DiagnosticCollector(1_000);
        for (int index = 0; index < 5_000; index++) {
            collector.add(diagnostic(index));
        }
        Diagnostics all = collector.snapshot();
        assertEquals(1_000, all.kept().size());
        assertEquals(diagnostic(0), all.kept().getFirst());
        assertEquals(diagnostic(999), all.kept().getLast());
        assertEquals(1_250, all.infoCount());
        assertEquals(3_750, all.warningCount());
    }

    /** A snapshot does not change afterwards. */
    @Test
    void givesIndependentSnapshots() {
        DiagnosticCollector collector = new DiagnosticCollector(10);
        Diagnostics before = collector.snapshot();
        collector.add(diagnostic(1));
        assertEquals(new Diagnostics(List.of(), 0, 0), before);
        assertEquals(new Diagnostics(List.of(diagnostic(1)), 0, 1), collector.snapshot());
    }

    /**
     * Creates a diagnostic. One in four has the level INFO.
     *
     * @param index number shown in the text
     * @return the diagnostic
     */
    private static Diagnostic diagnostic(int index) {
        DiagnosticCode code = index % 4 == 0 ? DiagnosticCode.IGNORED_CONSTRUCT : DiagnosticCode.MALFORMED_TEXT;
        return new Diagnostic(code, "n" + index, Optional.empty(), Optional.empty(), OptionalLong.empty());
    }
}
