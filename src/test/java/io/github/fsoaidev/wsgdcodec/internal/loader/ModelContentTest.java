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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.ByteOrder;
import io.github.fsoaidev.wsgdcodec.internal.model.ConstantDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.FieldType;
import io.github.fsoaidev.wsgdcodec.internal.model.FunctionDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Compares the model with the text it comes from (FR-DSC-001, FR-DSC-002).
 */
class ModelContentTest {

    /**
     * An expression keeps its order and its priorities (AMB-11, AMB-27).
     *
     * @param text the expression
     * @param expected the same expression, with parentheses around each group
     */
    @ParameterizedTest
    @CsvSource(delimiter = '@', quoteCharacter = '`', textBlock = """
            1 + 2 - 3                   @ (1 PLUS 2 MINUS 3)
            1 + 2 * 3                   @ (1 PLUS (2 MULTIPLY 3))
            1 * 2 / 3 % 4 + 5           @ ((1 MULTIPLY (2 DIVIDE (3 REMAINDER 4))) PLUS 5)
            1 - (2 - 3)                 @ (1 MINUS (2 MINUS 3))
            2 ** 3 ** 4                 @ (2 POWER 3 POWER 4)
            -2 ** 3                     @ (-2 POWER 3)
            1 << 2 >> 3 < 4             @ (1 SHIFT_LEFT (2 SHIFT_RIGHT (3 LESS 4)))
            1 <= 2 == 3 >= 4            @ ((1 LESS_OR_EQUAL 2) EQUAL (3 GREATER_OR_EQUAL 4))
            1 == 2 != 3 <= 4            @ (1 EQUAL (2 NOT_EQUAL (3 LESS_OR_EQUAL 4)))
            1 <= 2 >= 3 < 4 > 5         @ (1 LESS_OR_EQUAL (2 GREATER_OR_EQUAL (3 LESS (4 GREATER 5))))
            1 - 2 % 3 ** 4 % 5          @ (1 MINUS (2 REMAINDER (3 POWER 4) REMAINDER 5))
            1 + 2 - 3 > 4               @ ((1 PLUS 2 MINUS 3) GREATER 4)
            1 > 2 != 3                  @ ((1 GREATER 2) NOT_EQUAL 3)
            1 & 2 ^ 3 | 4               @ (1 BIT_AND ((2 BIT_XOR 3) BIT_OR 4))
            1 ^ 2 >> 3                  @ (1 BIT_XOR (2 SHIFT_RIGHT 3))
            1 && 2 || 3 && 4            @ (1 AND_THEN (2 OR_ELSE 3) AND_THEN 4)
            1 || 2 & 3                  @ (1 OR_ELSE (2 BIT_AND 3))
            1 ? 2 : 3                   @ {1 -> 2, else 3}
            1 ? 2 : 3 ? 4 : 5           @ {1 -> 2, 3 -> 4, else 5}
            1 ? 2 ? 3 : 4 : 5           @ {1 -> {2 -> 3, else 4}, else 5}
            - -5                        @ 5
            -+5                         @ -5
            !5                          @ [NOT] 5
            ~-5                         @ [BIT_NOT, MINUS] 5
            -count                      @ [MINUS] count
            -1.5e2                      @ -150.0
            .5                          @ 0.5
            0x1F                        @ 31
            0XfF                        @ 255
            007                         @ 7
            0                           @ 0
            0x0                         @ 0
            -9223372036854775808        @ -9223372036854775808
            0x7fffffffffffffff          @ 9223372036854775807
            00000000000000000000000001  @ 1
            "C:\\temp"                   @ "C:\\temp"
            "C:\\dossier\\"               @ "C:\\dossier\\"
            "\\\\"                        @ "\\\\"
            "a\\" + "b"                  @ ("a\\" PLUS "b")
            ""                          @ ""
            Weather::rain               @ Weather::rain
            header.size                 @ header.size
            points[1][count].x          @ points[1][count].x
            string.length("a", 2)       @ string.length("a", 2)
            """)
    void keepsExpressions(String text, String expected) {
        Description description = loadContent("Point[2][2] points; var int8 result = " + text + ";");
        Statement.Variable variable = assertInstanceOf(Statement.Variable.class, body(description).getLast());
        assertEquals(expected, show(variable.value()));
    }

