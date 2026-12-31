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

import static io.github.fsoaidev.wsgdcodec.api.ErrorCode.ARITHMETIC_OVERFLOW;
import static io.github.fsoaidev.wsgdcodec.api.ErrorCode.DUPLICATE_NAME;
import static io.github.fsoaidev.wsgdcodec.api.ErrorCode.INVALID_DEFINITION;
import static io.github.fsoaidev.wsgdcodec.api.ErrorCode.INVALID_NO_STATEMENT;
import static io.github.fsoaidev.wsgdcodec.api.ErrorCode.SYNTAX_ERROR;
import static io.github.fsoaidev.wsgdcodec.api.ErrorCode.UNDEFINED_NAME;
import static io.github.fsoaidev.wsgdcodec.api.ErrorCode.UNSUPPORTED_BYTE_ORDER;
import static io.github.fsoaidev.wsgdcodec.internal.loader.Sample.withContent;
import static io.github.fsoaidev.wsgdcodec.internal.loader.Sample.withDefinitions;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.spi.DescriptionSource;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;

/**
 * Each fault of a description fails at load, with its code and its place (FR-DSC-003, FR-DSC-004, FR-DSC-010,
 * FR-DIA-003, QR-SEC-005, AMB-04).
 */
class DescriptionFaultsTest {

    /** Marks the place that the error must give. Removed before loading. */
    private static final String MARK = "»";

