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
package io.github.fsoaidev.wsgdcodec.internal.loader.parser;

import java.util.List;

/**
 * One original description for each row of the construct matrix (FR-DSC-002, QR-LEG-001).
 */
final class ConstructSamples {

    /** Samples of the protocol file. Each one is a complete file. */
    static final List<Sample> PROTOCOL = List.of(
            new Sample("W-01", "valueSetting", """
                    # whole line
                    PROTOABBREV greenhouse   # end of line
                    """),
            new Sample("W-02", "valueSetting", """
                    PROTONAME Greenhouse sensors, 2nd floor
                    PROTOSHORTNAME Greenhouse
                    PROTOABBREV greenhouse
                    """),
            new Sample("W-03", "valueSetting", """
                    PARENT_SUBFIELD udp.port
                    PARENT_SUBFIELD_VALUES 40100 40101
                    PARENT_SUBFIELD_RANGE 40200 40299
                    PARENT_SUBFIELD_VALUES "north # wing" "south"
                    """),
            new Sample("W-04", "valueSetting", "PARENT_HEURISTIC udp\nHEURISTIC_FUNCTION looks_like_ours\n"),
            new Sample("W-05", "valueSetting", "ADD_FOR_DECODE_AS_TABLE udp.port\n"),
            new Sample("W-06", "valueSetting", "MSG_HEADER_TYPE Preamble\n"),
            new Sample("W-07", "valueSetting", "MSG_ID_FIELD_NAME kind\n"),
            new Sample("W-08", "valueSetting", """
                    MSG_TITLE caption
                    MSG_SUMMARY_SUBSIDIARY_FIELD_NAMES length station
                    """),
            new Sample("W-09", "valueSetting", "MSG_TOTAL_LENGTH (length & 0xfff) * 4 + 6\n"),
            new Sample("W-10", "valueSetting", "MSG_HEADER_LENGTH 6\n"),
            new Sample("W-11", "valueSetting", "MSG_TRAILER_LENGTH 2\n"),
            new Sample("W-12", "valueSetting", """
                    PACKET_CONTAINS_ONLY_COMPLETE_MSG yes
                    PACKET_CONTAINS_ONLY_1_MSG no
                    """),
            new Sample("W-13", "valueSetting", "MANAGE_WIRESHARK_PINFO yes\n"),
            new Sample("W-14", "valueSetting", "MSG_MAIN_TYPE Any_message(kind)\n"),
            new Sample("W-15", "valueSetting", """
                    MSG_FROM_MAIN_TYPE Report(kind)
                    MSG_TO_MAIN_TYPE Order(kind)
                    """),
            new Sample("W-16", "valueSetting", "SUBFIELD route uint16\nSUBFIELD both uint32 from high low\n"),
            new Sample("W-17", "valueSetting", "GLOBAL_DATA_TYPE Shared\n"),
            new Sample("W-18", "statisticsSetting", """
                    STATISTICS "Kinds" [ "By kind" kind ]
                    STATISTICS "Details" [ "By kind" kind,   # first
                        "By station" header.station ]
                    STATISTICS "Menus"
                    [
                        "One" [ "By kind" kind, "By zone" zone ],
                        "Two" [ "By length" length ],
                    ]
                    """),
            new Sample("W-19", "typeSection", "PROTONAME x\nPROTO_TYPE_DEFINITIONS\n\ninclude greenhouse.fdesc ;\n"),
            new Sample("W-20", "debugFlag", "PROTO_TYPE_DEFINITIONS\nDEBUG\ninclude greenhouse.fdesc ;\n"));

