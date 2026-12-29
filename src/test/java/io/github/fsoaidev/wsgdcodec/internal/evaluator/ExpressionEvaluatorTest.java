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
package io.github.fsoaidev.wsgdcodec.internal.evaluator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests of {@link ExpressionEvaluator}: a table of expressions, whose results are calculated by hand from the rules of
 * ADR 0028 (FR-DEC-015, FR-DEC-026, QR-SEC-005, AMB-11, AMB-24, AMB-27, AMB-43 to AMB-46).
 */
class ExpressionEvaluatorTest {

    /** Values of the fields that the expressions can use. */
    private static final Map<String, Object> FIELDS = Map.of(
            "zero", 0L, "seven", 7L, "low", Long.MIN_VALUE, "high", Long.MAX_VALUE, "half", 0.5, "word", "ab",
            "nothing", Double.NaN, "infinite", Double.POSITIVE_INFINITY, "secret", 8_675_309L);

    /**
     * Expressions on integers.
     *
     * @param text the expression
     * @param expected its result
     */
    @ParameterizedTest
    @CsvSource(delimiter = '@', textBlock = """
            7 / 2                        @ 3
            -7 / 2                       @ -3
            7 / -2                       @ -3
            -7 / -2                      @ 3
            7 % 2                        @ 1
            -7 % 2                       @ -1
            7 % -2                       @ 1
            low / 1                      @ -9223372036854775808
            low % -1                     @ 0
            high + zero                  @ 9223372036854775807
            low - zero                   @ -9223372036854775808
            high - 1 + 1                 @ 9223372036854775807
            low + 1 - 1                  @ -9223372036854775808
            -high - 1                    @ -9223372036854775808
            3037000499 * 3037000499      @ 9223372030926249001
            -4611686018427387904 * 2     @ -9223372036854775808
            10 - 4 - 3                   @ 3
            100 / 10 / 5                 @ 2
            100 / 10 * 5                 @ 50
            2 + 3 * 4                    @ 14
            (2 + 3) * 4                  @ 20
            2 ** 10                      @ 1024
            2 ** 0                       @ 1
            zero ** 0                    @ 1
            zero ** 5                    @ 0
            1 ** high                    @ 1
            (-1) ** high                 @ -1
            (-1) ** (high - 1)           @ 1
            zero ** high                 @ 0
            2 ** 62                      @ 4611686018427387904
            (-2) ** 63                   @ -9223372036854775808
            3 ** 39                      @ 4052555153018976267
            2 ** 3 ** 2                  @ 512
            2 ** -1                      @ 0
            (-2) ** -3                   @ 0
            high ** low                  @ 0
            1 ** -1                      @ 1
            1 ** low                     @ 1
            (-1) ** -1                   @ -1
            (-1) ** -2                   @ 1
            (-1) ** low                  @ 1
            2 ** 2 ** 3 / 2              @ 128
            2 * 3 ** 2                   @ 18
            -2 ** 2                      @ 4
            -seven ** 2                  @ 49
            1 << 0                       @ 1
            1 << 62                      @ 4611686018427387904
            -1 << 63                     @ -9223372036854775808
            -1 << 3                      @ -8
            zero << 63                   @ 0
            -8 >> 1                      @ -4
            -1 >> 63                     @ -1
            high >> 62                   @ 1
            high >> 0                    @ 9223372036854775807
            12 & 10                      @ 8
            12 | 10                      @ 14
            12 ^ 10                      @ 6
            -1 & 255                     @ 255
            ~zero                        @ -1
            ~-1                          @ 0
            ~~seven                      @ 7
            1 | 2 ^ 3 & 2                @ 0
            3 * 3 / 5                    @ 0
            3 * 3 % 5                    @ 9
            20 / 7 % 4                   @ 6
            1 << 2 < 3                   @ 2
            64 >> 4 >> 1                 @ 16
            5 ^ 1 & 3                    @ 0
            3 | 3 & 5                    @ 1
            1 + 2 << 3                   @ 24
            seven & 1 == 1               @ 1
            -seven                       @ -7
            - -seven                     @ 7
            +seven                       @ 7
            -high                        @ -9223372036854775807
            """)
    void calculatesIntegers(String text, long expected) {
        assertEquals(expected, evaluate(text));
    }

