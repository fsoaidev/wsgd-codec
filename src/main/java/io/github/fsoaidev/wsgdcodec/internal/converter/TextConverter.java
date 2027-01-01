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

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.DiagnosticCode;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalLong;

/**
 * Turns bytes into texts and back, with the charset chosen by the application (FR-CFG-001). Threads can share it.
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
     * Gives a text that the end of the message ends, without any end mark (AMB-05).
     *
     * @param bytes all the bytes of the text
     * @return the text, with a remark
     */
    public Converted unterminatedText(byte[] bytes) {
        Converted text = text(bytes);
        List<DiagnosticCode> remarks = new ArrayList<>(text.remarks());
        remarks.add(DiagnosticCode.UNTERMINATED_TEXT);
        return new Converted(text.value(), remarks);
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
     * Gives the bytes of a text and of its end mark: a line feed, or 0 (AMB-06).
     *
     * @param value value of the map
     * @param endsAtLine true if an end of line ends the text (F-09)
     * @return the bytes
     */
    public byte[] endedText(Object value, boolean endsAtLine) {
        byte[] bytes = encode(MapValue.text(value));
        return withMark(bytes, endsAtLine);
    }

    /**
     * Gives the bytes of a text in a field of fixed size. The caller fills the rest of the field with 0, so that a
     * huge size needs no memory (QR-SEC-003).
     *
     * @param value value of the map
     * @param size size of the field in bytes
     * @param endsAtLine true if an end of line ends the text: it is written if there is room for it
     * @return the bytes, no more than the size
     */
    public byte[] sizedText(Object value, long size, boolean endsAtLine) {
        byte[] bytes = encode(MapValue.text(value));
        if (bytes.length > size) {
            throw MapValue.doesNotFit("the text takes " + bytes.length + " bytes, and the field has " + size);
        }
        if (endsAtLine && bytes.length < size) {
            return withMark(bytes, true);
        }
        refuseMark(bytes, endsAtLine);
        return bytes;
    }

    /**
     * Gives the size of a text, without any end mark.
     *
     * @param text the text
     * @return its size in bytes, or 0 if the charset cannot hold it: it is refused when it is written
     */
    public long size(String text) {
        try {
            return encode(text).length;
        } catch (CodecFailure _) {
            return 0;
        }
    }

    /**
     * Refuses a text that a reader would take for "not provided". The caller gives {@code null} to say so.
     *
     * @param value value of the map
     * @param noStatement the no-statement value
     */
    public static void refuseNoStatement(Object value, String noStatement) {
        if (noStatement.equals(value)) {
            throw MapValue.doesNotFit("the value is written as the no-statement value, which is read as null");
        }
    }

    /**
     * Tells whether a field can hold a text.
     *
     * @param text the text
     * @param size size of the field in bytes, or empty if it is not known
     * @return true if a reader can find this text
     */
    public boolean canHold(String text, OptionalLong size) {
        if (!charset.canEncode()) {
            // Only a reader uses it.
            return true;
        }
        try {
            return encode(text).length <= size.orElse(Long.MAX_VALUE);
        } catch (CodecFailure _) {
            return false;
        }
    }

    /**
     * Adds an end mark.
     *
     * @param bytes bytes of the text
     * @param endsAtLine true for a line feed, false for 0
     * @return the bytes with the mark
     */
    private static byte[] withMark(byte[] bytes, boolean endsAtLine) {
        refuseMark(bytes, endsAtLine);
        if (endsAtLine && withoutCarriageReturn(bytes).length != bytes.length) {
            throw MapValue.doesNotFit("a carriage return at the end of the text would be read as its end mark");
        }
        byte[] marked = Arrays.copyOf(bytes, bytes.length + 1);
        marked[bytes.length] = (byte) (endsAtLine ? '\n' : 0);
        return marked;
    }

    /**
     * Refuses a text that a reader would cut (FR-ENC-009).
     *
     * @param bytes bytes of the text
     * @param endsAtLine true if a line feed ends the text too
     */
    private static void refuseMark(byte[] bytes, boolean endsAtLine) {
        for (byte one : bytes) {
            if (one == 0 || endsAtLine && one == '\n') {
                throw MapValue.doesNotFit("the text holds a byte that ends it: 0, or a line feed in a 'string_nl'");
            }
        }
    }

    /**
     * Encodes a text, without replacing any character.
     *
     * @param text the text
     * @return its bytes
     */
    private byte[] encode(String text) {
        if (!charset.canEncode()) {
            throw CodecFailure.because(ErrorCode.UNSUPPORTED_CONSTRUCT,
                    "the charset " + charset.name() + " can only be read").build();
        }
        byte[] bytes;
        try {
            ByteBuffer encoded = charset.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .encode(CharBuffer.wrap(text));
            bytes = new byte[encoded.remaining()];
            encoded.get(bytes);
        } catch (CharacterCodingException _) {
            throw unsuitable();
        }
        // A few charsets give two characters the same bytes: the text would change.
        if (!new String(bytes, charset).equals(text)) {
            throw unsuitable();
        }
        return bytes;
    }

    /**
     * Creates the failure of a text that the charset cannot hold.
     *
     * @return the failure, to be thrown
     */
    private CodecFailure unsuitable() {
        return MapValue.doesNotFit("the charset " + charset.name() + " cannot hold every character of the text");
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
