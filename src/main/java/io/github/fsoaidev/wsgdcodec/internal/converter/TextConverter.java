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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Turns bytes into texts, with the charset chosen by the application (FR-CFG-001). Threads can share it.
 */
public final class TextConverter {

    /** Charset of the texts. */
    private final Charset charset;

    /**
     * Creates a converter.
     *
     * @param charset charset of the texts
     */
    public TextConverter(Charset charset) {
        this.charset = charset;
    }

    /**
     * Gives the text of some bytes.
     *
     * @param bytes all the bytes of the text
     * @return the text, with a remark if some bytes do not suit the charset. They are replaced
     */
    public Converted text(byte[] bytes) {
        return new Converted(new String(bytes, charset),
                isValid(bytes) ? List.of() : List.of(DiagnosticCode.MALFORMED_TEXT));
    }

    /**
     * Gives the text held by a field of fixed size. It stops at the first end mark, or fills the field (F-08).
     *
     * @param field all the bytes of the field
     * @param endsAtLine true if an end of line ends the text too (F-09)
     * @return the text, with a remark if bytes that are not 0 follow its end mark
     */
    public Converted fixedSizeText(byte[] field, boolean endsAtLine) {
        int length = 0;
        while (length < field.length && field[length] != 0 && !(endsAtLine && field[length] == '\n')) {
            length++;
        }
        boolean isDiscarding = false;
        for (int i = length + 1; i < field.length; i++) {
            isDiscarding |= field[i] != 0;
        }
        boolean endsWithLine = length < field.length && field[length] == '\n';
        byte[] kept = Arrays.copyOf(field, length);
        Converted text = text(endsWithLine ? withoutCarriageReturn(kept) : kept);
        if (!isDiscarding) {
            return text;
        }
        List<DiagnosticCode> remarks = new ArrayList<>(text.remarks());
        remarks.add(DiagnosticCode.DISCARDED_BITS);
        return new Converted(text.value(), remarks);
    }

    /**
     * Leaves out the carriage return that belongs to an end of line.
     *
     * @param line bytes that precede a line feed
     * @return the bytes of the text
     */
    public static byte[] withoutCarriageReturn(byte[] line) {
        boolean hasReturn = line.length > 0 && line[line.length - 1] == '\r';
        return hasReturn ? Arrays.copyOf(line, line.length - 1) : line;
    }

    /**
     * Tells whether some bytes suit the charset.
     *
     * @param bytes the bytes
     * @return true if none has to be replaced
     */
    private boolean isValid(byte[] bytes) {
        try {
            charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }
}
