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

import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.internal.diagnostics.DiagnosticCollector;
import io.github.fsoaidev.wsgdcodec.internal.loader.DescriptionLoader;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/**
 * Reads expressions for the tests, with the parser of the library.
 */
final class Expressions {

    /** Description that holds the expression, alone at the start of a line. */
    private static final String AROUND = """
            MSG_HEADER_TYPE Header
            MSG_ID_FIELD_NAME kind
            MSG_MAIN_TYPE Body
            PROTO_TYPE_DEFINITIONS
            struct Header { uint8 kind; }
            struct Body {
            int64 zero; int64 seven; int64 low; int64 high; float64 half; string word; float64 nothing;
            float64 infinite; int64 secret; int64 missing;
            var int64 result =
            %s;
            }
            """;

    /** Not used: this class has only static methods. */
    private Expressions() {
    }

    /**
     * Reads an expression. Its columns are those of the text.
     *
     * @param text the expression
     * @return the expression, not calculated
     */
    static Expression parse(String text) {
        byte[] file = AROUND.formatted(text).getBytes(StandardCharsets.UTF_8);
        Description description = DescriptionLoader.load(_ -> new ByteArrayInputStream(file), "sample.wsgd",
                CodecOptions.defaults(), new DiagnosticCollector(1));
        TypeDefinition.Structure body = (TypeDefinition.Structure) description.types().get("Body");
        return ((Statement.Variable) body.body().getLast()).value();
    }
}
