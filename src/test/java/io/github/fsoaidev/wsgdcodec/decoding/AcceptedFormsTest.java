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
package io.github.fsoaidev.wsgdcodec.decoding;

import io.github.fsoaidev.wsgdcodec.api.DecodeException;
import io.github.fsoaidev.wsgdcodec.api.DescriptionException;
import io.github.fsoaidev.wsgdcodec.api.DescriptionSources;
import io.github.fsoaidev.wsgdcodec.api.EncodeException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Forms that WSGD accepts, and rules that it follows, seen in Wireshark for version 0.5.0 (ADR 0031).
 */
class AcceptedFormsTest {

    /** Settings of a protocol with global data. */
    private static final String GLOBALS = "MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Body\n"
            + "GLOBAL_DATA_TYPE Shared\nPROTO_TYPE_DEFINITIONS byte_order big_endian; struct Header { uint8 kind; }\n";

    /**
     * Checks a message in both directions.
     *
     * @param codec the codec
     * @param message its bytes
     * @param expected its values, then the diagnostics
     */
    private static void check(WsgdCodec codec, String message, String expected) {
        var result = codec.decode(Message.bytes(message));
        assertEquals(expected, Message.show(result));
        assertEquals(message.replace(" ", ""), Message.encode(codec, result.values()).split(" ")[0]);
    }

    /**
     * {@code print} accepts these words as names, and has no effect (F-60).
     *
     * @param word the word
     */
    @ParameterizedTest
    @ValueSource(strings = {"struct", "switch", "enum"})
    void ignoresThePrintOfAWord(String word) {
        WsgdCodec codec = Message.codec("struct Body { uint8 a; print " + word + "; uint8 b; }");
        assertEquals("IGNORED_CONSTRUCT@-", Message.show(codec.loadDiagnostics()));
        check(codec, "0102", "a=1, b=2 | ");
    }

    /**
     * A definition gives the values wanted, in both directions, without any diagnostic when it is loaded.
     *
     * @param definitions the definitions
     * @param message the bytes
     * @param expected the values, then the diagnostics
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            alias Pair uint8[2]; struct Body { Pair[3] v_a; } | 01 02 03 04 05 06 \
            | v_a[0][0]=1, v_a[1][0]=2, v_a[0][1]=3, v_a[1][1]=4, v_a[0][2]=5, v_a[1][2]=6
            alias A Late; struct Late { uint8 x; } struct Body { A a; } | 07 | a.x=7
            alias A B; alias B C[2]; alias C uint8; struct Body { A a; } | 0708 | a[0]=7, a[1]=8
            alias A Late; enum8 Late { one 1 } struct Body { A a; } | 01 | a='one'
            enum8 E { 1st 1 2_ 2 } struct Body { E a; E b; if (a == E::1st) { uint8 c; } } | 010203 \
            | a='1st', b='2_', c=3
            enum8 E { 0x1g 1 1e5x 2 } struct Body { E a; E b; } | 0102 | a='0x1g', b='1e5x'
            enum8 E { 1st 1 } struct Body { E a; switch (a) { case E::1st : uint8 b; } } | 0102 | a='1st', b=2
            enum8 E { 1st 1 } switch S E { case 1st : uint8 b; } struct Body { E a; S(a) ""; } | 0102 | a='1st', b=2
            bitfield16 B { bool8 a; uint8 b; } struct Body { B x; } | 02 01 | x.a=true, x.b=2
            enum8 K { a 1 } const int64 K::a = 2; struct Body { var int64 v_r = K::a; uint8 z; } | 05 | v_r=1, z=5
            enum8 K { a 1 } const int64 K::a = 2; const int64 c::d = K::a; struct Body { var int64 v = c::d; uint8 z; }\
            | 05 | v=1, z=5
            struct Body { string(1){ns="A"} v_a; if (v_a == "A") { uint8 v_in; } } | 4105 | v_a=null, v_in=5
            """)
    void acceptsTheForm(String definitions, String message, String expected) {
        WsgdCodec codec = Message.codec("byte_order big_endian;\n" + definitions);
        assertEquals("", Message.show(codec.loadDiagnostics()));
        check(codec, message, expected + " | ");
    }

    /** A number is never the name of a member, hexadecimal ones included (AMB-63). */
    @ParameterizedTest
    @ValueSource(strings = {"12", "0x1f", "1e5", "010"})
    void refusesANumberAsTheNameOfAMember(String name) {
        assertEquals(ErrorCode.SYNTAX_ERROR, assertThrows(DescriptionException.class,
                () -> Message.codec("enum8 E { " + name + " 1 } struct Body { E a; }")).code());
    }

