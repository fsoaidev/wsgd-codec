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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticLevel;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Runs with the library the descriptions that were compared with WSGD in Wireshark (QR-COM-001, ADR 0031).
 *
 * <p>The column {@code library} of the table gives the result wanted. It is written for people: this test reads the
 * names, the values and the refusals in it, and gives by hand the few results that it tells in other words.
 */
class WsgdComparisonTest {

    /** Folder of the comparison. */
    private static final Path ROOT = Path.of("src", "test", "resources", "wsgd-comparison");

    /** Name of a value with this value, as in {@code v_a 5} or {@code v_n shown as 5}. */
    private static final Pattern NAMED = Pattern.compile("(v_\\w+)(?: shown as)? ([^,;: ]+)");

    /** Result written before an expression of the files {@code pairs}. */
    private static final Pattern PAIR = Pattern.compile("WSGD (-?\\d+)\\s+var \\w+ (v_\\w+) =");

    /** Cases that need a construct of a later version. This list must be empty in version 1.0.0. */
    private static final Set<String> LATER = Set.of(
            "AMB-05_length_of_a_text", "AMB-06_sized_line_end", "AMB-13_rest_of_decoded", "AMB-13_switch_back",
            "AMB-13_whole_text", "AMB-35_insproto_star", "AMB-35_raw_star", "AMB-35_raw_star_without_length",
            "AMB-35_subproto_star");

    /** Cases whose rule is not followed yet: the values of the messages change in the next step. */
    private static final Set<String> NOT_YET = Set.of(
            "AMB-02_char_above_127", "AMB-02_char_as_number", "AMB-02_char_as_text", "AMB-02_values",
            "AMB-03_two_as_number", "AMB-04_little_not_aligned", "AMB-04_text_not_aligned", "AMB-05_no_zero",
            "AMB-05_no_zero_in_a_length", "AMB-07_enum", "AMB-10_no_order", "AMB-12_no_index", "AMB-17_utf8_text",
            "AMB-30_after_the_command", "AMB-30_next_message", "AMB-30_one_field", "AMB-31_range_on_enum",
            "AMB-39_range_of_both", "AMB-39_range_wider_in_alias", "AMB-40_on_a_struct", "AMB-40_on_an_array",
            "AMB-47_set_float_in_number", "AMB-47_set_text_in_number", "AMB-47_set_too_large",
            "AMB-48_field_then_variable", "AMB-48_twice", "AMB-49_set_in_bitfield", "AMB-52_without_index");

    /** Results that the table tells in words: the values, then the diagnostics of the decoding, for each message. */
    private static final Map<String, String> IN_WORDS = Map.ofEntries(
            Map.entry("AMB-03_two",
                    "v_header.kind=1, v_flag=true, v_true=1 | UNUSUAL_BOOLEAN v_flag@8"),
            Map.entry("AMB-03_two_as_number",
                    "v_header.kind=1, v_flag=true, v_number=2 | UNUSUAL_BOOLEAN v_flag@8"),
            Map.entry("AMB-05_latin1_byte",
                    "v_header.kind=1, v_text='A\u00e9' | "),
            Map.entry("AMB-05_utf8_bytes",
                    "v_header.kind=1, v_text='A\u00c3\u00a9' | "),
            Map.entry("AMB-05_no_zero",
                    "v_header.kind=1, v_text='AB' | UNTERMINATED_TEXT v_text@8"),
            Map.entry("AMB-05_no_zero_in_a_length",
                    "v_header.kind=1, v_header.size=4, v_text='AB' | UNTERMINATED_TEXT v_text@16"
                    + " / v_header.kind=1, v_header.size=4, v_text='CD' | UNTERMINATED_TEXT v_text@16"),
            Map.entry("AMB-06_sized",
                    "v_header.kind=1, v_text='A', v_next=5 | DISCARDED_BITS v_text@8"),
            Map.entry("AMB-07_bitfield_member",
                    "v_header.kind=1, v_bits.v_low=null, v_bits.v_high=1 | "),
            Map.entry("AMB-23_colon_in_display",
                    "v_header.kind=1, v_a=10 | "),
            Map.entry("AMB-23_colon_then_range",
                    "v_header.kind=1, v_a=10 | "),
            Map.entry("AMB-28_shared_case",
                    "v_header.kind=1, v_k=1, v_next=5 | REMAINING_BYTES@24"),
            Map.entry("AMB-37_struct_in_itself",
                    "v_header.kind=1, v_node.v_more=1, v_node.v_next.v_more=1, v_node.v_next.v_next.v_more=0 | "),
            Map.entry("AMB-38_negative_not_a_member",
                    "v_header.kind=1, v_level=-2, v_number=-2 | UNKNOWN_ENUM_VALUE v_level@8"),
            Map.entry("AMB-38_without_negative_member",
                    "v_header.kind=1, v_color=254, v_number=254 | UNKNOWN_ENUM_VALUE v_color@8"),
            Map.entry("AMB-39_two_ranges_of_a_field",
                    "v_header.kind=1, v_a=2, v_b=15, v_c=5 | VALUE_OUT_OF_RANGE v_c@24"));

