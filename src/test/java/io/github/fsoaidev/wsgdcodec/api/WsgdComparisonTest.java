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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticLevel;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    /** Folders whose results are written as {@code v_a 5, v_b 6 invalid}, for every value. */
    private static final Set<String> EXACT = Set.of("assemblies", "constructs", "specifications");

    /** Start of a value in one of these results. */
    private static final Pattern NEXT_VALUE = Pattern.compile(", (?=\\w+(?:\\[\\d+])* )");

    /** Diagnostics of a wrong value. */
    private static final Set<DiagnosticCode> WRONG_VALUE = Set.of(
            DiagnosticCode.VALUE_OUT_OF_RANGE, DiagnosticCode.UNKNOWN_ENUM_VALUE, DiagnosticCode.UNUSUAL_BOOLEAN);

    /** Cases whose map does not give the same bytes back: the line ends (AMB-06), and others. */
    private static final Pattern ONE_WAY = Pattern.compile("AMB-06_line_ends|AMB-01_.*"
            // One name for two values (AMB-58), no value for the identifier (ADR 0032), and two identifiers.
            + "|F-20_same_name_.*|AMB-16_identifier_is_no_statement|AMB-54_two_fields");

    /** Number of digits that WSGD shows for a float. */
    private static final MathContext SHOWN_DIGITS = new MathContext(6);

    /** Cases that need a construct of a later version. This list must be empty in version 1.0.0. */
    private static final Set<String> LATER = Set.of(
            "AMB-05_length_of_a_text", "AMB-06_sized_line_end", "AMB-13_rest_of_decoded", "AMB-13_switch_back",
            "AMB-13_whole_text");

    /** Cases that a later version encodes: sizes that a field or an expression gives (ADR 0033). */
    private static final Pattern ENCODED_LATER = Pattern.compile("F-(08|09|10|11|26|27|34|65)_.*"
            + "|F-25_(changed|size|text).*|F-39_array|F-40_set_field_then_size|W-(09|11)_.*|W-17_in_a_size|P-open_.*");

    /** Results that the table tells in words: the values, then the diagnostics of the decoding, for each message. */
    private static final Map<String, String> IN_WORDS = Map.ofEntries(
            Map.entry("AMB-03_two",
                    "@id=1, v_header.kind=1, v_flag=true, v_true=1 | UNUSUAL_BOOLEAN v_flag@8"),
            Map.entry("AMB-03_two_as_number",
                    "@id=1, v_header.kind=1, v_flag=true, v_number=2 | UNUSUAL_BOOLEAN v_flag@8"),
            Map.entry("AMB-05_latin1_byte",
                    "@id=1, v_header.kind=1, v_text='A\u00e9' | "),
            Map.entry("AMB-05_utf8_bytes",
                    "@id=1, v_header.kind=1, v_text='A\u00c3\u00a9' | "),
            Map.entry("AMB-05_no_zero",
                    "@id=1, v_header.kind=1, v_text='AB' | UNTERMINATED_TEXT v_text@8"),
            Map.entry("AMB-05_no_zero_in_a_length",
                    "@id=1, v_header.kind=1, v_header.size=4, v_text='AB' | UNTERMINATED_TEXT v_text@16"
                    + " / @id=1, v_header.kind=1, v_header.size=4, v_text='CD' | UNTERMINATED_TEXT v_text@16"),
            Map.entry("AMB-06_sized",
                    "@id=1, v_header.kind=1, v_text='A', v_next=5 | DISCARDED_BITS v_text@8"),
            Map.entry("AMB-07_bitfield_member",
                    "@id=1, v_header.kind=1, v_bits.v_low=null, v_bits.v_high=1 | "),
            Map.entry("AMB-23_colon_in_display",
                    "@id=1, v_header.kind=1, v_a=10 | "),
            Map.entry("AMB-23_colon_then_range",
                    "@id=1, v_header.kind=1, v_a=10 | "),
            Map.entry("AMB-28_shared_case",
                    "@id=1, v_header.kind=1, v_k=1, v_next=5 | REMAINING_BYTES@24"),
            Map.entry("AMB-37_struct_in_itself",
                    "@id=1, v_header.kind=1, v_node.v_more=1, v_node.v_next.v_more=1, "
                    + "v_node.v_next.v_next.v_more=0 | "),
            Map.entry("AMB-35_insproto_star",
                    "@id=1, v_header.kind=1, v_header.size=4, v_a=<0506> | "),
            Map.entry("AMB-35_raw_star",
                    "@id=1, v_header.kind=1, v_header.size=4, v_a=<0506> | "),
            Map.entry("AMB-35_raw_star_without_length",
                    "@id=1, v_header.kind=1, v_a=<0506> | "),
            Map.entry("AMB-35_subproto_star",
                    "@id=1, v_header.kind=1, v_header.size=4, v_a=<0506> | "),
            Map.entry("AMB-38_negative_not_a_member",
                    "@id=1, v_header.kind=1, v_level=-2, v_number=-2 | UNKNOWN_ENUM_VALUE v_level@8"),
            Map.entry("AMB-38_without_negative_member",
                    "@id=1, v_header.kind=1, v_color=254, v_number=254 | UNKNOWN_ENUM_VALUE v_color@8"),
            Map.entry("AMB-39_two_ranges_of_a_field",
                    "@id=1, v_header.kind=1, v_a=2, v_b=15, v_c=5 | VALUE_OUT_OF_RANGE v_c@24"));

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
            List<String> cells = cell.matcher(line).results().map(one -> one.group(1)).map(text ->
                    text.startsWith("\"") ? text.substring(1, text.length() - 1) : text).toList();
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
            // Raw data that does not start a byte is always refused.
            assertEquals(LATER.contains(one.name()) || one.name().endsWith("_not_aligned"),
                    e.code() == ErrorCode.UNSUPPORTED_CONSTRUCT, e.toString());
            assertTrue(LATER.contains(one.name()) || one.wanted().startsWith("error"), e.toString());
            return;
        }
        assertFalse(LATER.contains(one.name()));
        if (EXACT.contains(one.suite())) {
            assertEquals(wantedValues(one.wanted()), shownValues(one.wanted(), results), one.wanted());
            assertEquals(one.wanted().matches(".*(warning|another message).*"), results.size() > 1
                    || results.stream().flatMap(result -> result.diagnostics().kept().stream()).anyMatch(remark ->
                            remark.level() == DiagnosticLevel.WARNING && !WRONG_VALUE.contains(remark.code())));
            checkRoundTrip(one, codec, results);
            return;
        }
        if (IN_WORDS.containsKey(one.name())) {
            assertEquals(IN_WORDS.get(one.name()),
                    results.stream().map(Message::show).collect(Collectors.joining(" / ")));
            return;
        }
        for (DecodeResult result : results) {
            check(one, result);
            checkRoundTrip(one, codec, results);
        }
    }

    /**
     * Without any remark, the map gives the same bytes back, apart from a few cases.
     *
     * @param one the case
     * @param codec the codec
     * @param results the messages
     */
    private static void checkRoundTrip(Case one, WsgdCodec codec, List<DecodeResult> results) {
        if (results.size() == 1 && results.getFirst().diagnostics().kept().isEmpty()
                && !ONE_WAY.matcher(one.name()).matches()) {
            String encoded;
            try {
                encoded = Message.encode(codec, results.getFirst().values());
            } catch (EncodeException e) {
                assertTrue(ENCODED_LATER.matcher(one.name()).matches(), e.toString());
                return;
            }
            assertEquals(one.message().replace(" ", "") + " | ", encoded);
        }
    }

    /**
     * Reads the values that a result gives.
     *
     * @param wanted the result
     * @return the values, by the last part of their name, in the order of the message
     */
    private static Map<String, List<String>> wantedValues(String wanted) {
        Map<String, List<String>> values = new TreeMap<>();
        for (String part : NEXT_VALUE.split(wanted.replaceAll("(, )?(then another message|warning)", ""))) {
            int end = part.indexOf(' ');
            if (end > 0) {
                values.computeIfAbsent(part.substring(0, end), _ -> new ArrayList<>()).add(part.substring(end + 1));
            }
        }
        return values;
    }

    /**
     * Shows the values that a result names, as it writes them.
     *
     * @param wanted the result
     * @param results the messages
     * @return the values, by the last part of their name; of the first message only, unless the result gives more
     */
    private static Map<String, List<String>> shownValues(String wanted, List<DecodeResult> results) {
        Map<String, List<String>> values = new TreeMap<>();
        Set<String> names = wantedValues(wanted).keySet();
        DecodeResult result = results.getFirst();
        Set<String> wrong = result.diagnostics().kept().stream().filter(one -> WRONG_VALUE.contains(one.code()))
                .map(one -> one.key().orElseThrow()).collect(Collectors.toSet());
        result.values().forEach((key, value) -> {
            String name = key.substring(key.lastIndexOf('.') + 1).replaceAll("#\\d+", "");
            String shown = names.contains(name) ? name : name.replaceAll("\\[.*", "");
            if (names.contains(shown)) {
                values.computeIfAbsent(shown, _ -> new ArrayList<>())
                        .add(show(value) + (wrong.contains(key) ? " invalid" : ""));
            }
        });
        return values;
    }

    /**
     * Shows a value as the results write it.
     *
     * @param value the value
     * @return its text
     */
    private static String show(Object value) {
        return switch (value) {
            case null -> "no statement";
            case byte[] bytes when bytes.length == 0 -> "empty";
            case byte[] bytes -> HexFormat.of().formatHex(bytes);
            case String text when text.isEmpty() -> "empty";
            // A row of the table is one line.
            case String text -> text.replace("\n", "\\n");
            case Double number when number.isNaN() -> "nan";
            case Double number when number.isInfinite() -> number > 0 ? "inf" : "-inf";
            case Double number when number == 0 -> number.equals(0.0) ? "0" : "-0";
            case Double number -> {
                BigDecimal rounded = new BigDecimal(number).round(SHOWN_DIGITS).stripTrailingZeros();
                int exponent = rounded.precision() - rounded.scale() - 1;
                yield exponent >= -5 && exponent < SHOWN_DIGITS.getPrecision() ? rounded.toPlainString()
                        : rounded.scaleByPowerOfTen(-exponent).toPlainString()
                                + String.format("e%+03d", exponent);
            }
            default -> value.toString();
        };
    }

    /**
     * Compares a message with the result wanted.
     *
     * @param one the case
     * @param result the message
     * @throws IOException if a file cannot be read
     */
    private static void check(Case one, DecodeResult result) throws IOException {
        // WSGD does not show this key: it is the value of the field that chooses the message (FR-MAP-009).
        if (result.values().containsKey("@id")) {
            assertEquals("@id", result.values().firstEntry().getKey());
            assertTrue(result.values().entrySet().stream().skip(1)
                    .anyMatch(entry -> Objects.equals(entry.getValue(), result.values().get("@id"))));
        }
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
            String value = one.wanted().equals("no statement") ? one.wanted() : one.wanted().split("[,: ]")[0];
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
                .map(one -> one.getValue() == null ? "no statement" : one.getValue().toString().replaceAll("\\.0$", ""))
                .toList();
    }

    /** Every file of the comparison has its row in one table, and the other way round. */
    @Test
    void listsEveryCase() throws IOException {
        List<String> files = new ArrayList<>();
        for (String suite : List.of(
                "assemblies", "language", "calculations", "constructs", "specifications")) {
            try (Stream<Path> content = Files.list(ROOT.resolve(suite))) {
                content.map(one -> one.getFileName().toString()).filter(one -> one.endsWith(".fdesc"))
                        .map(one -> one.replace(".fdesc", "")).forEach(files::add);
            }
        }
        List<String> pending = Files.readAllLines(ROOT.resolve("pending.csv")).stream().skip(1)
                .map(line -> line.split(";")[1]).toList();
        List<String> observed = Files.readAllLines(ROOT.resolve("observed.csv")).stream().skip(1)
                .map(line -> line.split(";")[1]).toList();
        assertEquals(Stream.of(cases().map(Case::name), pending.stream(), observed.stream())
                .flatMap(names -> names).sorted().toList(), files.stream().sorted().toList());
        assertEquals(1009, cases().count());
        assertEquals(186, pending.size());
        assertEquals(1235, observed.size());
    }
}