    /** Faults of the format file. */
    static final List<Fault> FORMAT = List.of(
            new Fault(UNDEFINED_NAME, "type of a field", withContent("»Missing a;")),
            new Fault(UNDEFINED_NAME, "type used before its definition",
                    withDefinitions("struct A { »Late a; } struct Late { }")),
            new Fault(UNDEFINED_NAME, "type declared only", withDefinitions("struct Late; struct A { »Late a; }")),
            new Fault(INVALID_DEFINITION, "alias of itself", withDefinitions("alias Self »Self;")),
            new Fault(INVALID_DEFINITION, "aliases of each other",
                    withDefinitions("alias One »Two; alias Two One;")),
            new Fault(UNDEFINED_NAME, "alias of an alias of nothing",
                    withDefinitions("alias One Two; alias Two »Nowhere;")),
            new Fault(DUPLICATE_NAME, "two aliases that wait", withDefinitions("alias One Late; »alias One Late;")),
            new Fault(DUPLICATE_NAME, "type named as an alias that waits",
                    withDefinitions("alias One Late; »struct One { } struct Late { }")),
            new Fault(UNDEFINED_NAME, "base of an enum", withDefinitions("»enum8 A as Missing;")),
            new Fault(UNDEFINED_NAME, "base declared only", withDefinitions("enum8 Late;\n»enum8 A as Late;")),
            new Fault(UNDEFINED_NAME, "type of a constant", withDefinitions("»const Missing A::b = 1;")),
            new Fault(UNDEFINED_NAME, "return type", withDefinitions("»function Missing f () { return 1; }")),
            new Fault(UNDEFINED_NAME, "field in an expression", withContent("var int8 a = 1 + »missing;")),
            new Fault(UNDEFINED_NAME, "part of a field", withContent("var int8 a = »header.missing;")),
            new Fault(UNDEFINED_NAME, "part of an element", withContent("var int8 a = »this.missing;")),
            new Fault(UNDEFINED_NAME, "target of set", withContent("set »missing = 1;")),
            new Fault(UNDEFINED_NAME, "index", withContent("Point[2] p; set p[»missing].x = 1;")),
            new Fault(UNDEFINED_NAME, "constant", withContent("var int8 a = »Missing::one;")),
            new Fault(UNDEFINED_NAME, "member of an enum", withContent("var int8 a = »Weather::missing;")),
            new Fault(UNDEFINED_NAME, "member of a struct", withContent("var int8 a = »Point::x;")),
            new Fault(UNDEFINED_NAME, "constant defined later",
                    withDefinitions("const int8 A::a = »A::b; const int8 A::b = 1;")),
            new Fault(UNDEFINED_NAME, "system constant", withContent("var int8 a = »system::missing;")),
            new Fault(UNDEFINED_NAME, "function", withContent("var int8 a = »missing(1);")),
            new Fault(UNDEFINED_NAME, "function called", withContent("call »missing();")),
            new Fault(UNDEFINED_NAME, "decoder", withContent("»decoder missing;")),
            new Fault(UNDEFINED_NAME, "decoder of a type", withContent("string{»decoder=missing} a;")),
            new Fault(UNDEFINED_NAME, "position", withContent("»goto_position missing;")),
            new Fault(UNDEFINED_NAME, "global without global data", withContent("set »global.count = 1;")),
            new Fault(UNDEFINED_NAME, "case", withContent("switch(count) { case »Weather::missing : }")),
            new Fault(DUPLICATE_NAME, "struct", withDefinitions("»struct Point { }")),
            new Fault(DUPLICATE_NAME, "alias and enum", withDefinitions("»alias Weather int8;")),
            new Fault(DUPLICATE_NAME, "basic type", withDefinitions("»struct uint8 { }")),
            new Fault(DUPLICATE_NAME, "declaration of a basic type", withDefinitions("»struct string;")),
            new Fault(DUPLICATE_NAME, "void", withDefinitions("»struct void { }")),
            new Fault(DUPLICATE_NAME, "type of parameters", withDefinitions("»struct frame { }")),
            new Fault(DUPLICATE_NAME, "constant", withDefinitions("const int8 A::b = 1;\n»const int8 A::b = 2;")),
            new Fault(DUPLICATE_NAME, "built-in constant", withDefinitions("»const int8 system::os = 1;")),
            new Fault(DUPLICATE_NAME, "built-in result", withDefinitions("»const int8 string::npos = 1;")),
            new Fault(DUPLICATE_NAME, "function", withDefinitions("function void f () { }\n»function void f () { }")),
            new Fault(DUPLICATE_NAME, "built-in function", withDefinitions("»function void getenv () { }")),
            new Fault(DUPLICATE_NAME, "built-in decoder", withDefinitions("»function void decoder_utf8 () { }")),
            new Fault(DUPLICATE_NAME, "parameter", withDefinitions("function void f (in int8 a, »in int8 a) { }")),
            new Fault(INVALID_DEFINITION, "whole array in a set", withContent("uint8[2] a; »set a = 1;")),
            new Fault(INVALID_NO_STATEMENT, "text", withContent("string{»ns=1} a;")),
            new Fault(INVALID_NO_STATEMENT, "quoted", withContent("uint8{»ns=\"1\"} a;")),
            new Fault(INVALID_DEFINITION, "octal", withContent("var int8 a = »09;")),
            new Fault(INVALID_DEFINITION, "negative octal", withContent("var int8 a = »-018;")),
            new Fault(INVALID_DEFINITION, "decimal octal", withContent("var float64 a = »010.5;")),
            new Fault(INVALID_DEFINITION, "octal exponent", withContent("var float64 a = »01e3;")),
            new Fault(INVALID_DEFINITION, "octal member", withDefinitions("enum8 A { »one 08 }")),
            new Fault(UNDEFINED_NAME, "member without its enum", withContent("switch(count) { case »rain : }")),
            new Fault(UNDEFINED_NAME, "member of the enum of a switch",
                    withDefinitions("switch A Weather { case »missing : }")),
            new Fault(UNDEFINED_NAME, "member of a type that is no enum",
                    withDefinitions("switch A Point { case »x : }")),
            new Fault(INVALID_NO_STATEMENT, "skipped", withContent("spare{»ns=1} a;")),
            new Fault(INVALID_DEFINITION, "quantum of a boolean", withContent("bool8{»q=2} a;")),
            new Fault(INVALID_DEFINITION, "offset of an enum", withContent("Weather{»o=2} a;")),
            new Fault(INVALID_DEFINITION, "offset of a struct", withContent("Point{»o=2} a;")),
            new Fault(INVALID_DEFINITION, "quantum of padding", withContent("padding_bits{»q=2} a;")),
            new Fault(INVALID_DEFINITION, "zero quantum", withContent("uint8{»q=0} a;")),
            new Fault(INVALID_DEFINITION, "zero decimal quantum", withContent("uint8{»q=-0.0} a;")),
            new Fault(INVALID_DEFINITION, "quantum of a text", withContent("string{»q=2} a;")),
            new Fault(INVALID_DEFINITION, "quantum with a field", withContent("uint8{q=2*»count} a;")),
            new Fault(INVALID_DEFINITION, "range with a field", withContent("uint8{max=»this} a;")),
            new Fault(INVALID_DEFINITION, "quantum given twice", withContent("uint8{q=2}{»q=3} a;")),
            new Fault(INVALID_DEFINITION, "bound given twice", withContent("uint8{min=2:»min=3} a;")),
            new Fault(INVALID_DEFINITION, "unknown specification", withContent("uint8{»quantum=2} a;")),
            new Fault(INVALID_DEFINITION, "unknown byte order", withContent("uint16{»byte_order=middle} a;")),
            new Fault(INVALID_DEFINITION, "constant with a field",
                    withDefinitions("struct A { int8 z; }\nconst int8 B::b = 1 + »z;")),
            new Fault(INVALID_DEFINITION, "constant with a field after a choice",
                    withDefinitions("const int8 B::b = 1 ? 2 : »x;")),
            new Fault(INVALID_DEFINITION, "constant with a field in a condition",
                    withDefinitions("const int8 B::b = »x ? 1 : 2;")),
            new Fault(INVALID_DEFINITION, "constant with a field in a choice",
                    withDefinitions("const int8 B::b = 1 ? »x : 2;")),
            new Fault(INVALID_DEFINITION, "constant with a field in a call",
                    withDefinitions("const int8 B::b = to_integer(»x);")),
            new Fault(INVALID_DEFINITION, "constant with a signed field",
                    withDefinitions("const int8 B::b = !»x;")),
            new Fault(INVALID_DEFINITION, "other byte order",
                    withDefinitions("byte_order big_endian; »byte_order little_endian;")),
            new Fault(INVALID_DEFINITION, "constant of a struct", withDefinitions("»const Point A::b = 1;")),
            new Fault(INVALID_DEFINITION, "enum too large", withDefinitions("»enum33 A { }")),
            new Fault(INVALID_DEFINITION, "enum without size", withDefinitions("»enum0 A { }")),
            new Fault(INVALID_DEFINITION, "size far too large", withDefinitions("»enum99999999999 A { }")),
            new Fault(INVALID_DEFINITION, "copy of a struct", withDefinitions("»enum8 A as Point;")),
            new Fault(INVALID_DEFINITION, "size of a bitfield", withDefinitions("»bitfield12 A { }")),
            new Fault(INVALID_DEFINITION, "size of an inline bitfield", withContent("»bitfield40 { } a;")),
            new Fault(INVALID_DEFINITION, "too many members",
                    withDefinitions("bitfield8 A { uint7 a; bool1 b; »uint1 c; }")),
            new Fault(INVALID_DEFINITION, "signed member", withDefinitions("bitfield8 A { »int4 a; }")),
            new Fault(INVALID_DEFINITION, "wide boolean member", withDefinitions("bitfield32 A { »bool16 a; }")),
            new Fault(INVALID_DEFINITION, "struct member", withDefinitions("bitfield16 A { »Point a; }")),
            new Fault(INVALID_DEFINITION, "array member", withDefinitions("bitfield8 A { »uint1[2] a; }")),
            new Fault(INVALID_DEFINITION, "command in a bitfield",
                    withDefinitions("bitfield8 A { »byte_order big_endian; }")),
            new Fault(INVALID_DEFINITION, "other than declared", withDefinitions("enum8 A;\n»enum16 A { }")),
            new Fault(INVALID_DEFINITION, "declared again otherwise", withDefinitions("struct A { }\n»switch A;")),
            new Fault(INVALID_DEFINITION, "raw without size", withContent("»raw a;")),
            new Fault(INVALID_DEFINITION, "size of an integer", withContent("uint8»(3) a;")),
            new Fault(INVALID_DEFINITION, "second size",
                    withDefinitions("alias Title string(3); struct A { Title»(4) a; }")),
            new Fault(INVALID_DEFINITION, "open text", withContent("string»(*) a;")),
            new Fault(INVALID_DEFINITION, "negative size", withContent("raw»(-1) a;")),
            new Fault(INVALID_DEFINITION, "negative dimension", withContent("uint8»[-1] a;")),
            new Fault(INVALID_DEFINITION, "constant of an array",
                    withDefinitions("alias A uint8[2];\n»const A Some::one = 1;")),
            new Fault(INVALID_DEFINITION, "enum that copies an array",
                    withDefinitions("enum8 A { a 1 } alias B A[2];\n»enum8 C as B;")),
            new Fault(INVALID_DEFINITION, "bitfield member that is an array",
                    withDefinitions("alias A uint1[2]; bitfield8 B { »A a; }")),
            new Fault(INVALID_DEFINITION, "variable of a struct", withContent("var »Point a = 1;")),
            new Fault(INVALID_DEFINITION, "variable of bytes", withContent("var »raw(3) a = 1;")),
            new Fault(INVALID_DEFINITION, "skipped variable", withContent("var »spare a = 1;")),
            new Fault(INVALID_DEFINITION, "open variable", withContent("var »int8[*] a = 1;")),
            new Fault(INVALID_DEFINITION, "value for conditions",
                    withDefinitions("switch_expr A { }\nstruct B { »A(1) a; }")),
            new Fault(INVALID_DEFINITION, "switch without value", withDefinitions("switch A { }\nstruct B { »A a; }")),
            new Fault(INVALID_DEFINITION, "alias of a switch without value",
                    withDefinitions("switch A { } alias C A;\nstruct B { »C a; }")),
            new Fault(INVALID_DEFINITION, "return in a type", withContent("»return;")),
            new Fault(INVALID_DEFINITION, "return without value", withDefinitions("function int8 f () { »return; }")),
            new Fault(INVALID_DEFINITION, "return with a value",
                    withDefinitions("function void f () { if (1) { »return 1; } }")),
            new Fault(INVALID_DEFINITION, "missing default value",
                    withDefinitions("function void f (in int8 a = 1, »in int8 b) { }")),
            new Fault(INVALID_DEFINITION, "index of a function", withContent("Point[2] p; var int8 a = »p[0].x(1);")),
            new Fault(UNDEFINED_NAME, "global alone", withContent("var int8 a = »global;")),
            new Fault(INVALID_DEFINITION, "number too large", withContent("var float64 a = »1e999;")),
            new Fault(UNSUPPORTED_BYTE_ORDER, "partial bytes", withContent("uint12{»byte_order=little_endian} a;")),
            new Fault(UNSUPPORTED_BYTE_ORDER, "alias of partial bytes",
                    withDefinitions("alias A uint12;\nalias B A{»byte_order=little_endian};")),
            new Fault(UNSUPPORTED_BYTE_ORDER, "enum of partial bytes",
                    withDefinitions("enum9 A { }\nalias B A{»byte_order=little_endian};")),
            new Fault(ARITHMETIC_OVERFLOW, "integer", withContent("var int64 a = »9223372036854775808;")),
            new Fault(ARITHMETIC_OVERFLOW, "negative integer", withContent("var int64 a = »-9223372036854775809;")),
            new Fault(ARITHMETIC_OVERFLOW, "hexadecimal", withContent("var int64 a = »0x8000000000000000;")),
            new Fault(ARITHMETIC_OVERFLOW, "very long", withContent("var int64 a = »123456789012345678901234567890;")),
            new Fault(ARITHMETIC_OVERFLOW, "enum", withDefinitions("enum8 A { a 9223372036854775807 »b - }")),
            new Fault(SYNTAX_ERROR, "syntax", withContent("int8 a »int8 b;")));

