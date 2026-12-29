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

import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.internal.diagnostics.DiagnosticCollector;
import io.github.fsoaidev.wsgdcodec.internal.loader.DescriptionLoader;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link ConstantCalculator}: the results are kept in the description, for the parts of the engine that use
 * them later (ADR 0029).
 */
class ConstantCalculatorTest {

    /** Description with constants and a function. */
    private static final String TEXT = """
            MSG_HEADER_TYPE Header
            MSG_ID_FIELD_NAME kind
            MSG_MAIN_TYPE Header
            PROTO_TYPE_DEFINITIONS byte_order big_endian;
            const uint8 A::two = 1 + 1;
            const float64 A::three = A::two + 1;
            const string A::word = "a" + "b";
            const uint8 A::later = to_integer("1");
            struct Header { uint8 kind; }
            function int8 twice (in frame data, in int8 a = A::two * 3) { return A::two; }
            """;

    /** Constants and functions keep their order, with their values. */
    @Test
    void keepsTheResults() {
        DiagnosticCollector diagnostics = new DiagnosticCollector(10);
        CodecOptions options = CodecOptions.defaults();
        Description loaded = DescriptionLoader.load(
                _ -> new ByteArrayInputStream(TEXT.getBytes(StandardCharsets.UTF_8)), "a.wsgd", options, diagnostics);
        Description calculated = ConstantCalculator.calculate(loaded, options, diagnostics::add);

        assertEquals(List.of("A::two", "A::three", "A::word", "A::later"),
                List.copyOf(calculated.constants().keySet()));
        assertEquals("2, 3.0, Optional[ab], call", String.join(", ", calculated.constants().values().stream()
                .map(one -> show(one.value())).toList()));
        var function = calculated.functions().get("twice");
        assertEquals("6", show(function.parameters().getLast().defaultValue().orElseThrow()));
        assertEquals(Optional.of("2"), function.body().stream().map(Statement.Return.class::cast)
                .map(one -> show(one.value().orElseThrow())).findFirst());
    }

    /**
     * Shows a value.
     *
     * @param expression the value
     * @return its text, or "call" for a function
     */
    private static String show(Expression expression) {
        return switch (expression) {
            case Expression.IntegerValue number -> Long.toString(number.value());
            case Expression.FloatValue number -> Double.toString(number.value());
            case Expression.TextValue text -> text.content().toString();
            case Expression.Call _ -> "call";
            default -> throw new AssertionError("not calculated");
        };
    }
}