    /** A place is that of the first word, and long operators are listed in one chain. */
    @Test
    void locatesExpressions() {
        Description description = loadContent("var int8 result =\n  1 + count;");
        Statement.Variable variable = assertInstanceOf(Statement.Variable.class, body(description).getLast());
        Expression.Chain chain = assertInstanceOf(Expression.Chain.class, variable.value());
        int line = variable.location().line() + 1;
        assertEquals("int8", variable.type().name());
        assertEquals(new SourceLocation(Sample.FORMAT_FILE, line, 3), chain.location());
        assertEquals(new SourceLocation(Sample.FORMAT_FILE, line, 7), chain.links().getFirst().operand().location());
    }

    /** Specifications are kept, without those that only concern the display. */
    @Test
    void keepsSpecifications() {
        Description description = Sample.load(Sample.withDefinitions("""
                alias A int16{ns=-1}{q=0.5:o=3}{d=hex}{min=1:max=4}{max=9:byte_order=little_endian};
                alias B float32{tef=this * 2:decoder=decoder_utf8};
                alias C int8{tei=this:d=x:o=1}{min=5:d=%d:max=7}{max=6}{byte_order=as_host:decoder=nil}{d=:max=8};
                """)).description();
        Specifications first = alias(description, "A").specifications();
        assertEquals("-1", show(first.noStatement()));
        assertEquals("0.5", show(first.quantum()));
        assertEquals("3", show(first.offset()));
        assertEquals(List.of("min=1", "max=4", "max=9"), bounds(first));
        assertEquals(Optional.of(ByteOrder.LITTLE_ENDIAN), first.byteOrder());
        assertEquals(Optional.empty(), first.decoder());
        Specifications second = alias(description, "B").specifications();
        assertEquals("(this MULTIPLY 2)", show(second.floatExpression()));
        assertEquals("none", show(second.integerExpression()));
        assertEquals(Optional.of("decoder_utf8"), second.decoder());
        Specifications third = alias(description, "C").specifications();
        assertEquals("this", show(third.integerExpression()));
        assertEquals(List.of("min=5", "max=6"), bounds(third));
        assertEquals(Optional.of(ByteOrder.AS_HOST), third.byteOrder());
        assertEquals(Optional.empty(), third.decoder());
    }

    /** The values at the limits of a type are accepted as no-statement values (FR-DSC-010). */
    @Test
    void acceptsNoStatementValuesAtTheLimits() {
        loadContent("""
                uint8{ns=0} a; uint8{ns=255} b; int8{ns=-128} c; int8{ns=127} d; uint1{ns=1} e; uint32{ns=0xffffffff} f;
                uint48{ns=0xffffffffffff} g; int64{ns=-9223372036854775808} h; int64{ns=9223372036854775807} i;
                float32{ns=-1.5} j; uint8{ns=200 + 100} k; schar{ns=-1} l; uchar{ns=255} m;
                """);
    }

    /** Little endian is accepted on whole bytes, on types that can fit in one byte, and without a fixed size. */
    @Test
    void acceptsByteOrdersThatHaveAMeaning() {
        loadContent("""
                uint24{byte_order=little_endian} a; string{byte_order=little_endian} b;
                uint12{byte_order=big_endian} c; float64{byte_order=little_endian} d;
                uint7{byte_order=little_endian} e; bool1{byte_order=little_endian} f;
                """);
    }

    /** Sizes and dimensions are kept. */
    @Test
    void keepsSizes() {
        List<Statement> body = body(loadContent("raw(*) a; string(count)[2][*] b; uint8[+] c; string d;"));
        List<String> types = body.stream().skip(2)
                .map(one -> assertInstanceOf(Statement.Field.class, one))
                .map(one -> assertInstanceOf(FieldType.Named.class, one.type()))
                .map(one -> one.name() + show(one.argument().stream().toList()) + show(one.dimensions()))
                .toList();
        assertEquals(List.of("raw[ANY][]", "string[count][2, ANY]", "uint8[][AT_LEAST_ONE]", "string[][]"), types);
    }