    /** Faults of the settings. */
    static final List<Fault> SETTINGS = List.of(
            new Fault(INVALID_DEFINITION, "no header",
                    """
                    »MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    """),
            new Fault(INVALID_DEFINITION, "no identifier",
                    """
                    »MSG_HEADER_TYPE Header
                    MSG_MAIN_TYPE Body
                    """),
            new Fault(INVALID_DEFINITION, "no main type",
                    """
                    »MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    """),
            new Fault(INVALID_DEFINITION, "only one side",
                    """
                    »MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_FROM_MAIN_TYPE Body
                    """),
            new Fault(INVALID_DEFINITION, "only the other side",
                    """
                    »MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_TO_MAIN_TYPE Body
                    """),
            new Fault(INVALID_DEFINITION, "both forms",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE »Body
                    MSG_TO_MAIN_TYPE Body
                    """),
            new Fault(INVALID_DEFINITION, "setting given twice",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    »MSG_MAIN_TYPE Body
                    """),
            new Fault(INVALID_DEFINITION, "header with a value",
                    """
                    MSG_HEADER_TYPE »Header(1)
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    """),
            new Fault(INVALID_DEFINITION, "header of a wrong type",
                    """
                    MSG_HEADER_TYPE »Weather
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    """),
            new Fault(INVALID_DEFINITION, "identifier not a field",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME »kind + 1
                    MSG_MAIN_TYPE Body
                    """),
            new Fault(INVALID_DEFINITION, "calculated length",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    MSG_HEADER_LENGTH »1 + 1
                    """),
            new Fault(INVALID_DEFINITION, "negative length",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    MSG_TRAILER_LENGTH »-1
                    """),
            new Fault(INVALID_DEFINITION, "main type with a value",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE »Body(kind)
                    """),
            new Fault(INVALID_DEFINITION, "main type of a wrong type",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE »uint8
                    """),
            new Fault(INVALID_DEFINITION, "main type that is an array",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE »Points
                    """),
            new Fault(INVALID_DEFINITION, "header that is an array",
                    """
                    MSG_HEADER_TYPE »Points
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    """),
            new Fault(INVALID_DEFINITION, "global data of a wrong type",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    GLOBAL_DATA_TYPE »Weather
                    """),
            new Fault(INVALID_DEFINITION, "global data that are an array",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    GLOBAL_DATA_TYPE »Points
                    """),
            new Fault(UNDEFINED_NAME, "header",
                    """
                    MSG_HEADER_TYPE »Missing
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    """),
            new Fault(UNDEFINED_NAME, "identifier",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME »missing
                    MSG_MAIN_TYPE Body
                    """),
            new Fault(UNDEFINED_NAME, "identifier outside the header",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME »x
                    MSG_MAIN_TYPE Body
                    """),
            new Fault(UNDEFINED_NAME, "length",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    MSG_TOTAL_LENGTH 2 + »x
                    """),
            new Fault(UNDEFINED_NAME, "value of the main type",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body(»x)
                    """),
            new Fault(UNDEFINED_NAME, "index of a header field", """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind[»x]
                    MSG_MAIN_TYPE Body
                    """),
            new Fault(INVALID_DEFINITION, "main type without value", """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE »By_kind
                    """),
            new Fault(UNDEFINED_NAME, "main type",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE »Missing
                    """),
            new Fault(UNDEFINED_NAME, "global data",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    GLOBAL_DATA_TYPE »Missing
                    """),
            new Fault(SYNTAX_ERROR, "value of a setting",
                    """
                    MSG_HEADER_TYPE Header
                    MSG_ID_FIELD_NAME kind
                    MSG_MAIN_TYPE Body
                    MSG_TOTAL_LENGTH 2 +»
                    """));

