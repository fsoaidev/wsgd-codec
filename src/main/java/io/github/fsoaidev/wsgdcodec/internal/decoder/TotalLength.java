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
package io.github.fsoaidev.wsgdcodec.internal.decoder;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldNames;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.FieldValue;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.PlainValues;
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Seen;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.length.LengthSum;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.util.Optional;
import java.util.function.Function;

/**
 * Calculates the length of one message from its header: a sum of fields and numbers (FR-DEC-006). Used once.
 */
final class TotalLength {

    /** Finds the values of the header. */
    private final Function<Expression.Reference, Seen> header;

    /** First field used, which a failure names. */
    private Optional<Seen> field = Optional.empty();

    /**
     * Prepares the calculation.
     *
     * @param header finds the values of the header
     */
    TotalLength(Function<Expression.Reference, Seen> header) {
        this.header = header;
    }

    /**
     * Calculates the length.
     *
     * @param expression the expression of the description
     * @param headerSize size of the header in bytes: a message cannot be shorter
     * @param available number of bytes before the limit of the buffer
     * @return the length in bytes
     */
    int calculate(Expression expression, long headerSize, int available) {
        LengthSum sum = LengthSum.of(expression).orElseThrow(() -> FieldNames.unsupported(expression));
        long length;
        try {
            length = sum.calculate(this::value);
        } catch (ArithmeticException _) {
            throw invalid("the total length exceeds 64 bits", expression);
        }
        if (length < headerSize || length > available) {
            throw invalid("the total length is " + length + " bytes, with a header of " + headerSize + " bytes and "
                    + available + " bytes in the buffer", expression);
        }
        return (int) length;
    }

    /**
     * Gives the value of a field.
     *
     * @param reference name of the field
     * @return its value
     */
    private long value(Expression.Reference reference) {
        Seen found = header.apply(reference);
        if (field.isEmpty()) {
            field = Optional.of(found);
        }
        if (PlainValues.comparable(FieldValue.raw(found.content())) instanceof Long number) {
            return number;
        }
        throw invalid("the total length is not a whole number of bytes", reference);
    }

    /**
     * Creates the failure of a wrong length.
     *
     * @param text explanation
     * @param expression the expression
     * @return the failure, to be thrown
     */
    private CodecFailure invalid(String text, Expression expression) {
        CodecFailure.Builder failure = CodecFailure.because(ErrorCode.INVALID_MESSAGE_LENGTH, text)
                .location(expression.location());
        field.ifPresent(one -> failure.key(one.key()).bitOffset(one.bitOffset()));
        return failure.build();
    }
}