    /** Every statement that has an effect is in the model, and the others are not. */
    @Test
    void keepsStatements() {
        Description description = Sample.load(Sample.withDefinitions("""
                function void f () { return; }
                struct S
                {
                  int8 a; Point ""; struct { int8 b; }[2] c; bitfield8 { uint4 d; }[3] e; var int8 v = 1; set v = 2;
                  switch (a) { case 1 : int8 g; case "t" : case Weather::rain : default : }
                  switch_expr { case (a == 1) : int8 h; default : }
                  if (a) { int8 i; } else if (v) { } else { int8 j; }
                  if (a) { }
                  while (a) { continue; } do { break; } while (v);
                  loop_size_bytes 1 { } loop_size_bits 2 { }
                  call f(); decoder decoder_utf8; decoder nil; save_position p; goto_position p;
                  move_position_bytes 1; move_position_bits 2; byte_order little_endian;
                  print "x"; output ++; check_eof_distance_bits 1; error "x"; fatal "x";
                }
                """)).description();
        List<Statement> body = assertInstanceOf(
                TypeDefinition.Structure.class, description.types().get("S")).body();
        assertEquals(List.of(
                "Field a", "Field none", "Field c", "Field e", "Variable v", "Assignment v", "ValueSwitch 3+1",
                "ConditionSwitch 1+1", "If 2 with else", "If 1", "Loop WHILE", "Loop DO_WHILE", "Loop SIZE_IN_BYTES",
                "Loop SIZE_IN_BITS", "Invocation f", "DecoderChange decoder_utf8", "DecoderChange none",
                "PositionMark save p", "PositionMark goto p", "PositionMove bytes 1", "PositionMove bits 2",
                "ByteOrderChange LITTLE_ENDIAN", "ReportedProblem error", "ReportedProblem fatal"),
                body.stream().map(ModelContentTest::show).toList());
        Statement.Field struct = assertInstanceOf(Statement.Field.class, body.get(2));
        FieldType.InlineStruct inline = assertInstanceOf(FieldType.InlineStruct.class, struct.type());
        assertEquals("[2]", show(inline.dimensions()));
        assertEquals(1, inline.body().size());
        Statement.Field nibble = assertInstanceOf(Statement.Field.class, body.get(3));
        FieldType.InlineBitfield bitfield = assertInstanceOf(FieldType.InlineBitfield.class, nibble.type());
        assertEquals(8, bitfield.bits());
        assertEquals(1, bitfield.members().size());
        assertEquals("[3]", show(bitfield.dimensions()));
        Statement.If choice = assertInstanceOf(Statement.If.class, body.get(8));
        assertEquals("a", show(choice.branches().getFirst().condition()));
        assertEquals(List.of("Field i"), choice.branches().getFirst().body().stream()
                .map(ModelContentTest::show).toList());
        assertEquals(List.of("Field j"), choice.otherwise().stream().map(ModelContentTest::show).toList());
        assertEquals(new Statement.Jump(false, inside(body.get(10)).location()), inside(body.get(10)));
        assertEquals(new Statement.Jump(true, inside(body.get(11)).location()), inside(body.get(11)));
    }

    /** Enums number their members, and refer to their base (F-20, F-21). */
    @Test
    void numbersEnumMembers() {
        Description description = Sample.load(Sample.withDefinitions("""
                enum8 A { a - b - c 0x10 d - e -3 f - }
                enum16 B as A;
                alias C B;
                enum32 D expand C { g - h 1 }
                enum1 Empty { }
                enum1 E expand Empty { i - }
                """)).description();
        assertEquals("8 [a=0, b=1, c=16, d=17, e=-3, f=-2]", showEnum(description, "A"));
        assertEquals("16 []", showEnum(description, "B"));
        assertEquals("32 [g=0, h=1]", showEnum(description, "D"));
        assertEquals("1 [i=0]", showEnum(description, "E"));
        TypeDefinition.Enumeration last = assertInstanceOf(
                TypeDefinition.Enumeration.class, description.types().get("D"));
        assertEquals("B", last.base().orElseThrow().name());
        assertEquals("A", last.base().orElseThrow().base().orElseThrow().name());
    }

