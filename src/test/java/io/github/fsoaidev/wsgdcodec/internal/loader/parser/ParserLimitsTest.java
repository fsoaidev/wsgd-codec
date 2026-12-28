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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescLexer;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.FdescParser;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.WsgdFileLexer;
import io.github.fsoaidev.wsgdcodec.internal.loader.generated.WsgdFileParser;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.Lexer;
import org.antlr.v4.runtime.Parser;
import org.antlr.v4.runtime.atn.ATNConfigSet;
import org.antlr.v4.runtime.atn.DecisionInfo;
import org.antlr.v4.runtime.atn.PredictionMode;
import org.antlr.v4.runtime.dfa.DFA;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Bounds the work of the parsers: depth, look-ahead and ambiguity (QR-SEC-002, TH-01, TH-03).
 */
class ParserLimitsTest {

    /** Nesting accepted by default. */
    private static final int DEPTH = (int) Limit.TEXT_NESTING.defaultValue();

    /** Words that a decision may read ahead. More would let a crafted text make the time explode. */
    private static final long MAXIMUM_LOOK_AHEAD = 4;

    /** Stack given to the deepest accepted text, in bytes. Threads usually have 512 KiB or more. */
    private static final long SMALL_STACK = 512 * 1024;

    /**
     * Texts that nest at will, one for each word that opens a level.
     *
     * @return functions from a depth to a format file
     */
    static Stream<IntFunction<String>> nestedTexts() {
        return Stream.of(
                depth -> expression("(".repeat(depth) + "1" + ")".repeat(depth)),
                depth -> expression("a" + "[b".repeat(depth) + "]".repeat(depth)),
                depth -> expression("f(".repeat(depth) + ")".repeat(depth)),
                depth -> expression("1?".repeat(depth) + "1" + ":1".repeat(depth)),
                depth -> "struct A " + "{ struct ".repeat(depth - 1) + "{ }" + " a; }".repeat(depth - 1),
                depth -> "struct A " + "{ if (a) ".repeat(depth - 1) + "{ }" + " }".repeat(depth - 1),
                depth -> "struct A { " + "do { ".repeat(depth - 1) + "} while (a); ".repeat(depth - 1) + "}");
    }

    /**
     * Long texts without nesting. None may be slow or fill the stack.
     *
     * @return functions from a length to a format file
     */
    static Stream<IntFunction<String>> longTexts() {
        return Stream.of(
                length -> expression("1" + "+1*2".repeat(length)),
                length -> expression("-".repeat(length) + "1"),
                length -> expression("2" + "**2".repeat(length)),
                length -> expression("a?b:".repeat(length) + "c"),
                length -> expression("a" + ".a".repeat(length)),
                length -> expression("f(1" + ",1".repeat(length) + ")"),
                length -> "struct A { " + "uint8{min=1:max=2}[3] a; ".repeat(length) + "}",
                length -> "struct A { if (a) { } " + "else if (a) { } ".repeat(length) + "}",
                length -> "struct A { uint8{d=" + "x:".repeat(length) + "} a; }",
                length -> "enum32 A { " + "a - ".repeat(length) + "}",
                length -> "struct A { } ".repeat(length),
                length -> "switch A { " + "case 1 : ".repeat(length) + "}",
                length -> "#".repeat(length) + "\n" + "\n".repeat(length));
    }

    /**
     * The limit itself passes, even on a small stack, and one more level fails.
     *
     * @param text function from a depth to a format file
     * @throws InterruptedException never
     */
    @ParameterizedTest
    @MethodSource("nestedTexts")
    void appliesTheNestingLimit(IntFunction<String> text) throws InterruptedException {
        DescriptionParser parser = new DescriptionParser(DEPTH);
        // The expression samples already use one level for the structure.
        int used = text.apply(DEPTH).startsWith("struct Holder") ? DEPTH - 1 : DEPTH;
        assertEquals(Optional.empty(), failureOnSmallStack(() ->
                parser.parseFormatFile(SourceText.ofFile("deep", text.apply(used)))));

        CodecFailure failure = assertThrows(CodecFailure.class, () ->
                parser.parseFormatFile(SourceText.ofFile("deep", text.apply(used + 1))));
        assertEquals(ErrorCode.LIMIT_EXCEEDED, failure.code());
        assertEquals(Optional.of(Limit.TEXT_NESTING), failure.limit());
        assertEquals("the text has more than 200 levels of nesting", failure.getMessage());
        assertTrue(failure.location().isPresent());
    }

    /**
     * A hostile depth is refused before the parser runs (TH-01).
     *
     * @param text function from a depth to a format file
     * @throws InterruptedException never
     */
    @ParameterizedTest
    @MethodSource("nestedTexts")
    void refusesHostileDepth(IntFunction<String> text) throws InterruptedException {
        DescriptionParser parser = new DescriptionParser(DEPTH);
        Throwable failure = failureOnSmallStack(() ->
                parser.parseFormatFile(SourceText.ofFile("hostile", text.apply(100_001)))).orElseThrow();
        assertEquals(ErrorCode.LIMIT_EXCEEDED, ((CodecFailure) failure).code());
    }