    /**
     * Expressions with floats.
     *
     * @param text the expression
     * @param expected its result
     */
    @ParameterizedTest
    @CsvSource(delimiter = '@', textBlock = """
            3.0 / 4                      @ 0.75
            3 / 4.0                      @ 0.75
            seven * half                 @ 3.5
            half + 1                     @ 1.5
            1 - half                     @ 0.5
            half ** 2                    @ 0.25
            2.0 ** -1                    @ 0.5
            2 ** -1.0                    @ 0.5
            (-2.0) ** -3                 @ -0.125
            4 ** half                    @ 2.0
            2.0 ** 3                     @ 8.0
            -half                        @ -0.5
            +half                        @ 0.5
            -(0.0)                       @ -0.0
            high + 0.0                   @ 9.223372036854775807E18
            infinite + 1                 @ Infinity
            infinite - infinite          @ NaN
            nothing * 2                  @ NaN
            1 / infinite                 @ 0.0
            1.5e3                        @ 1500.0
            """)
    void calculatesFloats(String text, double expected) {
        assertEquals(expected, evaluate(text));
    }

    /**
     * Comparisons and logical operators give 1 or 0.
     *
     * @param text the expression
     * @param expected its result
     */
    @ParameterizedTest
    @CsvSource(delimiter = '@', textBlock = """
            1 == 1                       @ 1
            1 == 2                       @ 0
            1 != 2                       @ 1
            1 != 1                       @ 0
            1 < 2                        @ 1
            2 < 2                        @ 0
            2 <= 2                       @ 1
            3 <= 2                       @ 0
            3 > 2                        @ 1
            2 > 2                        @ 0
            2 >= 2                       @ 1
            1 >= 2                       @ 0
            low < high                   @ 1
            1 == 1.0                     @ 1
            half < 1                     @ 1
            9007199254740993 == 9007199254740992.0    @ 0
            9007199254740993 > 9007199254740992.0     @ 1
            0.0 == -0.0                  @ 1
            infinite > high              @ 1
            infinite == infinite         @ 1
            nothing == nothing           @ 0
            nothing != nothing           @ 1
            nothing != 1                 @ 1
            1 == nothing                 @ 0
            nothing < 1                  @ 0
            nothing <= 1                 @ 0
            nothing > 1                  @ 0
            1 >= nothing                 @ 0
            3 > 2 > 1                    @ 1
            1 < 3 > 2                    @ 0
            2 == 1 != 0                  @ 0
            3 > 2 == 1                   @ 1
            1 && 2                       @ 1
            1 && 0                       @ 0
            0 && 1                       @ 0
            1 && 2 && 0                  @ 0
            0 || 0                       @ 0
            0 || 5                       @ 1
            5 || 0                       @ 1
            1 || 1 && 0                  @ 0
            1 || 0 && 0                  @ 0
            0 && 1 || 1                  @ 0
            half && 1                    @ 1
            0.0 || -0.0                  @ 0
            nothing && 1                 @ 1
            !0                           @ 1
            !5                           @ 0
            !half                        @ 0
            !!seven                      @ 1
            !-1                          @ 0
            1 == 1 && 2 == 2             @ 1
            """)
    void compares(String text, long expected) {
        assertEquals(expected, evaluate(text));
    }

    /**
     * Only the operands that are needed are calculated (AMB-46).
     *
     * @param text the expression
     * @param expected its result
     */
    @ParameterizedTest
    @CsvSource(delimiter = '@', textBlock = """
            0 && 1 / 0                   @ 0
            1 || 1 / 0                   @ 1
            1 && 0 && 1 / 0              @ 0
            0 || 1 || 1 / 0              @ 1
            1 ? 2 : 1 / 0                @ 2
            0 ? 1 / 0 : 3                @ 3
            0 ? 1 / 0 : 1 ? 4 : 1 / 0    @ 4
            0 ? 1 : 0 ? 2 : 3            @ 3
            half ? 1 : 2                 @ 1
            zero != 0 && 10 / zero > 2   @ 0
            1 || missing                 @ 1
            1 || to_integer(1)           @ 1
            """)
    void calculatesOnlyWhatIsNeeded(String text, long expected) {
        assertEquals(expected, evaluate(text));
    }