    /**
     * Case of the comparison.
     *
     * @param suite its folder
     * @param name its name
     * @param message the bytes in hexadecimal
     * @param wanted the result wanted from the library
     */
    private record Case(String suite, String name, String message, String wanted) {

        /**
         * Gives the name, which the reports show.
         *
         * @return the name
         */
        @Override
        public String toString() {
            return name;
        }
    }

    /**
     * Reads the table.
     *
     * @return the cases
     * @throws IOException if the table cannot be read
     */
    private static Stream<Case> cases() throws IOException {
        // A text between quotes can hold the separator.
        Pattern cell = Pattern.compile("(?:^|;)(\"[^\"]*\"|[^;]*)");
        return Files.readAllLines(ROOT.resolve("cases.csv")).stream().skip(1).map(line -> {
            List<String> cells = cell.matcher(line).results().map(one -> one.group(1).replace("\"", "")).toList();
            return new Case(cells.get(0), cells.get(1), cells.get(3), cells.get(4));
        });
    }

    /**
     * Loads the description of a case. The files stand as the script of the comparison puts them.
     *
     * @param one the case
     * @return the codec
     */
    private static WsgdCodec load(Case one) {
        Path folder = ROOT.resolve(one.suite());
        Path protocol = folder.resolve(one.name() + ".wsgd");
        return WsgdCodec.load(name -> Files.newInputStream(switch (name) {
            case "case.wsgd" -> Files.exists(protocol) ? protocol : ROOT.resolve("common.wsgd");
            case "case.fdesc" -> folder.resolve(one.name() + ".fdesc");
            default -> folder.resolve(one.name()).resolve(name);
        }), "case.wsgd", CodecOptions.defaults());
    }