    /**
     * Wrong description.
     *
     * @param code expected code
     * @param name what is wrong
     * @param text text with the mark
     */
    record Fault(ErrorCode code, String name, String text) {

        /**
         * Name shown by the tests.
         *
         * @return the code and the name
         */
        @Override
        public String toString() {
            return code + ": " + name;
        }

        /**
         * Finds the marked place.
         *
         * @param file name of the file
         * @return the location
         */
        SourceLocation expected(String file) {
            String before = text.substring(0, text.indexOf(MARK));
            int line = 1 + (int) before.chars().filter(one -> one == '\n').count();
            return new SourceLocation(file, line, before.length() - before.lastIndexOf('\n'));
        }
    }

    /**
     * A fault of the format file is found.
     *
     * @param fault the fault
     */
    @ParameterizedTest
    @FieldSource("FORMAT")
    void findsFaultInFormatFile(Fault fault) {
        check(Sample.source(Sample.SETTINGS, fault.text().replace(MARK, "")), fault, Sample.FORMAT_FILE);
    }

    /**
     * A fault of the settings is found.
     *
     * @param fault the fault
     */
    @ParameterizedTest
    @FieldSource("SETTINGS")
    void findsFaultInSettings(Fault fault) {
        String format = withDefinitions("switch By_kind { } alias Points Point[2];");
        check(Sample.source(fault.text().replace(MARK, ""), format), fault, Sample.PROTOCOL_FILE);
    }

    /**
     * Checks that a loading fails as expected.
     *
     * @param source the wrong description
     * @param fault the fault
     * @param file file that holds the fault
     */
    private static void check(DescriptionSource source, Fault fault, String file) {
        CodecFailure failure = assertThrows(CodecFailure.class, () -> Sample.load(source, CodecOptions.defaults()));
        assertEquals(fault.code(), failure.code(), failure.getMessage());
        assertEquals(Optional.of(fault.expected(file)), failure.location(), failure.getMessage());
    }
}