    /**
     * Texts can be joined and compared, by the codes of their characters.
     *
     * @param text the expression
     * @param expected its result
     */
    @ParameterizedTest
    @CsvSource(delimiter = '@', quoteCharacter = '`', textBlock = """
            "a" + "b"                    @ ab
            word + word + "c"            @ ababc
            "" + word                    @ ab
            0 ? "x" : "y"                @ y
            "a" == "a"                   @ 1
            word != "ab"                 @ 0
            "a" < "b"                    @ 1
            "a" < "ab"                   @ 1
            "b" <= "a"                   @ 0
            "Z" < "a"                    @ 1
            "b" > "a"                    @ 1
            "a" >= "b"                   @ 0
            "\uFF5E" < "\uD83D\uDE00"    @ 1
            "C:\\temp"                    @ C:\\temp
            "C:\\dossier\\" + "\\n"         @ C:\\dossier\\\\n
            "\\\\" == "\\" + "\\"           @ 1
            "\\t" == "t"                  @ 0
            """)
    void handlesTexts(String text, String expected) {
        assertEquals(expected, evaluate(text).toString());
    }

    /**
     * What has no exact result fails, at the operand concerned.
     *
     * @param text the expression
     * @param code the code
     * @param column column of the failure
     */
    @ParameterizedTest
    @CsvSource(delimiter = '@', quoteCharacter = '`', textBlock = """
            high + 1                     @ ARITHMETIC_OVERFLOW @ 8
            low - 1                      @ ARITHMETIC_OVERFLOW @ 7
            low + -1                     @ ARITHMETIC_OVERFLOW @ 7
            high * 2                     @ ARITHMETIC_OVERFLOW @ 8
            low * -1                     @ ARITHMETIC_OVERFLOW @ 7
            low / -1                     @ ARITHMETIC_OVERFLOW @ 7
            -low                         @ ARITHMETIC_OVERFLOW @ 2
            2 ** 63                      @ ARITHMETIC_OVERFLOW @ 6
            2 ** 64                      @ ARITHMETIC_OVERFLOW @ 6
            2 ** 4294967296              @ ARITHMETIC_OVERFLOW @ 6
            (-2) ** 65                   @ ARITHMETIC_OVERFLOW @ 9
            2 ** high                    @ ARITHMETIC_OVERFLOW @ 6
            1 << 63                      @ ARITHMETIC_OVERFLOW @ 6
            -2 << 63                     @ ARITHMETIC_OVERFLOW @ 7
            high << 1                    @ ARITHMETIC_OVERFLOW @ 9
            1 + 2 + high                 @ ARITHMETIC_OVERFLOW @ 9
            1 / 0                        @ EVALUATION_FAILED   @ 5
            1 % zero                     @ EVALUATION_FAILED   @ 5
            1.0 / 0                      @ EVALUATION_FAILED   @ 7
            1 / 0.0                      @ EVALUATION_FAILED   @ 5
            infinite / 0                 @ EVALUATION_FAILED   @ 12
            1 << 64                      @ EVALUATION_FAILED   @ 6
            1 << -1                      @ EVALUATION_FAILED   @ 6
            1 >> 64                      @ EVALUATION_FAILED   @ 6
            1 >> -1                      @ EVALUATION_FAILED   @ 6
            1e308 * 10                   @ EVALUATION_FAILED   @ 9
            1e308 + 1e308                @ EVALUATION_FAILED   @ 9
            zero ** -1                   @ EVALUATION_FAILED   @ 9
            (-1) ** half                 @ EVALUATION_FAILED   @ 9
            half % 2                     @ EVALUATION_FAILED   @ 8
            half << 1                    @ EVALUATION_FAILED   @ 9
            1 >> half                    @ EVALUATION_FAILED   @ 6
            half & 1                     @ EVALUATION_FAILED   @ 8
            1 | half                     @ EVALUATION_FAILED   @ 5
            1 ^ half                     @ EVALUATION_FAILED   @ 5
            ~half                        @ EVALUATION_FAILED   @ 2
            ~word                        @ EVALUATION_FAILED   @ 2
            -word                        @ EVALUATION_FAILED   @ 2
            +word                        @ EVALUATION_FAILED   @ 2
            !word                        @ EVALUATION_FAILED   @ 2
            word ? 1 : 2                 @ EVALUATION_FAILED   @ 1
            word && 1                    @ EVALUATION_FAILED   @ 1
            1 && word                    @ EVALUATION_FAILED   @ 6
            0 || word                    @ EVALUATION_FAILED   @ 6
            word == 1                    @ EVALUATION_FAILED   @ 9
            1 == word                    @ EVALUATION_FAILED   @ 6
            word + 1                     @ EVALUATION_FAILED   @ 8
            1 + word                     @ EVALUATION_FAILED   @ 5
            word - word                  @ EVALUATION_FAILED   @ 8
            word * 2                     @ EVALUATION_FAILED   @ 8
            word ** 2                    @ EVALUATION_FAILED   @ 9
            1 + to_integer(1)            @ UNSUPPORTED_CONSTRUCT @ 5
            1 + system::bits             @ UNSUPPORTED_CONSTRUCT @ 5
            """)
    void refusesWhatHasNoResult(String text, ErrorCode code, int column) {
        CodecFailure failure = assertThrows(CodecFailure.class, () -> evaluate(text));
        assertEquals(code, failure.code(), failure.getMessage());
        assertEquals(column, failure.location().orElseThrow().column());
    }

