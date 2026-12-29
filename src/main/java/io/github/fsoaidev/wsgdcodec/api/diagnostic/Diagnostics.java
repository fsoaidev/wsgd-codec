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

import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import java.util.List;

/**
 * Diagnostics of one operation.
 *
 * <p>At most {@link Limit#KEPT_DIAGNOSTICS} are kept. The counts include the others.
 *
 * <p>Created by the library only. A minor version may add components: do not call the constructor, and do not use a
 * record pattern.
 *
 * @param kept first diagnostics, in the order of emission; cannot be modified, never {@code null}
 * @param infoCount number of diagnostics of level {@link DiagnosticLevel#INFO}, kept or not
 * @param warningCount number of diagnostics of level {@link DiagnosticLevel#WARNING}, kept or not
 */
public record Diagnostics(List<Diagnostic> kept, long infoCount, long warningCount) {

    /**
     * Copies the list and checks the counts.
     *
     * @throws NullPointerException if the list or one of its elements is {@code null}
     * @throws IllegalArgumentException if a count is lower than the number of diagnostics kept at its level
     */
    public Diagnostics {
        kept = List.copyOf(kept);
        long keptInfos = kept.stream().filter(one -> one.level() == DiagnosticLevel.INFO).count();
        if (infoCount < keptInfos || warningCount < kept.size() - keptInfos) {
            throw new IllegalArgumentException("the counts are lower than the number of diagnostics kept");
        }
    }

    /**
     * Tells whether at least one warning was emitted, kept or not.
     *
     * @return true if there was a warning
     */
    public boolean hasWarnings() {
        return warningCount > 0;
    }
}