    /**
     * The first {@code default} wins, and the second one is reported once (AMB-56).
     *
     * @param content the switch
     */
    @ParameterizedTest
    @ValueSource(strings = {"switch (k) { default : uint8 c; default : uint8 d; }",
        "switch_expr { default : uint8 c; default : uint8 d; }"})
    void choosesTheFirstDefault(String content) {
        WsgdCodec codec = Message.body("big", "uint8 k; " + content);
        assertEquals("IGNORED_SPECIFICATION@-", Message.show(codec.loadDiagnostics()));
        check(codec, "0205", "k=2, c=5 | ");
    }

    /**
     * In a bitfield, an enum is read without a sign, so a negative member is never found there (AMB-38).
     */
    @Test
    void readsAMemberOfABitfieldWithoutASign() {
        WsgdCodec codec = Message.codec("enum4 E { minus -1 one 1 } bitfield8 B { E v_low; E v_high; }"
                + " struct Body { B b; }");
        check(codec, "f1", "b.v_low='one', b.v_high=15 | UNKNOWN_ENUM_VALUE b.v_high@0");
        assertEquals(ErrorCode.VALUE_DOES_NOT_FIT, assertThrows(EncodeException.class,
                () -> Message.encode(codec, "b.v_low='one', b.v_high='minus'")).code());
        // Outside a bitfield, nothing changes.
        check(Message.codec("enum8 E { minus -1 } struct Body { E e; }"), "ff", "e='minus' | ");
    }

    /**
     * The global data can hold structures of variables, at any depth (AMB-67).
     *
     * @param definitions the global data
     * @param content content of the main type
     * @param expected the values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            struct In { var int64 count = 5; } struct Shared { In v_in; } \
            | var int64 a = global.v_in.count; set global.v_in.count = 4; var int64 b = global.v_in.count; | a=5, b=4
            struct In { var int64 n = 1; } struct Mid { In x; var int64 n = 2; } struct Shared { Mid m; Mid o; } \
            | var int64 a = global.o.x.n; var int64 b = global.m.n; | a=1, b=2
            struct In { var int64 n = 1; } alias Two In[2]; struct Shared { Two t; } \
            | set global.t[1].n = 7; var int64 a = global.t[0].n; var int64 b = global.t[1].n; | a=1, b=7
            struct Shared { struct { var int64 n = 3; } s; } | var int64 a = global.s.n; | a=3
            """)
    void readsStructuresOfGlobalVariables(String definitions, String content, String expected) {
        WsgdCodec codec = Message.load(GLOBALS + definitions + " struct Body { " + content + " uint8 z; }",
                CodecOptions.defaults());
        // Twice: each message starts with the first values.
        for (int message = 0; message < 2; message++) {
            check(codec, "09", expected + ", z=9 | ");
        }
    }

    /**
     * The global data hold nothing that a message would have to give.
     *
     * @param definitions the global data
     */
    @ParameterizedTest
    @ValueSource(strings = {"struct Shared { uint8 a; }", "struct In { uint8 a; } struct Shared { In v; }",
        "struct In { var int8 a = 1; } struct Shared { In \"\"; }", "bitfield8 In { } struct Shared { In v; }",
        "struct Shared { struct { byte_order big_endian; } v; }", "struct Shared { set a = 1; }"})
    void refusesFieldsInTheGlobalData(String definitions) {
        assertEquals(ErrorCode.INVALID_DEFINITION, assertThrows(DescriptionException.class,
                () -> Message.load(GLOBALS + definitions + " struct Body { }", CodecOptions.defaults())).code());
    }

    /** Global data that hold themselves are stopped by the limits (QR-SEC-002). */
    @Test
    void limitsGlobalDataThatHoldThemselves() {
        WsgdCodec codec = Message.load(GLOBALS + "struct Shared { Shared v; } struct Body { uint8 a; }",
                CodecOptions.defaults());
        assertEquals(ErrorCode.LIMIT_EXCEEDED, assertThrows(DecodeException.class,
                () -> codec.decode(Message.bytes("01"))).code());
    }

