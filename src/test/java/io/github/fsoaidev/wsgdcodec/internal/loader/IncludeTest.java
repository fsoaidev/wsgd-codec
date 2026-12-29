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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.spi.DescriptionSource;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Loads descriptions made of several files, or large ones (FR-DSC-001, FR-DSC-007, QR-SEC-002).
 */
class IncludeTest {

    /** Start of a protocol file, up to its definitions. */
    private static final String PROTOCOL = Sample.SETTINGS + "PROTO_TYPE_DEFINITIONS\n";

    /** Two files, one of them in a folder, give types to one description (AMB-18). */
    @Test
    void loadsTypesFromEveryFile() {
        DescriptionSource source = Sample.source(Map.of(
                Sample.PROTOCOL_FILE, PROTOCOL + "include \"parts/base.fdesc\";\ninclude body.fdesc ;",
                "parts/base.fdesc", "include more.fdesc;\n" + Sample.PRELUDE,
                "parts/more.fdesc", "struct More { int8 a; }",
                "body.fdesc", "struct Body { Header header; More more; }"));
        assertEquals(List.of("More", "Weather", "Point", "Header", "Body"),
                List.copyOf(Sample.load(source, CodecOptions.defaults()).description().types().keySet()));
    }

    /** A file included twice, without a cycle, defines its types twice (AMB-29). */
    @Test
    void refusesFileIncludedTwice() {
        CodecFailure failure = failure(Map.of(
                Sample.PROTOCOL_FILE, PROTOCOL + "include a.fdesc;\ninclude a.fdesc;", "a.fdesc", "struct A { }"));
        assertEquals(ErrorCode.DUPLICATE_NAME, failure.code());
    }

    /** A cycle is reported at the include that closes it. */
    @Test
    void reportsCycles() {
        CodecFailure two = failure(Map.of(Sample.PROTOCOL_FILE, PROTOCOL + "include a.fdesc;",
                "a.fdesc", "include b.fdesc;", "b.fdesc", "struct B { }\n  include a.fdesc;"));
        assertEquals(ErrorCode.INCLUDE_CYCLE, two.code());
        assertEquals(Optional.of(new SourceLocation("b.fdesc", 2, 3)), two.location());
        CodecFailure one = failure(Map.of(Sample.PROTOCOL_FILE, PROTOCOL + "include a.fdesc;",
                "a.fdesc", "include a.fdesc;"));
        assertEquals(ErrorCode.INCLUDE_CYCLE, one.code());
        assertEquals(Optional.of(new SourceLocation("a.fdesc", 1, 1)), one.location());
    }

    /** A cycle is found when the names go through other folders. */
    @Test
    void reportsCyclesThroughFolders() {
        CodecFailure failure = failure(Map.of(Sample.PROTOCOL_FILE, PROTOCOL + "include sub/a.fdesc;",
                "sub/a.fdesc", "include ../sub/a.fdesc;"));
        assertEquals(ErrorCode.INCLUDE_CYCLE, failure.code());
        assertEquals(Optional.of(new SourceLocation("sub/a.fdesc", 1, 1)), failure.location());
    }

    /** A missing file is reported at its include. */
    @Test
    void reportsMissingFile() {
        CodecFailure failure = failure(Map.of(Sample.PROTOCOL_FILE, PROTOCOL + "\ninclude a\u0007.fdesc;"));
        assertEquals(ErrorCode.SOURCE_UNREADABLE, failure.code());
        assertEquals(Optional.of(new SourceLocation(Sample.PROTOCOL_FILE, 6, 1)), failure.location());
        assertEquals(false, failure.getMessage().contains("\u0007"));
    }

    /** The number of included files is limited, whatever their order (QR-SEC-002). */
    @Test
    void limitsIncludedFiles() {
        Map<String, String> files = new HashMap<>();
        StringBuilder protocol = new StringBuilder(PROTOCOL).append(Sample.withDefinitions(""));
        for (int i = 0; i < 5; i++) {
            files.put("f" + i, "");
            protocol.append("include f").append(i).append(";\n");
        }
        files.put(Sample.PROTOCOL_FILE, protocol.toString());
        CodecOptions enough = CodecOptions.defaults().withLimit(Limit.INCLUDED_FILES, 5);
        Sample.load(Sample.source(files), enough);
        CodecFailure failure = assertThrows(CodecFailure.class,
                () -> Sample.load(Sample.source(files), enough.withLimit(Limit.INCLUDED_FILES, 4)));
        assertEquals(ErrorCode.LIMIT_EXCEEDED, failure.code());
        assertEquals(Optional.of(Limit.INCLUDED_FILES), failure.limit());
        assertEquals(1 + protocol.substring(0, protocol.indexOf("include f4")).lines().count(),
                failure.location().orElseThrow().line());
    }

