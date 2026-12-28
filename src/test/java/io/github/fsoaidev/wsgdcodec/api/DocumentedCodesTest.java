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

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Compares the codes and the limits with their documentation (FR-DIA-001, FR-DIA-003, QR-SEC-002).
 */
class DocumentedCodesTest {

    /** Documentation of the public API. */
    private static final Path API = Path.of("docs", "api", "public-api.md");

    /** Quality requirements, whose section 11 gives the default limits. */
    private static final Path QUALITY = Path.of("docs", "requirements", "quality-requirements.md");

    /** Row of the table of diagnostics: code, then level. */
    private static final Pattern DIAGNOSTIC_ROW = Pattern.compile("(?m)^\\| `([A-Z_]+)` \\| `(INFO|WARNING)` \\|");

    /** Row of the table of errors: code, then letters of the operations. */
    private static final Pattern ERROR_ROW = Pattern.compile("(?m)^\\| `([A-Z_]+)` \\| [LDE](?:, [LDE])* \\|");

    /** Row of the table of limits: the second column starts with a number, with an optional unit. */
    private static final Pattern LIMIT_ROW = Pattern.compile("(?m)^\\| [^|]+ \\| ([\\d,]+)( MiB)? \\|");

    /**
     * Every diagnostic code is documented, with its level.
     *
     * @throws IOException if the documentation cannot be read
     */
    @Test
    void diagnosticCodesMatchTheDocumentation() throws IOException {
        Map<String, String> documented = new LinkedHashMap<>();
        rows(DIAGNOSTIC_ROW, API).forEach(row -> documented.put(row.group(1), row.group(2)));
        Map<String, String> actual = new LinkedHashMap<>();
        for (DiagnosticCode code : DiagnosticCode.values()) {
            actual.put(code.name(), code.level().name());
        }
        assertEquals(documented, actual);
    }

    /**
     * Every error code is documented.
     *
     * @throws IOException if the documentation cannot be read
     */
    @Test
    void errorCodesMatchTheDocumentation() throws IOException {
        List<String> documented = rows(ERROR_ROW, API).stream().map(row -> row.group(1)).toList();
        assertEquals(documented, Arrays.stream(ErrorCode.values()).map(Enum::name).toList());
    }

    /**
     * The default limits are those of the requirement, in the same order.
     *
     * @throws IOException if the documentation cannot be read
     */
    @Test
    void defaultLimitsMatchTheRequirement() throws IOException {
        List<Long> documented = rows(LIMIT_ROW, QUALITY).stream()
                .map(row -> Long.parseLong(row.group(1).replace(",", "")) * (row.group(2) == null ? 1 : 1024 * 1024))
                .toList();
        assertEquals(documented, Arrays.stream(Limit.values()).map(Limit::defaultValue).toList());
    }

    /**
     * Finds the rows of a table.
     *
     * @param row pattern of a row
     * @param file file to read
     * @return the rows, in order
     * @throws IOException if the file cannot be read
     */
    private static List<MatchResult> rows(Pattern row, Path file) throws IOException {
        return row.matcher(Files.readString(file)).results().toList();
    }
}
