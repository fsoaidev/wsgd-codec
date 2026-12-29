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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.testing.PropertyRunner;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests of {@link TextConverter} (FR-DEC-002, FR-DEC-023, FR-ENC-001, FR-ENC-009, FR-ENC-011, FR-CFG-001, QR-SEC-003,
 * AMB-05, AMB-06).
 */
class TextConverterTest {

    /** Converter for the default charset. */
    private static final TextConverter LATIN = new TextConverter(StandardCharsets.ISO_8859_1);

    /**
     * A text is followed by its end mark. In a field of fixed size, the caller adds the zeros.
     *
     * @param text the text, where R and N stand for the two characters of an end of line
     * @param endsAtLine true if an end of line ends the text
     * @param ended bytes of a text without size
     * @param size size of a field
     * @param sized bytes of the text in this field
     */
    @ParameterizedTest
    @CsvSource({
        "AB, false, 414200, 2, 4142", "AB, false, 414200, 9000000000000000000, 4142", "'', false, 00, 0, ''",
        "ANR, false, 410A0D00, 3, 410A0D", "AB, true, 41420A, 2, 4142", "AB, true, 41420A, 3, 41420A",
        "AB, true, 41420A, 9000000000000000000, 41420A", "'', true, 0A, 0, ''", "ARB, true, 410D420A, 4, 410D420A",
        "\u00e9, false, E900, 1, E9"})
    void writesTexts(String text, boolean endsAtLine, String ended, long size, String sized) {
        String value = text.replace('R', '\r').replace('N', '\n');
        assertArrayEquals(HexFormat.of().parseHex(ended), LATIN.endedText(value, endsAtLine));
        assertArrayEquals(HexFormat.of().parseHex(sized), LATIN.sizedText(value, size, endsAtLine));
    }

    /** A carriage return stays at the end of a full field, where no end mark follows it. */
    @Test
    void keepsTheReturnOfAFullField() {
        assertArrayEquals(new byte[] {'A', '\r'}, LATIN.sizedText("A\r", 2, true));
        assertEquals("A\r", LATIN.fixedSizeText(new byte[] {'A', '\r'}, true).value());
        String text = "a carriage return at the end of the text would be read as its end mark";
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, text, () -> LATIN.sizedText("A\r", 3, true));
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, text, () -> LATIN.endedText("A\r", true));
        assertArrayEquals(new byte[] {'A', '\r', 0}, LATIN.endedText("A\r", false));
    }

    /** A reader would cut a text that holds its own end mark. */
    @Test
    void refusesEndMarksInTexts() {
        String text = "the text holds a byte that ends it: 0, or a line feed in a 'string_nl'";
        for (String value : List.of("\0", "A\0", "\0B")) {
            for (boolean endsAtLine : new boolean[] {false, true}) {
                assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, text, () -> LATIN.endedText(value, endsAtLine));
                assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, text, () -> LATIN.sizedText(value, 2, endsAtLine));
                assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, text, () -> LATIN.sizedText(value, 9, endsAtLine));
            }
        }
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, text, () -> LATIN.endedText("A\n", true));
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, text, () -> LATIN.sizedText("A\n", 2, true));
    }

    /** Sizes count bytes, not characters. */
    @Test
    void refusesTextsThatAreTooLong() {
        TextConverter wide = new TextConverter(StandardCharsets.UTF_8);
        assertArrayEquals(new byte[] {(byte) 0xC3, (byte) 0xA9}, wide.sizedText("\u00e9", 2, false));
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, "the text takes 2 bytes, and the field has 1",
                () -> wide.sizedText("\u00e9", 1, false));
        assertRefused(ErrorCode.WRONG_VALUE_TYPE, "the field needs a String, not a java.lang.Integer",
                () -> LATIN.sizedText(65, 1, false));
    }

    /** A text that the message ends keeps all its characters, with a warning (AMB-05). */
    @Test
    void readsTextsWithoutEndMark() {
        assertEquals("A\r", LATIN.unterminatedText(new byte[] {'A', '\r'}).value());
        assertEquals(List.of(DiagnosticCode.UNTERMINATED_TEXT), LATIN.unterminatedText(new byte[] {'A'}).remarks());
        assertEquals(List.of(DiagnosticCode.MALFORMED_TEXT, DiagnosticCode.UNTERMINATED_TEXT),
                new TextConverter(StandardCharsets.UTF_8).unterminatedText(new byte[] {(byte) 0xE9}).remarks());
    }

    /** No character is ever replaced. */
    @Test
    void refusesCharactersOutsideTheCharset() {
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT,
                "the charset ISO-8859-1 cannot hold every character of the text",
                () -> LATIN.endedText("\u20ac", false));
        assertRefused(ErrorCode.VALUE_DOES_NOT_FIT, "the charset UTF-8 cannot hold every character of the text",
                () -> new TextConverter(StandardCharsets.UTF_8).endedText("a\ud800", false));
    }

    /** A charset that can only be read gives a documented error. */
    @Test
    void refusesCharsetsWithoutEncoder() {
        assertRefused(ErrorCode.UNSUPPORTED_CONSTRUCT, "the charset x-JISAutoDetect can only be read",
                () -> new TextConverter(Charset.forName("x-JISAutoDetect")).endedText("a", false));
    }

    /** Whatever the text and the charset, what is written is read again, or refused. */
    @Test
    void readsWhatItWrites() {
        List<Charset> charsets = List.of(StandardCharsets.ISO_8859_1, StandardCharsets.UTF_8, StandardCharsets.UTF_16,
                Charset.forName("Shift_JIS"), Charset.forName("ISO-2022-JP"));
        PropertyRunner.forAll(random -> {
            StringBuilder text = new StringBuilder();
            int[] bounds = {0x80, 0x100, 0x3100, 0x10000};
            for (int count = random.nextInt(6); count > 0; count--) {
                text.append((char) random.nextInt(1, bounds[random.nextInt(bounds.length)]));
            }
            return text.toString();
        }, text -> {
            for (Charset charset : charsets) {
                TextConverter converter = new TextConverter(charset);
                for (boolean endsAtLine : new boolean[] {false, true}) {
                    byte[] field;
                    try {
                        field = Arrays.copyOf(converter.sizedText(text, 40, endsAtLine), 40);
                    } catch (CodecFailure failure) {
                        assertEquals(ErrorCode.VALUE_DOES_NOT_FIT, failure.code());
                        continue;
                    }
                    assertEquals(Converted.of(text), converter.fixedSizeText(field, endsAtLine));
                }
            }
        });
    }

    /**
     * Checks that a text is refused.
     *
     * @param code code expected
     * @param text explanation expected
     * @param work what must fail
     */
    private static void assertRefused(ErrorCode code, String text, Executable work) {
        CodecFailure failure = assertThrows(CodecFailure.class, work);
        assertEquals(code, failure.code());
        assertEquals(text, failure.getMessage());
    }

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