    /** Bitfields, switches, functions and constants are kept. */
    @Test
    void keepsOtherDefinitions() {
        Description description = Sample.load(Sample.withDefinitions("""
                bitfield32 Bits { uint31 a; bool1 b; }
                switch By_value { case 0x2 : }
                switch_expr By_rule { default : }
                function int8 f (in int8 a, out any b, in_out frame c = 1) { return a; }
                const float64 Math::half = 1 / 2;
                """)).description();
        assertEquals(32, assertInstanceOf(TypeDefinition.Bitfield.class, description.types().get("Bits")).bits());
        TypeDefinition.Switch byValue = assertInstanceOf(
                TypeDefinition.Switch.class, description.types().get("By_value"));
        assertTrue(byValue.onValue());
        assertEquals("2", show(byValue.cases().getFirst().label()));
        assertEquals(false, assertInstanceOf(
                TypeDefinition.Switch.class, description.types().get("By_rule")).onValue());
        FunctionDefinition function = description.functions().get("f");
        assertEquals("int8", function.returnType());
        assertEquals("a", show(assertInstanceOf(Statement.Return.class, function.body().getFirst()).value()));
        assertEquals(List.of("IN int8 a none", "OUT any b none", "IN_OUT frame c 1"), function.parameters().stream()
                .map(one -> one.direction() + " " + one.type().name() + " " + one.name() + " "
                        + show(one.defaultValue()))
                .toList());
        ConstantDefinition constant = description.constants().get("Math::half");
        assertEquals("float64 (1 DIVIDE 2)", constant.type() + " " + show(constant.value()));
        description.types().forEach((name, type) -> {
            assertEquals(name, type.name());
            assertEquals(Sample.FORMAT_FILE, type.location().file());
        });
    }

    /** The settings give the layout of a message (W-06 to W-17). */
    @Test
    void keepsLayout() {
        MessageLayout one = Sample.load(Sample.withDefinitions("")).description().message();
        MessageLayout.MainType body = new MessageLayout.MainType("Body", Optional.empty());
        assertEquals("Header", one.headerType());
        assertEquals("kind", show(one.identifier()));
        assertEquals("none", show(one.totalLength()));
        assertEquals(List.of(OptionalLong.empty(), OptionalLong.empty()),
                List.of(one.headerLength(), one.trailerLength()));
        assertEquals(List.of(body, body), List.of(one.fromSide(), one.toSide()));
        assertEquals(false, one.needsDirection());
        assertEquals(Optional.empty(), one.globalType());
        String settings = """
                MSG_HEADER_TYPE Header
                MSG_ID_FIELD_NAME kind
                MSG_TOTAL_LENGTH global.extra + size
                MSG_HEADER_LENGTH 2
                MSG_TRAILER_LENGTH 0
                MSG_FROM_MAIN_TYPE By_kind(kind)
                MSG_TO_MAIN_TYPE By_rule
                GLOBAL_DATA_TYPE Shared
                """;
        MessageLayout two = Sample.load(Sample.source(settings, Sample.withDefinitions("""
                struct Shared { var uint8 extra = 1; }
                switch By_kind { } alias By_rule By_kind(1);
                """)), CodecOptions.defaults()).description().message();
        assertEquals("(global.extra PLUS size)", show(two.totalLength()));
        assertEquals(List.of(OptionalLong.of(2), OptionalLong.of(0)), List.of(two.headerLength(), two.trailerLength()));
        assertEquals("By_kind kind", two.fromSide().name() + " " + show(two.fromSide().argument()));
        assertEquals("By_rule none", two.toSide().name() + " " + show(two.toSide().argument()));
        assertTrue(two.needsDirection());
        assertEquals(Optional.of("Shared"), two.globalType());
    }

    /** A header field is found through every kind of content (W-07). */
    @Test
    void findsHeaderFieldsAtAnyDepth() {
        String definitions = """
                bitfield8 Flags { uint8 in_named_bitfield; }
                alias Other Flags;
                switch_expr By { case (1) : int8 in_named_switch; }
                struct Deep
                {
                  if (1) { int8 in_if; } else { int8 in_else; } while (0) { int8 in_loop; }
                  switch (1) { case 1 : int8 in_switch; } switch_expr { case (1) : int8 in_rule; }
                  struct { int8 in_struct; } s; bitfield8 { uint8 in_bitfield; } b; var int8 in_variable = 1;
                  Other other; By by; Deep again; Weather sky; set in_if = 1;
                }
                """;
        for (String field : List.of("in_if", "in_else", "in_loop", "in_switch", "in_rule", "in_struct",
                "s.in_struct", "in_bitfield", "in_variable", "in_named_switch", "in_named_bitfield",
                "other.in_named_bitfield")) {
            String settings = Sample.SETTINGS.replace("TYPE Header", "TYPE Deep").replace("NAME kind", "NAME " + field);
            Sample.Loaded loaded = Sample.load(
                    Sample.source(settings, Sample.withDefinitions(definitions)), CodecOptions.defaults());
            assertEquals(field, show(loaded.description().message().identifier()));
        }
    }

