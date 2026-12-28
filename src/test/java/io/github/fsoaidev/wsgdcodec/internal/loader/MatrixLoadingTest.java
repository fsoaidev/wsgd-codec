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
package io.github.fsoaidev.wsgdcodec.internal.loader;

import static io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode.IGNORED_CONSTRUCT;
import static io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode.MACHINE_DEPENDENT;
import static io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode.UNSUPPORTED_CONSTRUCT;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;

/**
 * Loads a complete description for every row of the construct matrix, and compares its diagnostics with those
 * that the matrix asks for (FR-DSC-002, FR-DSC-005, FR-DSC-006, FR-DSC-008, FR-CFG-003, FR-CFG-004).
 */
class MatrixLoadingTest {

    /** Row of the matrix. */
    private static final Pattern ROW = Pattern.compile("(?m)^\\| ([WF]-\\d\\d) \\|");

    /** One original description for each row. */
    static final List<Row> ROWS = List.of(
            new Row("W-01")
                    .settings("""
                    # whole line
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    PROTOABBREV greenhouse # end of line
                    """),
            new Row("W-02")
                    .settings("""
                    PROTONAME Greenhouse sensors, 2nd floor
                    PROTOSHORTNAME Greenhouse
                    PROTOABBREV greenhouse
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    """),
            new Row("W-03")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    PARENT_SUBFIELD udp.port
                    PARENT_SUBFIELD_VALUES 40100 40101
                    PARENT_SUBFIELD_RANGE 1 2
                    """)
                    .expect(IGNORED_CONSTRUCT, 3),
            new Row("W-04")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    PARENT_HEURISTIC udp
                    HEURISTIC_FUNCTION looks_like_ours
                    """)
                    .expect(IGNORED_CONSTRUCT, 2),
            new Row("W-05")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    ADD_FOR_DECODE_AS_TABLE udp.port
                    """)
                    .expect(IGNORED_CONSTRUCT, 1),
            new Row("W-06"),
            new Row("W-07")
                    .settings("""
                    MSG_HEADER_TYPE Body
                    MSG_ID_FIELD_NAME header.kind
                    MSG_MAIN_TYPE Body
                    """),
            new Row("W-08")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    MSG_TITLE caption
                    MSG_SUMMARY_SUBSIDIARY_FIELD_NAMES size kind
                    """)
                    .expect(IGNORED_CONSTRUCT, 2),
            new Row("W-09")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    MSG_TOTAL_LENGTH (size & 0xf) * 4 + 6
                    """)
                    .later(1),
            new Row("W-10")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    MSG_HEADER_LENGTH 2
                    """),
            new Row("W-11")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    MSG_TRAILER_LENGTH 0
                    """),
            new Row("W-12")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    PACKET_CONTAINS_ONLY_COMPLETE_MSG yes
                    PACKET_CONTAINS_ONLY_1_MSG no
                    """)
                    .expect(IGNORED_CONSTRUCT, 2),
            new Row("W-13")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    MANAGE_WIRESHARK_PINFO yes
                    """)
                    .expect(UNSUPPORTED_CONSTRUCT, 1),
            new Row("W-14")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Any_message(kind)
                    """)
                    .definitions("switch Any_message { case 1 : Header header; default : Point corner; }"),
            new Row("W-15")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_FROM_MAIN_TYPE Report(kind)
                    MSG_TO_MAIN_TYPE Body
                    """)
                    .definitions("switch Report { case 1 : Header header; }"),
            new Row("W-16")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    SUBFIELD route uint16
                    SUBFIELD both uint32 from high low
                    """)
                    .expect(IGNORED_CONSTRUCT, 2),
            new Row("W-17")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    GLOBAL_DATA_TYPE Shared
                    """)
                    .definitions("""
                    struct Shared { var uint8 seen = 0; }
                    struct User { set global.seen = 1; }
                    """)
                    .later(2),
            new Row("W-18")
                    .settings("""
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    STATISTICS "Kinds" [ "By kind" kind ]
                    """)
                    .expect(IGNORED_CONSTRUCT, 1),
            new Row("W-19"),
            new Row("W-20").definitions("DEBUG").expect(IGNORED_CONSTRUCT, 1),
            new Row("F-01").content("spare reserved;"),
            new Row("F-02").content("char letter; schar drift; uchar code;"),
            new Row("F-03").content("bool1 open; bool8 wet; bool16 dark; bool32 cold;"),
            new Row("F-04").content("int2 a; int32 b; int40 c; int48 d; int64 e;"),
            new Row("F-05").content("uint1 a; uint32 b; uint40 c; uint48 d;"),
            new Row("F-06").content("float32 warmth; float64 exact;"),
            new Row("F-07").content("string label;"),
            new Row("F-08").content("string(16) label; string(count - 1) rest;")
                    .later(1),
            new Row("F-09").content("string_nl line; string_nl(80) short_line;"),
            new Row("F-10").content("raw(4) blob; raw(count) more;")
                    .later(1),
            new Row("F-11").content("raw(*) tail;")
                    .later(1),
            new Row("F-12").content("padding_bits fill;"),
            new Row("F-13")
                    .definitions("const uint8 Limits::none = 255;")
                    .content("""
                    uint8{ns=255} humidity; int16{ns=-1} drift; float32{ns=0} f; uint8{ns=Limits::none} level;
                    """)
                    .later(1),
            new Row("F-14").content("int8{q=0.5:o=-40} a; int8{q=3.5/7} b; int8{o=1e2} c;")
                    .later(1),
            new Row("F-15").content("int8{tei=count > 0 ? this*2 : this/3 : max=9} a; int8{tef=this*0.5} b;")
                    .later(2),
            new Row("F-16")
                    .content("""
                    uint8{d=hex} a; uint8{hex} b; uint8{q=2:d=%5.1f} c; uint8{de=print("%d}", this)} e;
                    uint8{q=2:hex} f;
                    """)
                    .expect(IGNORED_CONSTRUCT, 5),
            new Row("F-17").content("uint8{min=1:max=4}{min=-(3.0/2)*2} a; uint8{max=9} b;")
                    .later(1),
            new Row("F-18").content("uint16{byte_order=little_endian} a; uint16{ byte_order = big_endian } b;"),
            new Row("F-19")
                    .definitions("""
                    alias Degrees int16{q=0.1:o=-40}{min=-40};
                    alias Fine Degrees{ns=-1};
                    alias Title string(20);
                    """)
                    .content("Degrees warmth; Title title; Fine fine;"),
            new Row("F-20").definitions("enum8 Sky { clear 0 cloudy - storm 0x10 unknown -1 }").content("Sky sky;"),
            new Row("F-21")
                    .definitions("""
                    enum16 Wide as Weather;
                    enum8 More expand Weather { hail 40 snow - }
                    """)
                    .content("Wide a; More b;"),
            new Row("F-22")
                    .definitions("""
                    enum2 Mode { off 0 on 1 }
                    bitfield16 Flags { uint3 low; uint2 unused; Mode mode; bool1 last; var uint8 twice = low * 2;
                    set twice = twice + 1; }
                    """)
                    .content("Flags flags; bitfield8 { uint4 a; uint4 b; } nibbles;")
                    .later(2),
            new Row("F-23").content("Point corner; struct { Point a; struct { int8 z; } deep; } both;"),
            new Row("F-24")
                    .definitions("struct Pair print (\"%d,%d\", a, b) { int8 a; int8 b; }")
                    .content("struct print (\"%d\", a) { int8 a; } s;")
                    .expect(IGNORED_CONSTRUCT, 2),
            new Row("F-25").content("uint8[3] triple; Point[2] corners; uint8[2][3] table; uint8[0] none;"),
            new Row("F-26").content("uint8[count] a; uint8[count - 12] b; uint8[count < 36 ? 0 : 16] c;")
                    .later(3),
            new Row("F-27").content("uint8[*] a; uint8[+] b; Point[ + ] c;")
                    .later(3),
            new Row("F-28")
                    .definitions("""
                    struct Outside { Weather sky; }
                    switch By_weather Weather { case Weather::rain : int8 depth; case -4 : case 0x10 : raw(2) both;
                    case "" : string text; default : spare nothing; }
                    """)
                    .content("""
                    By_weather(sky) ""; By_weather("fixed") named; switch(count) { case 1 : int8 a; default : int8
                    b; }
                    """)
                    .later(3),
            new Row("F-29")
                    .definitions("""
                    struct Outside { int8 a; }
                    switch_expr By_rule { case (a > 10) : int8 x; default : int8 y; }
                    """)
                    .content("By_rule chosen; switch_expr { case (count == 1) : int8 z; default : int8 w; }")
                    .later(3),
            new Row("F-30").content("Point \"\";"),
            new Row("F-31")
                    .definitions("""
                    struct Later; bitfield8 Bits; switch Some; enum8 Kind;
                    struct Outside { Later later; Bits bits; Some(1) some; Kind kind_again; }
                    struct Later { int8 a; }
                    bitfield8 Bits { uint8 b; }
                    switch Some { case 1 : int8 c; }
                    enum8 Kind { one 1 }
                    """)
                    .content("Outside outside;")
                    .later(1),
            new Row("F-32")
                    .content("""
                    if ((count + 20 < 572) && kind || !size) { int8 a; } else if (count == 0) { } else { int8 b; }
                    """)
                    .later(1),
            new Row("F-33")
                    .content("""
                    while (count % 20 < 2**3) { int8 a; } do { int8 b; } while (to_string(b) + "20" != print("%d",
                    5));
                    """)
                    .later(2),
            new Row("F-34").content("loop_size_bytes count + 20 { int8 a; } loop_size_bits 12 { bool1 b; }")
                    .later(2),
            new Row("F-35").content("while (1) { if (count) { continue; } break; }")
                    .later(2),
            new Row("F-36"),
            new Row("F-37").content("byte_order little_endian; uint16 a;"),
            new Row("F-38").content("byte_order as_host; uint16{byte_order=as_host} a;").expect(MACHINE_DEPENDENT, 2),
            new Row("F-39")
                    .content("""
                    var string text = "ready"; var float32[2] pair = 1.5; var Weather sky = Weather::rain;
                    """)
                    .later(3),
            new Row("F-40").content("set count = 0xa * 3 + 3; set header.size = (count & 0xc) >> 2;")
                    .later(2),
            new Row("F-41")
                    .definitions("""
                    const uint16 Station::count = 12;
                    const float64 Math::half::pi = 3.14159 / 2;
                    const uint32 Station::twice = Station::count * 2;
                    const Weather Station::sky = Weather::rain;
                    const string Station::name = string.replace_all("a-b", "-", " ");
                    """)
                    .content("uint8[Station::count] a;")
                    .later(1),
            new Row("F-42")
                    .content("var string s = system::os; if (system::bits == 64) { } set s = system::osbits;")
                    .expect(MACHINE_DEPENDENT, 3)
                    .later(3),
            new Row("F-43").content("var string s = shark::plugin_dir;").expect(UNSUPPORTED_CONSTRUCT, 1)
                    .later(1),
            new Row("F-44")
                    .content("""
                    var int64 r = count ** 2 * 3 / 4 % 5 + 6 - 7 << 1 >> 2; var bool8 t = r < 1 && r <= 2 || r > 3
                    && r >= 4 || r == 5 && r != 6; var int32 u = ~r & 1 ^ 2 | !r; var float64 w = .5 + 2. + 1e-3 +
                    0X1F;
                    """)
                    .later(4),
            new Row("F-45").content("Point[3] days; if (y != days.x) { } var int8 z = days[2].y + header.kind;")
                    .later(2),
            new Row("F-46")
                    .definitions("""
                    function string shorten (in string text, in_out int8 n = 0, out any rest = "") { return text; }
                    function void nothing () { return; }
                    """)
                    .content("call nothing (); call shorten (\"a\", count + 1);")
                    .later(2),
            new Row("F-47")
                    .content("var uint8 previous = 0; set previous = this_msg; if (previous == nil) { }")
                    .expect(UNSUPPORTED_CONSTRUCT, 2)
                    .later(3),
            new Row("F-48").content("var string s = print(\"%d%%\", count) + print(\"x\");")
                    .later(1),
            new Row("F-49").content("var int8 n = to_integer(\"12\", 16) + to_float(to_numeric(to_string(3)));")
                    .later(1),
            new Row("F-50")
                    .content("""
                    var string s = "x"; var int64 n = string.length(s) + string.find(s, "x"); var string t =
                    string.substr(s, 1, string::npos) + string.erase(s, 2) + string.insert(s, 0, "y") +
                    string.replace(s, 0, 1, "z") + string.replace_all(s, "a", "b");
                    """)
                    .later(3),
            new Row("F-51")
                    .content("""
                    var string d = date.get_string_from_days(2000, 12); var string e =
                    date.get_string_from_seconds(2000, 24*60*60);
                    """)
                    .later(2),
            new Row("F-52").content("var string home = getenv(\"GREENHOUSE\");").expect(UNSUPPORTED_CONSTRUCT, 1)
                    .later(1),
            new Row("F-53").content("save_position here; goto_position here;")
                    .later(2),
            new Row("F-54").content("move_position_bytes -4; move_position_bits count * 8;")
                    .later(2),
            new Row("F-55")
                    .content("""
                    decoder decoder_base64; decoder decoder_utf8; decoder decoder_utf16be; decoder decoder_utf16le;
                    decoder nil;
                    """)
                    .later(5),
            new Row("F-56")
                    .content("var string decoder_aes_key = \"0123456789abcdef\"; decoder decoder_aes;")
                    .expect(UNSUPPORTED_CONSTRUCT, 1)
                    .later(2),
            new Row("F-57")
                    .definitions("""
                    function void unpack (in frame target, in uint32 wanted) { call frame_append_data (target,
                    wanted); }
                    """)
                    .content("decoder unpack; int8 a; decoder nil; string{decoder=unpack}(5) b;")
                    .later(4),
            new Row("F-58")
                    .content("""
                    call frame_append_data (internal_frame, count); call frame_append_hexa_data (internal_frame,
                    "00 ff");
                    """)
                    .later(2),
            new Row("F-59")
                    .content("""
                    hide uint8 secret; hide var int8 a = 1; hide struct { int8 x; } s; hide bitfield8 { hide uint8
                    z; } b;
                    """)
                    .expect(IGNORED_CONSTRUCT, 5)
                    .later(1),
            new Row("F-60")
                    .content("print \"a line\"; print count; print all; debug_print (alias); print pinfo.*;")
                    .expect(IGNORED_CONSTRUCT, 5),
            new Row("F-61")
                    .content("output ++; output --; chat \"low\"; note count; warning (\"%d is low\", count);")
                    .expect(IGNORED_CONSTRUCT, 5),
            new Row("F-62").content("error \"broken\"; fatal (\"%s\", count);"),
            new Row("F-63")
                    .content("check_eof_distance_bytes 2; check_eof_distance_bits count * 8;")
                    .expect(IGNORED_CONSTRUCT, 2),
            new Row("F-64").content("if (pinfo.fd.num > 1) { }").expect(UNSUPPORTED_CONSTRUCT, 1)
                    .later(1),
            new Row("F-65")
                    .content("subproto(4) a; insproto(count) b; subproto(8){dissector=eth_no-fcs.v2} c;")
                    .expect(IGNORED_CONSTRUCT, 1)
                    .later(1));

    /**
     * Description of one row.
     *
     * @param id identifier of the row
     * @param settings settings of the protocol file
     * @param definitions definitions of the format file
     * @param content content of the main structure
     * @param codes diagnostics expected, in order, without those counted by the next value
     * @param later number of constructs reported because this version does not handle them yet
     */
    record Row(String id, String settings, String definitions, String content, List<DiagnosticCode> codes, int later) {

        /**
         * Creates a description that only holds what every description needs.
         *
         * @param id identifier of the row
         */
        Row(String id) {
            this(id, Sample.SETTINGS, "", "", List.of(), 0);
        }

        /**
         * Replaces the settings.
         *
         * @param value the settings
         * @return the changed row
         */
        Row settings(String value) {
            return new Row(id, value, definitions, content, codes, later);
        }

        /**
         * Adds definitions.
         *
         * @param value the definitions
         * @return the changed row
         */
        Row definitions(String value) {
            return new Row(id, settings, value, content, codes, later);
        }

        /**
         * Adds content to the main structure.
         *
         * @param value the content
         * @return the changed row
         */
        Row content(String value) {
            return new Row(id, settings, definitions, value, codes, later);
        }

        /**
         * Sets the diagnostics expected.
         *
         * @param code their code
         * @param count their number
         * @return the changed row
         */
        Row expect(DiagnosticCode code, int count) {
            return new Row(id, settings, definitions, content, Collections.nCopies(count, code), later);
        }

        /**
         * Sets the number of constructs that a later version will handle.
         *
         * @param count their number
         * @return the changed row
         */
        Row later(int count) {
            return new Row(id, settings, definitions, content, codes, count);
        }

        /**
         * Name shown by the tests.
         *
         * @return the identifier of the row
         */
        @Override
        public String toString() {
            return id;
        }
    }

    /**
     * Every row of the matrix is loaded.
     *
     * @throws IOException if the matrix cannot be read
     */
    @Test
    void everyRowOfTheMatrixIsLoaded() throws IOException {
        String matrix = Files.readString(Path.of("docs", "requirements", "construct-matrix.md"));
        assertEquals(ROW.matcher(matrix).results().map(row -> row.group(1)).toList(),
                ROWS.stream().map(Row::id).toList());
    }

    /**
     * A description that uses the construct loads, with the diagnostics of the matrix.
     *
     * @param row the row
     */
    @ParameterizedTest
    @FieldSource("ROWS")
    void loadsConstruct(Row row) {
        String format = Sample.PRELUDE + row.definitions()
                + "\nstruct Body { Header header; uint8 count;\n" + row.content() + "\n}\n";
        Sample.Loaded loaded = Sample.load(Sample.source(row.settings(), format), CodecOptions.defaults());
        Map<Boolean, List<DiagnosticCode>> codes = loaded.diagnostics().kept().stream().collect(
                Collectors.partitioningBy(one -> one.text().contains(" is not supported yet: "),
                        Collectors.mapping(Diagnostic::code, Collectors.toList())));
        assertEquals(row.codes(), codes.get(false));
        assertEquals(Collections.nCopies(row.later(), UNSUPPORTED_CONSTRUCT), codes.get(true));
        loaded.diagnostics().kept().forEach(one -> assertEquals(true, one.location().isPresent()));
    }
}
