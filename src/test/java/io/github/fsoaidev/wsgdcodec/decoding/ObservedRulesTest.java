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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.fsoaidev.wsgdcodec.api.DescriptionException;
import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.WsgdCodec;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.testing.Message;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Rules that follow the behaviour observed in WSGD, beyond the cases of the comparison (FR-DSC-002, ADR 0031,
 * AMB-21, AMB-23, AMB-25, AMB-34).
 */
class ObservedRulesTest {

    /** Byte order of every description, so that nothing else is reported. */
    private static final String ORDER = "byte_order big_endian; ";

    /**
     * Any word can name a field, a variable and their use in an expression. The documentation forbids these ones.
     *
     * @param name the name
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "alias", "any", "bitfield", "bitfield8", "break", "call", "case", "const", "continue", "default", "do", "else",
        "enum", "enum8", "function", "global", "hide", "if", "int8", "loop_size_bits", "loop_size_bytes", "return",
        "set", "string", "switch_expr", "this", "uint8", "var", "void", "while"
    })
    void acceptsKeywordsAsNames(String name) {
        WsgdCodec codec = Message.codec(ORDER + "struct Body { uint8 " + name + "; if (" + name
                + " == 1) { uint8 x; } set " + name + " = 4; var uint8 v = 2 * " + name + "; }");
        assertEquals(name + "=1, x=5, v=8", Message.decode(codec, "01 05"));
        assertEquals("0105 | ", Message.encode(codec, name + "=1, x=5"));
        assertEquals(DiagnosticCode.DISCOURAGED_NAME, codec.loadDiagnostics().kept().getFirst().code());
        assertEquals(1, codec.loadDiagnostics().warningCount());
        WsgdCodec variable = Message.codec(ORDER + "struct Body { var uint8 " + name + " = 3; uint8 a; }");
        assertEquals(name + "=3, a=9", Message.decode(variable, "09"));
        assertEquals(1, variable.loadDiagnostics().warningCount());
    }

    /** The commands can name a field, as before, without any remark. */
    @Test
    void acceptsCommandsAsNames() {
        WsgdCodec codec = Message.codec(ORDER
                + "struct Body { uint8 note; uint8 output; uint8 byte_order; uint8 in; }");
        assertEquals("", Message.show(codec.loadDiagnostics()));
        assertEquals("note=1, output=2, byte_order=3, in=4", Message.decode(codec, "01 02 03 04"));
    }

    /**
     * These words cannot name a field.
     *
     * @param name the name
     */
    @ParameterizedTest
    @ValueSource(strings = {"struct", "switch", "include"})
    void refusesTheOthers(String name) {
        assertEquals(ErrorCode.SYNTAX_ERROR, assertThrows(DescriptionException.class,
                () -> Message.codec(ORDER + "struct Body { uint8 " + name + "; }")).code());
    }

    /** A structure named as the global data does not hide its own fields. */
    @Test
    void keepsTheFieldsOfAStructureNamedGlobal() {
        WsgdCodec codec = Message.codec(ORDER
                + "struct Body { struct { uint8 count; } global; if (count == 5) { uint8 x; } }");
        assertEquals("global.count=5, x=7", Message.decode(codec, "05 07"));
    }

    /**
     * An alias can name an array. Its dimensions come first, and change the fastest (AMB-34).
     *
     * @param content content of the main type
     * @param message its bytes
     * @param expected its values
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            Pair p; uint8 z;                       | 01 02 03          | p[0]=1, p[1]=2, z=3
            Pair[2] p;                             | 01 02 03 04       | p[0][0]=1, p[1][0]=2, p[0][1]=3, p[1][1]=4
            Grid g; if (g[1][2] == 6) { uint8 z; } | 01 02 03 04 05 06 07 \
            | g[0][0]=1, g[1][0]=2, g[0][1]=3, g[1][1]=4, g[0][2]=5, g[1][2]=6, z=7
            Points p;                              | 01 02            | p[0].x=1, p[1].x=2
            Pair{q=3} p;                           | 01 02            | p[0]=3, p[1]=6
            uint8 n; var Pair p = n + 1; uint8 z;  | 04 09            | n=4, p[0]=5, p[1]=5, z=9
            """)
    void readsAnAliasOfAnArray(String content, String message, String expected) {
        WsgdCodec codec = Message.codec(ORDER + "alias Pair uint8[2]; alias Grid Pair[3];"
                + " struct Point { uint8 x; } alias Points Point[2]; struct Body { " + content + " }");
        assertEquals("", Message.show(codec.loadDiagnostics()));
        var result = codec.decode(Message.bytes(message));
        assertEquals(expected + " | ", Message.show(result));
        assertEquals(message.replace(" ", "") + " | ", Message.encode(codec, result.values()));
    }

    /** Aliases of aliases cannot give any number of dimensions (QR-SEC-002). */
    @Test
    void limitsTheDimensionsOfAliases() {
        String text = ORDER + "alias A uint8[1]; alias B A[1]; alias C B[1]; struct Body { C c; }";
        CodecOptions options = CodecOptions.defaults();
        assertEquals("c[0][0][0]=5",
                Message.decode(Message.codec(text, options.withLimit(Limit.TEXT_NESTING, 3)), "05"));
        assertEquals(Optional.of(Limit.TEXT_NESTING), assertThrows(DescriptionException.class,
                () -> Message.codec(text, options.withLimit(Limit.TEXT_NESTING, 2))).limit());
    }

    /** A display goes on up to the brace, whatever it holds. What precedes it still applies. */
    @Test
    void endsADisplayAtTheBrace() {
        WsgdCodec codec = Message.codec(ORDER + "struct Body { uint8{q=2:d=a:max=5:ns=1}{max=9} a; }");
        assertEquals("a=2 | ", Message.show(codec.decode(Message.bytes("01"))));
        assertEquals("a=10 | VALUE_OUT_OF_RANGE a@0", Message.show(codec.decode(Message.bytes("05"))));
    }

    /** A member of an enum can have a sign. */
    @Test
    void acceptsAPlusInAnEnum() {
        WsgdCodec codec = Message.codec(ORDER
                + "enum8 Level { low -1 high +2 top - } struct Body { Level a; Level b; }");
        assertEquals("a='high', b='top'", Message.decode(codec, "02 03"));
    }
}
