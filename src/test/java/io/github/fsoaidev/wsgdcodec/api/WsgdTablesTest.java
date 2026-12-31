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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Refuses the texts of WSGD in the tables of the comparison (QR-LEG-001). A result is told with the words of a list,
 * which the README of the comparison gives, and with the names and the values of the case.
 */
class WsgdTablesTest {

    /** Folder of the comparison. */
    private static final Path ROOT = Path.of("src", "test", "resources", "wsgd-comparison");

    /** Cell of a table. A text between quotes can hold the separator. */
    private static final Pattern CELL = Pattern.compile("(?:^|;)(\"[^\"]*\"|[^;]*)");

    /** Name of a description, or word. */
    private static final Pattern WORD = Pattern.compile("[A-Za-z_]\\w*");

    /** A single value just after the name of a field. A sentence there is not a value. */
    private static final Pattern VALUE = Pattern.compile("\\b(v_\\w+(?:\\[\\d+])*) [^\\s,;]+(?=$|[,;]| \\()");

    /** What separates the words of a result. */
    private static final Pattern SEPARATOR = Pattern.compile("[\\s,;:()|<>\"\\\\]+");

    /**
     * What is never a word: a letter alone, digits, signs, hexadecimal bytes at 1, and the texts of a, b and c that the
     * samples join.
     */
    private static final Pattern NOT_A_WORD = Pattern.compile("[^A-Za-z]*[A-Za-z]?[^A-Za-z]*|.*\\d.*|f+|F+|[abc]+");

    /**
     * Finds the words of a result that belong neither to the list nor to the case.
     *
     * @param result the result
     * @param allowed the words of the list
     * @param known names and values of the description
     * @param message text of the message, where a blank replaces what is not shown as a byte
     * @return the other words
     */
    private static List<String> foreignWords(String result, Set<String> allowed, Set<String> known, String message) {
        String told = VALUE.matcher(result).replaceAll(found ->
                Matcher.quoteReplacement(known.contains(name(found.group(1))) ? found.group(1)
                        : found.group()));
        return SEPARATOR.splitAsStream(told).map(word -> word.replaceAll("^\\.+|\\.+$", ""))
                .filter(word -> !NOT_A_WORD.matcher(word).matches())
                .filter(word -> !allowed.contains(word) && !known.contains(name(word)) && !message.contains(word))
                .toList();
    }

    /**
     * Leaves out the indexes of a name.
     *
     * @param name the name
     * @return the name of the array
     */
    private static String name(String name) {
        return name.replaceAll("\\[.*", "");
    }

    /**
     * Reads the list of words of the README.
     *
     * @return the words, in their order
     * @throws IOException if the file cannot be read
     */
    private static List<String> allowedWords() throws IOException {
        return Files.readAllLines(ROOT.resolve("README.md")).stream()
                .dropWhile(line -> !line.equals("### Words of the results")).skip(1)
                .takeWhile(line -> !line.startsWith("#")).filter(line -> line.startsWith("    "))
                .flatMap(line -> Arrays.stream(line.strip().split(" "))).toList();
    }

    /**
     * Reads the names and the values of a description, without its comments.
     *
     * @param suite folder of the case
     * @param name name of the case
     * @return the words of all its files
     * @throws IOException if a file cannot be read
     */
    private static Set<String> wordsOf(String suite, String name) throws IOException {
        Path folder = ROOT.resolve(suite);
        List<Path> files = new ArrayList<>(List.of(ROOT.resolve("common.wsgd"), folder.resolve(name + ".fdesc"),
                folder.resolve(name + ".wsgd")));
        if (Files.isDirectory(folder.resolve(name))) {
            try (Stream<Path> included = Files.walk(folder.resolve(name))) {
                included.forEach(files::add);
            }
        }
        Set<String> words = new HashSet<>();
        for (Path file : files) {
            if (Files.isRegularFile(file)) {
                String text = Files.readString(file, StandardCharsets.ISO_8859_1).replaceAll("#[^\\r\\n]*", "");
                WORD.matcher(text).results().map(MatchResult::group).forEach(words::add);
            }
        }
        return words;
    }

    /**
     * Reads the bytes of a message as characters.
     *
     * @param message the bytes in hexadecimal; a long message ends with words
     * @return the text
     */
    private static String textOf(String message) {
        return SEPARATOR.splitAsStream(message).map(one -> one.matches("[0-9a-f]{2}")
                ? new String(HexFormat.of().parseHex(one), StandardCharsets.ISO_8859_1) : " ")
                .collect(Collectors.joining());
    }

    /**
     * The results of a table use our own words only.
     *
     * @param table name of the table
     * @param columns number of columns that tell a result
     * @throws IOException if a file cannot be read
     */
    @ParameterizedTest
    @CsvSource({"cases.csv, 2", "pending.csv, 1", "observed.csv, 1"})
    void usesOurOwnWordsOnly(String table, int columns) throws IOException {
        Set<String> allowed = Set.copyOf(allowedWords());
        assertTrue(allowed.contains("refused"));
        List<String> wrong = new ArrayList<>();
        for (String line : Files.readAllLines(ROOT.resolve(table)).stream().skip(1).toList()) {
            List<String> cells = CELL.matcher(line).results().map(one -> one.group(1).replace("\"", "")).toList();
            Set<String> known = wordsOf(cells.get(0), cells.get(1));
            for (String result : cells.subList(4, 4 + columns)) {
                List<String> foreign = foreignWords(result, allowed, known, textOf(cells.get(3)));
                if (!foreign.isEmpty()) {
                    wrong.add(cells.get(1) + ": " + foreign);
                }
            }
        }
        assertEquals(List.of(), wrong);
    }

    /**
     * A sentence that is not ours is found, wherever it stands.
     *
     * @param result the result
     * @param expected the words that are refused
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            v_a 5, error                      | []
            v_a green, v_b[0] XY (3), v_a 0x1f | []
            size 2, SOME_FAILURE while going on | [SOME_FAILURE, while, going]
            v_a cannot be found               | [cannot, be, found]
            v_missing green                   | [v_missing, green]
            v_b[1] stopped here, error        | [stopped, here]
            AB, then CD                       | [CD]
            """)
    void findsForeignWords(String result, String expected) {
        assertEquals(expected, foreignWords(result, Set.of("error", "then", "on"), Set.of("v_a", "v_b", "size"),
                "\1AB\0").toString());
    }

    /** The list holds plain words, once each and in order, so that a sentence is not added to it unnoticed. */
    @Test
    void listsPlainWords() throws IOException {
        List<String> words = allowedWords();
        assertEquals(words.stream().distinct().sorted().toList(), words);
        assertTrue(words.stream().allMatch(word -> word.matches("[a-z]+")));
    }
}