    /** The byte order stated outside the types applies at the start of a message (AMB-30). */
    @Test
    void keepsByteOrderAtStart() {
        assertEquals(Optional.of(ByteOrder.BIG_ENDIAN), Sample.load(
                Sample.withDefinitions("byte_order big_endian;")).description().byteOrder());
        assertEquals(Optional.empty(), Sample.load(
                Sample.withDefinitions("").replace("byte_order big_endian;", "")).description().byteOrder());
    }

    /** Changes of byte order stay between the fields they separate: here, a little header and a big body (AMB-30). */
    @Test
    void keepsByteOrderChangesInPlace() {
        String content = "byte_order little_endian; uint16 length; byte_order big_endian; uint16 value;";
        assertEquals(List.of("Field header", "Field count", "ByteOrderChange LITTLE_ENDIAN", "Field length",
                "ByteOrderChange BIG_ENDIAN", "Field value"),
                body(loadContent(content)).stream().map(ModelContentTest::show).toList());
    }

    /** Nothing can change a description (QR-REL-002). */
    @Test
    void cannotBeChanged() {
        Description description = Sample.load(Sample.withDefinitions("")).description();
        assertThrows(UnsupportedOperationException.class, () -> description.types().clear());
        assertThrows(UnsupportedOperationException.class, () -> description.functions().clear());
        assertThrows(UnsupportedOperationException.class, () -> description.constants().clear());
        List<Statement> body = body(description);
        assertThrows(UnsupportedOperationException.class, body::clear);
    }

    /** The language has the integers that its documentation lists, and no other (F-02 to F-06). */
    @Test
    void knowsBasicTypes() {
        for (int bits = 1; bits <= 64; bits++) {
            boolean common = bits <= 32 || bits == 40 || bits == 48;
            assertEquals(common, BasicType.of("uint" + bits).isPresent(), "uint" + bits);
            assertEquals(common && bits > 1 || bits == 64, BasicType.of("int" + bits).isPresent(), "int" + bits);
            assertEquals(List.of(1, 8, 16, 32).contains(bits), BasicType.of("bool" + bits).isPresent(), "bool" + bits);
            assertEquals(List.of(32, 64).contains(bits), BasicType.of("float" + bits).isPresent(), "float" + bits);
        }
        assertEquals(Optional.of(new BasicType(BasicType.Kind.UNSIGNED, 8)), BasicType.of("uchar"));
        assertEquals(Optional.of(new BasicType(BasicType.Kind.SIGNED, 8)), BasicType.of("schar"));
        assertEquals(Optional.of(new BasicType(BasicType.Kind.SIGNED, 8)), BasicType.of("char"));
        assertEquals(Optional.of(new BasicType(BasicType.Kind.SKIPPED, 8)), BasicType.of("spare"));
        assertEquals(Optional.of(new BasicType(BasicType.Kind.SKIPPED, 0)), BasicType.of("padding_bits"));
        for (String name : List.of("raw", "subproto", "insproto")) {
            assertEquals(Optional.of(new BasicType(BasicType.Kind.BYTES, 0)), BasicType.of(name));
        }
        assertEquals(Optional.of(new BasicType(BasicType.Kind.TEXT, 0)), BasicType.of("string_nl"));
    }

    /**
     * Loads some content of the main structure.
     *
     * @param content the content
     * @return the description
     */
    private static Description loadContent(String content) {
        return Sample.load(Sample.withContent(content)).description();
    }

    /**
     * Gives the content of the main structure.
     *
     * @param description the description
     * @return the statements
     */
    private static List<Statement> body(Description description) {
        return assertInstanceOf(TypeDefinition.Structure.class, description.types().get("Body")).body();
    }

    /**
     * Gives the type behind an alias.
     *
     * @param description the description
     * @param name name of the alias
     * @return the type
     */
    private static FieldType.Named alias(Description description, String name) {
        return assertInstanceOf(TypeDefinition.Alias.class, description.types().get(name)).target();
    }

