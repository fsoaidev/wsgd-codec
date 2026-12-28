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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticLevel;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostics;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the first diagnostics of one operation, and counts all of them (QR-SEC-010). Used by one thread.
 */
public final class DiagnosticCollector {

    /** Highest number of diagnostics to keep. */
    private final long maximumKept;

    /** Diagnostics kept, in the order of emission. */
    private final List<Diagnostic> kept = new ArrayList<>();

    /** Number of diagnostics of level INFO. */
    private long infoCount;

    /** Number of diagnostics of level WARNING. */
    private long warningCount;

    /**
     * Creates an empty collector.
     *
     * @param maximumKept highest number of diagnostics to keep
     */
    public DiagnosticCollector(long maximumKept) {
        this.maximumKept = maximumKept;
    }

    /**
     * Adds a diagnostic. Beyond the maximum, it is only counted.
     *
     * @param diagnostic the diagnostic
     */
    public void add(Diagnostic diagnostic) {
        if (diagnostic.level() == DiagnosticLevel.INFO) {
            infoCount++;
        } else {
            warningCount++;
        }
        if (kept.size() < maximumKept) {
            kept.add(diagnostic);
        }
    }

    /**
     * Gives the diagnostics added so far.
     *
     * @return a copy, which later additions do not change
     */
    public Diagnostics snapshot() {
        return new Diagnostics(kept, infoCount, warningCount);
    }
}