    /** A failure names the operator. */
    @Test
    void namesTheOperator() {
        assertEquals("the result of '*' exceeds 64 bits",
                assertThrows(CodecFailure.class, () -> evaluate("high * 2")).getMessage());
        assertEquals("'<<' does not accept values of these kinds",
                assertThrows(CodecFailure.class, () -> evaluate("half << 1")).getMessage());
    }

    /** A failure shows no value of the message (QR-SEC-006). */
    @Test
    void showsNoValue() {
        for (String text : List.of("secret / 0", "secret << secret", "secret + word", "secret * high", "!word",
                "secret ** secret", "secret + 1e308 * 10")) {
            String message = assertThrows(CodecFailure.class, () -> evaluate(text)).getMessage();
            assertFalse(message.contains("8675309") || message.contains("ab") || message.contains("308"), message);
        }
    }

    /**
     * Each value and each operator counts for one step, and a text for its length (QR-SEC-002). The exact number
     * passes, and one less fails.
     *
     * @param text the expression
     * @param steps number of steps
     */
    @ParameterizedTest
    @CsvSource(delimiter = '@', quoteCharacter = '`', textBlock = """
            1 + 2                        @ 3
            1 + 2 - 3                    @ 5
            -seven                       @ 2
            !!seven                      @ 3
            1 ? 2 : 3                    @ 3
            0 ? 2 : 3                    @ 3
            0 ? 2 : 0 ? 3 : 4            @ 5
            1 && 1                       @ 3
            1 && 0 && 1                  @ 3
            2 ** 3 ** 2                  @ 5
            "0123456789"                 @ 3
            """)
    void countsSteps(String text, long steps) {
        evaluate(text, CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, steps));
        CodecFailure failure = assertThrows(CodecFailure.class, () ->
                evaluate(text, CodecOptions.defaults().withLimit(Limit.EVALUATION_STEPS, steps - 1)));
        assertEquals(Optional.of(Limit.EVALUATION_STEPS), failure.limit());
    }

    /** The length of a text is limited, wherever it comes from (TH-08). */
    @Test
    void limitsTexts() {
        CodecOptions options = CodecOptions.defaults().withLimit(Limit.TEXT_LENGTH, 4);
        assertEquals("abab", evaluate("word + word", options));
        for (String text : List.of("word + word + \"c\"", "\"abcde\"")) {
            CodecFailure failure = assertThrows(CodecFailure.class, () -> evaluate(text, options));
            assertEquals(ErrorCode.LIMIT_EXCEEDED, failure.code());
            assertEquals(Optional.of(Limit.TEXT_LENGTH), failure.limit());
        }
    }

    /** The values are asked for from left to right, whatever the order of the operators. */
    @Test
    void asksForFieldsFromLeftToRight() {
        List<String> asked = new ArrayList<>();
        new ExpressionEvaluator(_ -> Optional.empty(), (field, _) -> {
            asked.add(field.segments().getLast().name());
            return 1L;
        }, new LimitGuard(CodecOptions.defaults())).evaluate(Expressions.parse("zero + seven * half ** low"));
        assertEquals(List.of("zero", "seven", "half", "low"), asked);
    }

    /**
     * Calculates an expression.
     *
     * @param text the expression
     * @return its value
     */
    private static Object evaluate(String text) {
        return evaluate(text, CodecOptions.defaults());
    }

    /**
     * Calculates an expression.
     *
     * @param text the expression
     * @param options the limits
     * @return its value
     */
    private static Object evaluate(String text, CodecOptions options) {
        return new ExpressionEvaluator(
                _ -> Optional.empty(), (field, _) -> field(field), new LimitGuard(options))
                .evaluate(Expressions.parse(text));
    }

    /**
     * Gives the value of a field.
     *
     * @param field its name
     * @return the value
     */
    private static Object field(Expression.Reference field) {
        return Optional.ofNullable(FIELDS.get(field.segments().getFirst().name()))
                .orElseThrow(() -> new AssertionError("this field is not needed"));
    }
}