    /** The size of a file is limited to the byte (QR-SEC-002). */
    @Test
    void limitsFileSize() {
        DescriptionSource source = Sample.source(Sample.SETTINGS, Sample.withDefinitions(""));
        int size = Sample.withDefinitions("").length();
        CodecOptions enough = CodecOptions.defaults().withLimit(Limit.DESCRIPTION_FILE_SIZE, size);
        Sample.load(source, enough);
        CodecFailure failure = assertThrows(CodecFailure.class,
                () -> Sample.load(source, enough.withLimit(Limit.DESCRIPTION_FILE_SIZE, size - 1)));
        assertEquals(ErrorCode.LIMIT_EXCEEDED, failure.code());
        assertEquals(Optional.of(Limit.DESCRIPTION_FILE_SIZE), failure.limit());
        assertEquals(Optional.of(new SourceLocation(Sample.PROTOCOL_FILE, 5, 1)), failure.location());
        Sample.load(source, enough.withLimit(Limit.DESCRIPTION_FILE_SIZE, Long.MAX_VALUE));
    }

    /** The number of enums that expand one another is limited, as any nesting (QR-SEC-002). */
    @Test
    void limitsEnumsThatExpandOneAnother() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            text.append("enum8 E").append(i + 1).append(" as ").append(i == 0 ? "Weather" : "E" + i).append(";\n");
        }
        DescriptionSource source = Sample.source(Sample.SETTINGS, Sample.withDefinitions(text.toString()));
        CodecOptions enough = CodecOptions.defaults().withLimit(Limit.TEXT_NESTING, 20);
        Sample.load(source, enough);
        CodecFailure failure = assertThrows(CodecFailure.class,
                () -> Sample.load(source, enough.withLimit(Limit.TEXT_NESTING, 19)));
        assertEquals(ErrorCode.LIMIT_EXCEEDED, failure.code());
        assertEquals(Optional.of(Limit.TEXT_NESTING), failure.limit());
        assertEquals("E19", text.substring(text.indexOf("enum8 E20 as ") + 13).replace(";\n", ""));
        assertEquals(Sample.PRELUDE.lines().count() + 20, failure.location().orElseThrow().line());
    }

    /** A description without byte order loads with a warning, placed in the protocol file (AMB-10). */
    @Test
    void warnsWithoutByteOrder() {
        List<Diagnostic> kept = Sample.load(Sample.withContent("byte_order big_endian;")
                .replaceFirst("byte_order big_endian;", "")).diagnostics().kept();
        assertEquals(List.of(DiagnosticCode.BYTE_ORDER_NOT_STATED), kept.stream().map(Diagnostic::code).toList());
        assertEquals(Optional.of(new SourceLocation(Sample.PROTOCOL_FILE, 1, 1)), kept.getFirst().location());
    }

    /** Commands that stand outside the types are reached when loading (EXC-02, EXC-03). */
    @Test
    void reportsCommandsOutsideTypes() {
        String format = Sample.withDefinitions("print \"a\"; error \"b\"; fatal \"c\"; output ++; byte_order as_host;")
                .replace("byte_order big_endian;", "");
        List<Diagnostic> kept = Sample.load(format).diagnostics().kept();
        assertEquals(List.of(DiagnosticCode.IGNORED_CONSTRUCT, DiagnosticCode.REPORTED_BY_DESCRIPTION,
                DiagnosticCode.REPORTED_BY_DESCRIPTION, DiagnosticCode.IGNORED_CONSTRUCT,
                DiagnosticCode.MACHINE_DEPENDENT), kept.stream().map(Diagnostic::code).toList());
    }

    /** The environment names that the application allows are reported as functions, not as refused (FR-CFG-003). */
    @Test
    void acceptsAllowedEnvironmentNames() {
        CodecOptions options = CodecOptions.defaults()
                .withAllowedEnvironmentNames(Set.of("GREENHOUSE"));
        String content = "var string a = getenv(\"GREENHOUSE\"); var string b = %s;";
        for (String refused : List.of("getenv(\"OTHER\")", "getenv(a)", "getenv()")) {
            DescriptionSource source = Sample.source(
                    Sample.SETTINGS, Sample.withContent(content.formatted(refused)));
            assertEquals(2, Sample.load(source, options).diagnostics().warningCount());
        }
    }

    /** A bitfield can be the header, and settings can name data that only Wireshark has (W-06, EXC-04). */
    @Test
    void acceptsOtherSettings() {
        String settings = """
                MSG_HEADER_TYPE Flags
                MSG_ID_FIELD_NAME low
                MSG_TOTAL_LENGTH pinfo.fd.pkt_len
                MSG_MAIN_TYPE Flags
                """;
        List<Diagnostic> kept = Sample.load(Sample.source(settings,
                Sample.withDefinitions("bitfield8 Flags { uint4 low; uint4 high; }")), CodecOptions.defaults())
                .diagnostics().kept();
        assertEquals(List.of(DiagnosticCode.UNSUPPORTED_CONSTRUCT), kept.stream().map(Diagnostic::code).toList());
    }

    /** The global data holds only variables (W-17). */
    @Test
    void refusesFieldsInGlobalData() {
        CodecFailure failure = assertThrows(CodecFailure.class, () -> Sample.load(
                Sample.source(Sample.SETTINGS + "GLOBAL_DATA_TYPE Point\n", Sample.withDefinitions("")),
                CodecOptions.defaults()));
        assertEquals(ErrorCode.INVALID_DEFINITION, failure.code());
        assertEquals(Optional.of(new SourceLocation(Sample.FORMAT_FILE, 3, 16)), failure.location());
    }

    /**
     * The deepest text that the default limit accepts loads with a stack of 512 KiB, as the limit states
     * (QR-SEC-002, CWE-674).
     *
     * @param open start of one level
     * @param middle content of the deepest level
     * @param close end of one level
     * @throws InterruptedException if the test is stopped
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '`', textBlock = """
            (                  , 1          , )
            1 + 2 * 3 ** (     , 1          , )
            !(1 ? 2 : (        , 1          , ))
            1 ? 2 ? 3 :        , 4          , : 5
            points[            , 0          , ].x
            to_string(         , 1          , )
            """)
    void loadsDeepExpressions(String open, String middle, String close) throws InterruptedException {
        int perLevel = (int) open.chars().filter(one -> "([?".indexOf(one) >= 0).count();
        // One level is used by the structure.
        int depth = 199 / perLevel;
        loadWithSmallStack("Point[2] points; var int64 a = " + open.repeat(depth) + middle + close.repeat(depth) + ";");
    }

    /**
     * The same for each content that holds another one.
     *
     * @param open start of one level
     * @param close end of one level
     * @throws InterruptedException if the test is stopped
     */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '`', textBlock = """
            struct {                               , } a;
            if (1) {                               , }
            while (1) {                            , }
            do {                                   , } while (1);
            loop_size_bits 1 {                     , }
            switch (1) { case 1 :                  , }
            switch_expr { default :                , }
            """)
    void loadsDeepContents(String open, String close) throws InterruptedException {
        loadWithSmallStack(open.repeat(199) + close.repeat(199));
    }

    /**
     * Loads some content of the main structure in a thread that has a stack of 512 KiB.
     *
     * @param content the content
     * @throws InterruptedException if the test is stopped
     */
    private static void loadWithSmallStack(String content) throws InterruptedException {
        AtomicReference<Throwable> problem = new AtomicReference<>();
        Thread thread = new Thread(null, () -> Sample.load(Sample.withContent(content)), "small", 512 << 10);
        thread.setUncaughtExceptionHandler((where, error) -> problem.set(error));
        thread.start();
        thread.join();
        assertNull(problem.get());
    }

    /** The time and the stack used stay small for texts made to exhaust them (QR-SEC-002, CWE-407, CWE-674). */
    @Test
    void loadsHostileDescriptions() {
        int count = 20_000;
        String sum = "+1".repeat(count * 5);
        String signs = "-".repeat(count * 5);
        StringBuilder chain = new StringBuilder("struct T0 { int8 a; }\n");
        StringBuilder names = new StringBuilder();
        StringBuilder enums = new StringBuilder("enum32 E0 { ");
        for (int i = 1; i <= count; i++) {
            chain.append("struct T").append(i).append(" { T").append(i - 1).append(" a; }\n");
            enums.append('m').append(i).append(" - ");
        }
        for (int i = 0; i < 1 << 14; i++) {
            // "Aa" and "BB" have the same hash code, and so do their combinations.
            StringBuilder name = new StringBuilder("struct ");
            for (int bit = 0; bit < 14; bit++) {
                name.append((i >> bit & 1) == 0 ? "Aa" : "BB");
            }
            names.append(name).append(" { }\n");
        }
        enums.append("}\n");
        for (int i = 1; i <= count; i++) {
            enums.append("enum32 E").append(i).append(" as E0;\n");
        }
        assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
            Sample.load(Sample.withContent("var int64 a = 1" + sum + "; var int64 b = " + signs + "count;"));
            Sample.load(Sample.withDefinitions(names.toString()));
            Sample.load(Sample.withDefinitions(enums.toString()));
            Sample.load(Sample.source(Sample.SETTINGS.replace("TYPE Header", "TYPE T" + count).replace("kind", "a"),
                    Sample.withDefinitions(chain.toString())), CodecOptions.defaults());
        });
    }

    /**
     * Loads files that hold a fault.
     *
     * @param files the texts, by name
     * @return the failure
     */
    private static CodecFailure failure(Map<String, String> files) {
        return assertThrows(CodecFailure.class,
                () -> Sample.load(Sample.source(files), CodecOptions.defaults()));
    }
}