    /**
     * Gives the first statement of a loop.
     *
     * @param loop the loop
     * @return the statement
     */
    private static Statement inside(Statement loop) {
        return assertInstanceOf(Statement.Loop.class, loop).body().getFirst();
    }

    /**
     * Shows an enum.
     *
     * @param description the description
     * @param name name of the enum
     * @return its size and its own members
     */
    private static String showEnum(Description description, String name) {
        TypeDefinition.Enumeration type = assertInstanceOf(
                TypeDefinition.Enumeration.class, description.types().get(name));
        return type.bits() + " " + type.members().stream().map(one -> one.name() + "=" + one.value()).toList();
    }

    /**
     * Shows the bounds of a type.
     *
     * @param specifications the specifications
     * @return the bounds, in their order
     */
    private static List<String> bounds(Specifications specifications) {
        return specifications.bounds().stream()
                .map(one -> (one.isMinimum() ? "min=" : "max=") + show(one.value())).toList();
    }

    /**
     * Shows dimensions.
     *
     * @param extents the dimensions
     * @return their text
     */
    private static String show(List<Extent> extents) {
        return extents.stream().map(one -> one.value().map(ModelContentTest::show).orElse(one.kind().name()))
                .collect(Collectors.joining(", ", "[", "]"));
    }

    /**
     * Shows an expression that may be missing.
     *
     * @param expression the expression
     * @return its text
     */
    private static String show(Optional<Expression> expression) {
        return expression.map(ModelContentTest::show).orElse("none");
    }

    /**
     * Shows an expression.
     *
     * @param expression the expression
     * @return its text, with parentheses around each group
     */
    private static String show(Expression expression) {
        return switch (expression) {
            case Expression.IntegerValue one -> Long.toString(one.value());
            case Expression.FloatValue one -> Double.toString(one.value());
            case Expression.TextValue one -> '"' + one.content() + '"';
            case Expression.ConstantName one -> one.name();
            case Expression.Reference one -> one.segments().stream()
                    .map(part -> part.name() + part.indexes().stream()
                            .map(index -> "[" + show(index) + "]").collect(Collectors.joining()))
                    .collect(Collectors.joining("."));
            case Expression.Call one -> one.function() + one.arguments().stream()
                    .map(ModelContentTest::show).collect(Collectors.joining(", ", "(", ")"));
            case Expression.Signed one -> one.signs() + " " + show(one.operand());
            case Expression.Chain one -> "(" + show(one.first()) + one.links().stream()
                    .map(link -> " " + link.operator() + " " + show(link.operand()))
                    .collect(Collectors.joining()) + ")";
            case Expression.Conditional one -> one.choices().stream()
                    .map(choice -> show(choice.condition()) + " -> " + show(choice.value()))
                    .collect(Collectors.joining(", ", "{", ", else " + show(one.otherwise()) + "}"));
        };
    }

    /**
     * Shows a statement.
     *
     * @param statement the statement
     * @return its kind and its main content
     */
    private static String show(Statement statement) {
        return statement.getClass().getSimpleName() + " " + switch (statement) {
            case Statement.Field one -> one.name().orElse("none");
            case Statement.Variable one -> one.name();
            case Statement.Assignment one -> show(one.target());
            case Statement.If one -> one.branches().size() + (one.otherwise().isEmpty() ? "" : " with else");
            case Statement.Loop one -> one.kind().name();
            case Statement.Jump one -> one.leaves() ? "break" : "continue";
            case Statement.Return one -> show(one.value());
            case Statement.Invocation one -> one.call().function();
            case Statement.DecoderChange one -> one.decoder().orElse("none");
            case Statement.PositionMark one -> (one.saves() ? "save " : "goto ") + one.name();
            case Statement.PositionMove one -> (one.inBytes() ? "bytes " : "bits ") + show(one.offset());
            case Statement.ByteOrderChange one -> one.order().name();
            case Statement.ValueSwitch one -> showCases(one.cases());
            case Statement.ConditionSwitch one -> showCases(one.cases());
            case Statement.ReportedProblem one -> one.isFatal() ? "fatal" : "error";
        };
    }

    /**
     * Shows the cases of a switch.
     *
     * @param cases the cases
     * @return the number of cases with a value, then without
     */
    private static String showCases(List<Statement.Case> cases) {
        long valued = cases.stream().filter(one -> one.label().isPresent()).count();
        return valued + "+" + (cases.size() - valued);
    }
}