    /**
     * Each case gives the result wanted.
     *
     * @param one the case
     * @throws IOException if a file cannot be read
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void givesTheResultWanted(Case one) throws IOException {
        if (NOT_YET.contains(one.name())) {
            assertThrows(AssertionError.class, () -> run(one), "remove this case from the list");
        } else {
            run(one);
        }
    }

    /**
     * Runs a case.
     *
     * @param one the case
     * @throws IOException if a file cannot be read
     */
    private static void run(Case one) throws IOException {
        WsgdCodec codec;
        try {
            codec = load(one);
        } catch (DescriptionException e) {
            assertTrue(one.wanted().startsWith("refused at load") || one.wanted().startsWith("error"), e.getMessage());
            return;
        }
        assertFalse(one.wanted().startsWith("refused at load"));
        List<DecodeResult> results = new ArrayList<>();
        ByteBuffer buffer = ByteBuffer.wrap(Message.bytes(one.message()).array());
        try {
            while (buffer.hasRemaining()) {
                results.add(codec.decode(buffer, one.name().contains("_sent_to_")
                        ? MessageDirection.TO : MessageDirection.FROM));
            }
        } catch (DecodeException e) {
            assertEquals(LATER.contains(one.name()), e.code() == ErrorCode.UNSUPPORTED_CONSTRUCT, e.toString());
            assertTrue(LATER.contains(one.name()) || one.wanted().startsWith("error"), e.toString());
            return;
        }
        assertFalse(LATER.contains(one.name()));
        if (IN_WORDS.containsKey(one.name())) {
            assertEquals(IN_WORDS.get(one.name()),
                    results.stream().map(Message::show).collect(Collectors.joining(" / ")));
            return;
        }
        for (DecodeResult result : results) {
            check(one, result);
            // Without any remark, the map gives the same bytes back, apart from the line ends (AMB-06).
            if (results.size() == 1 && result.diagnostics().kept().isEmpty()
                    && !one.name().matches("AMB-06_line_ends|AMB-01_.*")) {
                assertEquals(one.message().replace(" ", "") + " | ", Message.encode(codec, result.values()));
            }
        }
    }

    /**
     * Compares a message with the result wanted.
     *
     * @param one the case
     * @param result the message
     * @throws IOException if a file cannot be read
     */
    private static void check(Case one, DecodeResult result) throws IOException {
        String shown = Message.show(result);
        List<MatchResult> named = NAMED.matcher(one.wanted()).results().toList();
        List<Diagnostic> remarks = result.diagnostics().kept().stream()
                .filter(remark -> remark.level() == DiagnosticLevel.WARNING).toList();
        assertFalse(one.wanted().startsWith("error"), shown);
        if (one.wanted().contains("with an error") || one.wanted().contains("with a warning")) {
            assertFalse(remarks.isEmpty(), shown);
        } else {
            assertTrue(remarks.isEmpty(), shown);
        }
        if (one.name().contains("_pairs_")) {
            String text = Files.readString(ROOT.resolve(one.suite()).resolve(one.name() + ".fdesc"));
            List<MatchResult> pairs = PAIR.matcher(text).results().toList();
            assertEquals(50, pairs.size());
            pairs.forEach(pair -> assertEquals(List.of(pair.group(1)), values(result, pair.group(2)), pair.group(2)));
        } else if (!named.isEmpty()) {
            for (MatchResult value : named) {
                assertEquals(Set.of(value.group(2)), Set.copyOf(values(result, value.group(1))), shown);
            }
        } else if (!one.wanted().startsWith("accepted")) {
            String value = one.wanted().split("[,: ]")[0];
            assertTrue(values(result, "v_\\w+").contains(value), shown);
        }
    }

    /**
     * Finds values by the end of their names.
     *
     * @param result the message
     * @param name pattern of the last name of the key
     * @return the values as WSGD shows them, a whole float without its decimal part
     */
    private static List<String> values(DecodeResult result, String name) {
        Pattern key = Pattern.compile("(?:.*\\.)?" + name + "(?:[#\\[].*)?");
        return result.values().entrySet().stream().filter(one -> key.matcher(one.getKey()).matches())
                .map(one -> one.getValue() == null ? "No_Statement" : one.getValue().toString().replaceAll("\\.0$", ""))
                .toList();
    }

    /** Every file of the comparison has its row in the table, and the other way round. */
    @Test
    void listsEveryCase() throws IOException {
        List<String> files = new ArrayList<>();
        for (String suite : List.of("language", "calculations")) {
            try (Stream<Path> content = Files.list(ROOT.resolve(suite))) {
                content.map(one -> one.getFileName().toString()).filter(one -> one.endsWith(".fdesc"))
                        .map(one -> one.replace(".fdesc", "")).forEach(files::add);
            }
        }
        assertEquals(cases().map(Case::name).sorted().toList(), files.stream().sorted().toList());
        assertEquals(253, files.size());
    }
}