    /** Samples of the format file. Each one is a complete file. */
    static final List<Sample> FORMAT = List.of(
            inStruct("F-01", "fieldStatement", "spare reserved ;"),
            inStruct("F-02", "fieldStatement", "char letter; schar drift; uchar code;"),
            inStruct("F-03", "fieldStatement", "bool1 open; bool8 wet; bool16 dark; bool32 cold;"),
            inStruct("F-04", "fieldStatement", "int2 a; int32 b; int40 c; int48 d; int64 e;"),
            inStruct("F-05", "fieldStatement", "uint1 a; uint32 b; uint40 c; uint48 d;"),
            inStruct("F-06", "fieldStatement", "float32 warmth; float64 warmth_exact;"),
            inStruct("F-07", "fieldStatement", "string label;"),
            inStruct("F-08", "typeArgument", "string(16) label; string(size - 1) rest;"),
            inStruct("F-09", "typeArgument", "string_nl line; string_nl(80) short_line;"),
            inStruct("F-10", "typeArgument", "raw(4) blob; raw(size) more;"),
            inStruct("F-11", "typeArgument", "raw(*) tail;"),
            inStruct("F-12", "fieldStatement", "padding_bits fill;"),
            inStruct("F-13", "attributes", "uint8{ns=255} humidity; int16{ns=-1} drift; uint8{ns=0xff}{q=2} level;"),
            inStruct("F-14", "attributes", "int8{q=0.5:o=-40} a; int8{q=3.5/7} b; int8{o=1e2} c;"),
            inStruct("F-15", "attributes", "int8{tei=on > 0 ? this*2 : this/3 : max=9} a; int8{tef=scale(this)} b;"),
            inStruct("F-16", "attributes", """
                    uint8{d=hex} a; uint8{hex} b; uint8{d=at %02d:%02d o'clock:min=3} c; uint8{q=2:d=%5.1f %%} d;
                    uint8{de=print("%d}", this)} e; uint8{d=} f;
                    """),
            inStruct("F-17", "attributes", "uint8{min=1:max=4}{min=-(3.0/2)*2} a; uint8{max=9} b;"),
            inStruct("F-18", "attributes",
                    "uint16{byte_order=little_endian}{d=hex} a; uint16{ byte_order = big_endian } b;"),
            new Sample("F-19", "aliasDefinition",
                    "alias Degrees int16{q=0.1:o=-40}{min=-40} ;\nalias Title string(20);"),
            new Sample("F-20", "enumDefinition", """
                    enum8 Weather { clear 0 cloudy - rain 0x10 unknown -1 default - }
                    enum3 Empty { } ;
                    """),
            new Sample("F-21", "enumCopy", """
                    enum16 Wide_weather as Weather ;
                    enum8 More_weather expand Weather { hail 40 snow - }
                    """),
            new Sample("F-22", "bitfieldDefinition", """
                    bitfield16 Flags
                    {
                      uint3{d=bin} low; hide uint2 unused; Mode mode; bool1 last;
                      var uint8 twice = low * 2; set twice = twice + 1;
                    }
                    struct S { bitfield8 { uint4 a; uint4 b; } nibbles; }
                    """),
            new Sample("F-23", "inlineStruct", """
                    struct Point { int8 x; int8 y; }
                    struct S { Point corner; struct { Point a; hide struct { int8 z; } deep; } both; }
                    """),
            new Sample("F-24", "printClause", "struct Point print (\"%d,%d\", x, y) { int8 x; int8 y; }"),
            inStruct("F-25", "dimension", "uint8[3] triple; Point[2] corners; uint8{d=hex}[4] codes;"),
            inStruct("F-26", "dimension", "uint8[count] a; uint8[count - 12] b; uint8[count < 36 ? 0 : 16] c;"),
            inStruct("F-27", "dimension", "uint8[*] a; uint8[+] b; Point[ + ] c;"),
            new Sample("F-28", "switchDefinition", """
                    switch By_weather Weather
                    {
                    case Weather::rain : int8 depth; int8 rate;
                    case -4 :
                    case 0x10 : raw(2) both;
                    case "" : case "a: b" : string text;
                    default : spare nothing;
                    }
                    struct S { By_weather(sky) ""; By_weather("fixed") named; switch(sky) { case 1 : int8 a; } int8 b; }
                    """),
            new Sample("F-29", "switchExprDefinition", """
                    switch_expr By_rule { case (a > 10 && b != 0) : int8 x; default : int8 y; }
                    struct S { By_rule chosen; switch_expr { case (a == 1) : case (a == 2) : int8 z; } }
                    """),
            inStruct("F-30", "fieldName", "Point \"\";"),
            new Sample("F-31", "structDeclaration", """
                    enum8 Weather; bitfield16 Flags; struct Point; switch By_weather;
                    """),
            inStruct("F-32", "ifStatement", """
                    if ((size + 20 < 572) && ready || !late) { int8 a; }
                    else if (size == 0) { } else { int8 b; }
                    """),
            inStruct("F-33", "whileStatement", """
                    while (count % 20 < 2**3) { int8 a; }
                    do { int8 b; } while (to_string(b) + "20" != print("%d", 5)) ;
                    """),
            inStruct("F-34", "loopStatement", "loop_size_bytes size + 20 { int8 a; } loop_size_bits 12 { bool1 b; }"),
            inStruct("F-35", "continueStatement", "while (1) { if (a) { continue ; } break ; }"),
            new Sample("F-36", "includeDefinition", """
                    include sensors.fdesc ;
                    include common/base types-2.fdesc;   # comment
                    include "quoted name.fdesc" ;
                    """),
            new Sample("F-37", "byteOrderDefinition", "byte_order big_endian; struct S { byte_order little_endian ; }"),
            new Sample("F-38", "byteOrderDefinition", "byte_order as_host ;"),
            inStruct("F-39", "varStatement", """
                    var string text = "ready"; var float32[2] pair = 1.5;
                    hide var uint32{q=3}{d=the value=0x%04x} n = 23;
                    var Weather sky = Weather::rain;
                    """),
            inStruct("F-40", "setStatement",
                    "set size = 0xa * 3 + 3 ; set part = (size & 0xc) >> 2; set global.seen = 1;"),
            new Sample("F-41", "constDefinition", """
                    const uint16 Station::count = 12;
                    const float64 Math::half::pi = 3.14159 / 2;
                    const string Station::name = string.replace_all("a-b", "-", " ");
                    """),
            inStruct("F-42", "scopedName",
                    "var string s = system::os; if (system::bits == 64) { } set s = system::osbits;"),
            inStruct("F-43", "scopedName", "var string s = shark::plugin_dir;"),
            inStruct("F-44", "binaryOperation", """
                    var int64 r = a ** 2 * b / c % d + e - f << 1 >> 2;
                    var bool8 t = a < b && c <= d || e > f && g >= h || i == j && k != l;
                    var int32 u = ~a & b ^ c | !d; var int32 v = a ? b : c ? d ? 1 : 2 : - -3;
                    var float64 w = .5 + 2. + 1e-3 + 0X1F;
                    """),
            inStruct("F-45", "reference",
                    "if (value != expected.day.value) { } var int8 x = days[2].value + error + note;"),
            new Sample("F-46", "functionDefinition", """
                    function string shorten (in string{ns=0} text, in_out int8 count = 0, out any rest = "")
                    { return text; }
                    function void nothing () { return ; }
                    struct S { call nothing (); call shorten ("a", n + 1); }
                    """),
            inStruct("F-47", "referenceValue", "var int8 a = this_msg; set previous = nil; decoder nil;"),
            inStruct("F-48", "referenceValue", "var string s = print(\"%d%%\", level) + print(\"x\");"),
            inStruct("F-49", "arguments", "var int8 n = to_integer(\"12\", 16) + to_float(to_numeric(to_string(3)));"),
            inStruct("F-50", "arguments", """
                    var int64 n = string.length(s) + string.find(s, "x");
                    var string t = string.substr(s, 1, string::npos) + string.erase(s, 2) + string.insert(s, 0, "y")
                        + string.replace(s, 0, 1, "z") + string.replace_all(s, "a", "b");
                    """),
            inStruct("F-51", "arguments", """
                    var string d = date.get_string_from_days(2000, 12);
                    var string e = date.get_string_from_seconds(2000, 24*60*60);
                    """),
            inStruct("F-52", "arguments", "var string home = getenv(\"GREENHOUSE\");"),
            inStruct("F-53", "namedPosition", "save_position here; goto_position here ;"),
            inStruct("F-54", "movePosition", "move_position_bytes -4; move_position_bits size * 8;"),
            inStruct("F-55", "decoderStatement", """
                    decoder decoder_base64; decoder decoder_utf8; decoder decoder_utf16be; decoder decoder_utf16le;
                    """),
            inStruct("F-56", "decoderStatement",
                    "var string decoder_aes_key = \"0123456789abcdef\"; decoder decoder_aes;"),
            new Sample("F-57", "decoderStatement", """
                    function void unpack (in frame target, in uint32 wanted)
                    { call frame_append_data (target, wanted); }
                    struct S { decoder unpack; int8 a; decoder nil; string{decoder=unpack}(5){d=%s:decoder=unpack} b; }
                    """),
            inStruct("F-58", "callStatement", """
                    call frame_append_data (internal_frame, level);
                    call frame_append_hexa_data (internal_frame, "00 ff");
                    """),
            inStruct("F-59", "fieldStatement", "hide uint8 secret; hide var int8 a = 1; hide struct { int8 x; } s;"),
            inStruct("F-60", "textStatement", """
                    print "a line"; print level; print ("%d", level); print (byte_order); print (output);
                    print (position);
                    print (alias); print (struct); print (enum); print (switch); print all; print (help);
                    print (syntax);
                    debug_print "x"; debug_print (alias); print pinfo.*;
                    """),
            inStruct("F-61", "outputStatement", """
                    output ++ ; output -- ; chat "low"; note level; warning ("%d is low", level);
                    """),
            inStruct("F-62", "textStatement", "error \"broken\"; fatal (\"%s\", reason);"),
            inStruct("F-63", "checkEofDistance", "check_eof_distance_bytes 2; check_eof_distance_bits size * 8;"),
            inStruct("F-64", "reference", "if (pinfo.fd.num > 1 && pinfo.srcport == 7) { set pinfo.fd.num = 2; }"),
            inStruct("F-65", "attributes", """
                    subproto(4) a; insproto(size) b; subproto(8){dissector=eth_no-fcs.v2} c;
                    """));

    /** Not used: this class has only constants. */
    private ConstructSamples() {
    }

    /**
     * Description of one construct.
     *
     * @param id row of the matrix
     * @param rule grammar rule that must recognise the construct
     * @param text content of the file
     */
    record Sample(String id, String rule, String text) {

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
     * Creates a sample whose text is the content of a structure.
     *
     * @param id row of the matrix
     * @param rule grammar rule that must recognise the construct
     * @param content content of the structure
     * @return the sample
     */
    private static Sample inStruct(String id, String rule, String content) {
        return new Sample(id, rule, "struct Sample\n{\n" + content + "\n}\n");
    }
}
