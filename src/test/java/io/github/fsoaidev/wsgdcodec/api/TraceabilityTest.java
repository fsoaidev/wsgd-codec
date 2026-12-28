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
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Compares the requirements that the tests cite with the traceability matrix.
 */
class TraceabilityTest {

    /** Identifier of a requirement. */
    private static final Pattern REQUIREMENT = Pattern.compile("\\b(?:FR|QR)-[A-Z]{3}-\\d{3}\\b");

    /** Row of the matrix: identifier, then the other cells. */
    private static final Pattern ROW = Pattern.compile("(?m)^\\| ((?:FR|QR)-[A-Z]{3}-\\d{3}) \\|(.*)$");

    /** Name of a test class in a cell. */
    private static final Pattern CLASS = Pattern.compile("`(\\w+(?:Test|Fuzz))`");

    /**
     * The tests cite only requirements that exist, and the matrix lists the tests that cite each one.
     *
     * @throws IOException if a file cannot be read
     */
    @Test
    void matrixListsTheTestsOfEachRequirement() throws IOException {
        String matrix = Files.readString(Path.of("docs", "requirements", "traceability-matrix.md"));
        int section = matrix.indexOf("## 11.");
        Set<String> known = ROW.matcher(matrix.substring(0, section)).results()
                .map(row -> row.group(1)).collect(Collectors.toSet());
        Map<String, Set<String>> listed = new TreeMap<>();
        for (MatchResult row : ROW.matcher(matrix.substring(section)).results().toList()) {
            listed.put(row.group(1), CLASS.matcher(row.group(2)).results()
                    .map(one -> one.group(1)).collect(Collectors.toCollection(TreeSet::new)));
        }
        Map<String, Set<String>> cited = citations();
        assertFalse(cited.isEmpty());
        // Rows without a test class are verified by the build.
        listed.values().removeIf(Set::isEmpty);
        assertEquals(Set.of(), cited.keySet().stream().filter(one -> !known.contains(one)).collect(Collectors.toSet()));
        assertEquals(cited, listed);
    }

    /**
     * Finds the requirements cited by the test classes.
     *
     * @return the names of the classes, by requirement
     * @throws IOException if a file cannot be read
     */
    private static Map<String, Set<String>> citations() throws IOException {
        Map<String, Set<String>> cited = new TreeMap<>();
        for (Path root : List.of(Path.of("src", "test", "java"), Path.of("src", "fuzz", "java"))) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.filter(one -> one.toString().matches(".*(?:Test|Fuzz)\\.java")).toList()) {
                    String name = file.getFileName().toString().replace(".java", "");
                    REQUIREMENT.matcher(Files.readString(file)).results().forEach(one ->
                            cited.computeIfAbsent(one.group(), key -> new TreeSet<>()).add(name));
                }
            }
        }
        return cited;
    }
}