    /** Levels that were closed do not count, whatever word closes them. */
    @Test
    void countsOnlyOpenLevels() {
        DescriptionParser parser = new DescriptionParser(3);
        String flat = "(a ? b : c) + d[e] + (f ? g : h) + (i)";
        assertEquals(1, parser.parseFormatFile(SourceText.ofFile("a", expression(flat))).definition().size());
        assertEquals(1, parser.parseFormatFile(SourceText.ofFile("a",
                "struct A { uint8{d=a}{d=b}{d=c}{d=d} a; switch (a) { case 1 : case 2 : } }")).definition().size());
        // A '?' that is never answered ends with its parenthesis: the error is one of syntax, not of depth.
        CodecFailure failure = assertThrows(CodecFailure.class, () ->
                parser.parseFormatFile(SourceText.ofFile("a", expression("(a ?) + (a ?) + (a ?) + (a ?)"))));
        assertEquals(ErrorCode.SYNTAX_ERROR, failure.code());
        assertThrows(CodecFailure.class, () -> parser.parseFormatFile(SourceText.ofFile("a", "} ) ] : struct")));
    }

    /**
     * The work of the parser grows like the text, and the stack does not grow at all (TH-03).
     *
     * @param text function from a length to a format file
     * @throws InterruptedException never
     */
    @ParameterizedTest
    @MethodSource("longTexts")
    void staysLinearOnLongTexts(IntFunction<String> text) throws InterruptedException {
        long small = work(text.apply(1_000));
        long large = work(text.apply(10_000));
        assertTrue(large <= 11 * small + 1_000, () -> "work went from " + small + " to " + large);
        assertEquals(Optional.empty(), failureOnSmallStack(() ->
                new DescriptionParser(DEPTH).parseFormatFile(SourceText.ofFile("long", text.apply(10_000)))));
    }

    /**
     * No construct can be read in two ways, and each decision reads few words ahead.
     *
     * @param sample sample of a format file
     */
    @ParameterizedTest
    @FieldSource("io.github.fsoaidev.wsgdcodec.internal.loader.parser.ConstructSamples#FORMAT")
    void formatGrammarIsNotAmbiguous(ConstructSamples.Sample sample) {
        profile(new FdescLexer(CharStreams.fromString(sample.text())), FdescParser::new, FdescParser::formatFile);
    }

    /**
     * Same check for the grammar of the protocol file.
     *
     * @param sample sample of a protocol file
     */
    @ParameterizedTest
    @FieldSource("io.github.fsoaidev.wsgdcodec.internal.loader.parser.ConstructSamples#PROTOCOL")
    void protocolGrammarIsNotAmbiguous(ConstructSamples.Sample sample) {
        profile(new WsgdFileLexer(CharStreams.fromString(sample.text())), WsgdFileParser::new,
                WsgdFileParser::protocolFile);
    }

    /**
     * Wraps an expression in a format file.
     *
     * @param text the expression
     * @return the file
     */
    private static String expression(String text) {
        return "struct Holder { set a = " + text + "; }";
    }

    /**
     * Measures the work of the parser on a format file.
     *
     * @param text content of the file
     * @return number of words read ahead, over all decisions
     */
    private static long work(String text) {
        return Arrays.stream(profile(new FdescLexer(CharStreams.fromString(text)), FdescParser::new,
                FdescParser::formatFile)).mapToLong(one -> one.SLL_TotalLook + one.LL_TotalLook).sum();
    }

    /**
     * Parses a text with every check of ANTLR turned on.
     *
     * @param <T> type of the parser
     * @param lexer lexer of the text
     * @param constructor constructor of the parser
     * @param rule rule to apply
     * @return measures of each decision
     */
    private static <T extends Parser> DecisionInfo[] profile(
            Lexer lexer, Function<CommonTokenStream, T> constructor, Consumer<T> rule) {
        T parser = constructor.apply(new CommonTokenStream(lexer));
        parser.setProfile(true);
        parser.getInterpreter().setPredictionMode(PredictionMode.LL_EXACT_AMBIG_DETECTION);
        parser.addErrorListener(new BaseErrorListener() {
            /**
             * Fails: a text can be read in two ways.
             *
             * @param recognizer the parser
             * @param dfa the decision
             * @param startIndex first word
             * @param stopIndex last word
             * @param exact not used
             * @param alternatives the possible readings
             * @param configs not used
             */
            @Override
            public void reportAmbiguity(Parser recognizer, DFA dfa, int startIndex, int stopIndex, boolean exact,
                    BitSet alternatives, ATNConfigSet configs) {
                fail("ambiguity in " + recognizer.getRuleNames()[dfa.atnStartState.ruleIndex] + ": " + alternatives);
            }
        });
        rule.accept(parser);
        assertEquals(0, parser.getNumberOfSyntaxErrors());
        DecisionInfo[] decisions = parser.getParseInfo().getDecisionInfo();
        for (DecisionInfo decision : decisions) {
            assertTrue(Math.max(decision.SLL_MaxLook, decision.LL_MaxLook) <= MAXIMUM_LOOK_AHEAD, () ->
                    "decision " + decision.decision + " reads too far: " + decision);
        }
        return decisions;
    }

    /**
     * Runs an analysis in a thread that has a small stack.
     *
     * @param analysis the analysis
     * @return what it threw, if anything
     * @throws InterruptedException never
     */
    private static Optional<Throwable> failureOnSmallStack(Runnable analysis) throws InterruptedException {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(null, analysis, "small-stack", SMALL_STACK);
        thread.setUncaughtExceptionHandler((ignored, thrown) -> failure.set(thrown));
        thread.start();
        thread.join();
        return Optional.ofNullable(failure.get());
    }
}
