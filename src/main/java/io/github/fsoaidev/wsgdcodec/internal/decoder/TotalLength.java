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
import io.github.fsoaidev.wsgdcodec.internal.evaluator.Seen;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;

/**
 * Calculates the length of one message from its header: any expression on its fields (FR-DEC-006).
 *
 * @param header the header, once decoded
 */
record TotalLength(ContentDecoder header) {

    /**
     * Calculates the length.
     *
     * @param expression the expression of the description
     * @param headerSize size of the header in bytes: a message cannot be shorter
     * @param available number of bytes before the limit of the buffer
     * @return the length in bytes
     */
    int calculate(Expression expression, long headerSize, int available) {
        Object result;
        try {
            result = header.calculate(expression);
        } catch (CodecFailure failure) {
            if (failure.code() == ErrorCode.ARITHMETIC_OVERFLOW) {
                throw invalid("the total length exceeds 64 bits", expression);
            }
            throw failure;
        }
        // A float is refused even if it is whole, as the other sizes (ADR 0033).
        if (!(result instanceof Long length)) {
            throw invalid("the total length is not an integer", expression);
        }
        if (length < headerSize || length > available) {
            throw invalid("the total length is " + length + " bytes, with a header of " + headerSize + " bytes and "
                    + available + " bytes in the buffer", expression);
        }
        return length.intValue();
    }

    /**
     * Creates the failure of a wrong length. It names the first field used that has a key.
     *
     * @param text explanation
     * @param expression the expression
     * @return the failure, to be thrown
     */
    private CodecFailure invalid(String text, Expression expression) {
        CodecFailure.Builder failure = CodecFailure.because(ErrorCode.INVALID_MESSAGE_LENGTH, text)
                .location(expression.location());
        for (Expression.Reference name : FieldNames.in(expression)) {
            try {
                Seen field = header.find(name);
                if (!field.key().isEmpty()) {
                    return failure.key(field.key()).bitOffset(field.bitOffset()).build();
                }
            } catch (CodecFailure _) {
                // Not needed by this message, or with a calculated index: the next one may do.
            }
        }
        return failure.build();
    }
}
