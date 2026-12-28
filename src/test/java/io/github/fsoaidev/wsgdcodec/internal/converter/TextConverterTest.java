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
package io.github.fsoaidev.wsgdcodec.internal.converter;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests of {@link TextConverter} (FR-DEC-002, FR-DEC-023, FR-CFG-001, AMB-05).
 */
class TextConverterTest {

    /** The same bytes give two texts for two charsets. */
    @Test
    void usesTheCharset() {
        assertEquals(Converted.of("\u00c3\u00a9"), text(StandardCharsets.ISO_8859_1, "C3A9"));
        assertEquals(Converted.of("\u00e9"), text(StandardCharsets.UTF_8, "C3A9"));
        assertEquals(Converted.of(""), text(StandardCharsets.UTF_8, ""));
    }

    /** Bytes that do not suit the charset are replaced, with a remark. */
    @Test
    void reportsMalformedText() {
        List<DiagnosticCode> remarks = List.of(DiagnosticCode.MALFORMED_TEXT);
        assertEquals(new Converted("a\ufffd", remarks), text(StandardCharsets.UTF_8, "61FF"));
        assertEquals(new Converted("a\ufffd", remarks), text(StandardCharsets.UTF_8, "61C3"));
        assertEquals(new Converted("\ufffd", remarks), text(StandardCharsets.US_ASCII, "E9"));
    }

    /**
     * A text of fixed size stops at its end mark.
     *
     * @param field bytes of the field
     * @param endsAtLine true if an end of line ends the text
     * @param expected the text, where R and N stand for the two characters of an end of line
     * @param isDiscarding true if other data follows the end mark
     */
    @ParameterizedTest
    @CsvSource({
        "414243, false, ABC, false", "410000, false, A, false", "000000, false, '', false", "'', false, '', false",
        "410042, false, A, true", "004100, false, '', true", "41000042, true, A, true", "410A42, false, ANB, false",
        "410A00, true, A, false", "410D0A, true, A, false", "410D0A00, true, A, false", "410A42, true, A, true",
        "410D42, true, ARB, false", "410D00, true, AR, false", "0A0000, true, '', false", "0D0A, true, '', false",
        "41420D, true, ABR, false", "414243, true, ABC, false", "4100000A, true, A, true", "41000A, true, A, true"})
    void readsTextOfFixedSize(String field, boolean endsAtLine, String expected, boolean isDiscarding) {
        Converted text = new TextConverter(StandardCharsets.ISO_8859_1)
                .fixedSizeText(HexFormat.of().parseHex(field), endsAtLine);
        assertEquals(expected.replace('R', '\r').replace('N', '\n'), text.value());
        assertEquals(isDiscarding ? List.of(DiagnosticCode.DISCARDED_BITS) : List.of(), text.remarks());
    }

    /** Both remarks can concern one text. */
    @Test
    void givesBothRemarks() {
        assertEquals(new Converted("\ufffd", List.of(DiagnosticCode.MALFORMED_TEXT, DiagnosticCode.DISCARDED_BITS)),
                new TextConverter(StandardCharsets.UTF_8).fixedSizeText(HexFormat.of().parseHex("FF0041"), false));
    }

    /**
     * Converts bytes.
     *
     * @param charset the charset
     * @param bytes the bytes, in hexadecimal
     * @return the text
     */
    private static Converted text(Charset charset, String bytes) {
        return new TextConverter(charset).text(HexFormat.of().parseHex(bytes));
    }
}