    /**
     * Writes a chain of aliases: {@code A0} names the end of the chain, {@code A1} names {@code A0}, and so on.
     *
     * @param count number of aliases
     * @param end what the first one names
     * @param isReversed true to write each alias before the one that it names (AMB-64)
     * @return the definitions
     */
    private static String chain(int count, String end, boolean isReversed) {
        List<String> lines = new ArrayList<>();
        for (int rank = 0; rank < count; rank++) {
            lines.add("alias A" + rank + " " + (rank == 0 ? end : "A" + (rank - 1)) + ";\n");
        }
        return String.join("", isReversed ? lines.reversed() : lines);
    }

    /**
     * A chain of aliases has no limit of its own, and does not use the stack, in both orders (QR-SEC-002, QR-REL-001,
     * TH-01, CWE-674). It is used by a field, by the header and by the main type.
     *
     * @param count number of aliases
     */
    @ParameterizedTest
    @ValueSource(ints = {200, 201, 20_000})
    void loadsAnyChainOfAliases(int count) {
        String last = "A" + (count - 1);
        String type = "struct Late { uint8 kind; }\n";
        for (String chain : new String[] {type + chain(count, "Late", false), chain(count, "Late", true) + type}) {
            check(Message.codec(chain + "struct Body { " + last + " a; }"), "05", "a.kind=5 | ");
            String settings = "MSG_HEADER_TYPE " + last + "\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE " + last
                    + "\nPROTO_TYPE_DEFINITIONS\n";
            check(Message.load(settings + chain, CodecOptions.defaults()), "05", "kind=5 | ");
        }
    }

    /**
     * A chain that leads back to itself, or to nothing, is refused at load in both orders (AMB-64, CWE-674).
     *
     * @param count number of aliases
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 200, 201, 20_000})
    void refusesAnyCycleOfAliases(int count) {
        String last = "A" + (count - 1);
        for (boolean isReversed : new boolean[] {false, true}) {
            assertEquals(ErrorCode.INVALID_DEFINITION, assertThrows(DescriptionException.class,
                    () -> Message.codec(chain(count, last, isReversed) + "struct Body { }")).code());
            assertEquals(ErrorCode.UNDEFINED_NAME, assertThrows(DescriptionException.class,
                    () -> Message.codec(chain(count, "Nowhere", isReversed) + "struct Body { }")).code());
        }
    }

    /**
     * A text can stand on several lines. It keeps the ends of lines, and the blanks that follow them (AMB-24).
     *
     * @param end end of a line
     */
    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n"})
    void readsATextOnSeveralLines(String end) {
        for (String quote : new String[] {"\"", "'"}) {
            WsgdCodec codec = Message.codec("struct Body { var string v_r = " + quote + "a" + end + "  b" + quote
                    + "; uint8 z; }");
            check(codec, "63", "v_r='a" + end + "  b', z=99 | ");
        }
    }

    /**
     * A backslash separates the folders of a path, and does not lead out of the root folder (AMB-18, TH-04,
     * QR-SEC-004).
     *
     * @param folder the folder of the test
     * @throws IOException if the files cannot be created
     */
    @Test
    void readsPathsWithBackslashes(@TempDir Path folder) throws IOException {
        Path root = Files.createDirectories(folder.resolve("root"));
        Files.createDirectories(root.resolve("sub"));
        Files.writeString(root.resolve("sub/b.fdesc"), "struct Body { uint8 a; }");
        Files.writeString(folder.resolve("x"), "struct Body { uint8 a; }");
        String start = "MSG_HEADER_TYPE Header\nMSG_ID_FIELD_NAME kind\nMSG_MAIN_TYPE Body\n"
                + "PROTO_TYPE_DEFINITIONS\nstruct Header { uint8 kind; }\n";
        Files.writeString(root.resolve("a.wsgd"), start + "include sub\\b.fdesc;\n");
        assertEquals("a=5", Message.decode(WsgdCodec.load(DescriptionSources.ofDirectory(root), "a.wsgd",
                CodecOptions.defaults()), "05"));
        for (String path : new String[] {"..\\x", "a\\..\\..\\x", "\\x", "C:\\x", "\\\\server\\x", "..\\/x",
                "sub\\../..\\x", "C:x", "x\\..\\C:\\x"}) {
            Files.writeString(root.resolve("a.wsgd"), start + "include " + path + ";\n");
            assertEquals(ErrorCode.INCLUDE_REFUSED, assertThrows(DescriptionException.class, () -> WsgdCodec.load(
                    DescriptionSources.ofDirectory(root), "a.wsgd", CodecOptions.defaults())).code(), path);
        }
    }
}
