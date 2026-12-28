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
package io.github.fsoaidev.wsgdcodec.internal.loader;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostics;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.diagnostics.DiagnosticCollector;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.spi.DescriptionSource;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.NoSuchFileException;
import java.util.Map;

/**
 * Complete original description, made of a small part under test and of what it needs (QR-LEG-001).
 */
final class Sample {

    /** Name of the protocol file. */
    static final String PROTOCOL_FILE = "sample.wsgd";

    /** Name of the format file. */
    static final String FORMAT_FILE = "sample.fdesc";

    /** Settings needed by every description. */
    static final String SETTINGS = """
            MSG_HEADER_TYPE Header
            MSG_ID_FIELD_NAME kind
            MSG_MAIN_TYPE Body
            """;

    /** Definitions that the part under test can use. */
    static final String PRELUDE = """
            byte_order big_endian;
            enum8 Weather { clear 0 rain 1 }
            struct Point { int8 x; int8 y; }
            struct Header { uint8 kind; uint8 size; }
            """;

    /** Not used: this class has only static methods. */
    private Sample() {
    }

    /**
     * Gives the format file for some definitions.
     *
     * @param definitions the definitions under test
     * @return the text of the file
     */
    static String withDefinitions(String definitions) {
        return PRELUDE + definitions + "\nstruct Body { Header header; }\n";
    }

    /**
     * Gives the format file for some content of a structure.
     *
     * @param content the content under test
     * @return the text of the file
     */
    static String withContent(String content) {
        return PRELUDE + "struct Body { Header header; uint8 count;\n" + content + "\n}\n";
    }

    /**
     * Gives a source that holds files.
     *
     * @param files the texts, by name
     * @return the source
     */
    static DescriptionSource source(Map<String, String> files) {
        return name -> {
            String text = files.get(name);
            if (text == null) {
                throw new NoSuchFileException(name);
            }
            return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
        };
    }

    /**
     * Gives the source of a description made of two files.
     *
     * @param settings settings of the protocol file
     * @param format text of the format file
     * @return the source
     */
    static DescriptionSource source(String settings, String format) {
        return source(Map.of(
                PROTOCOL_FILE, settings + "PROTO_TYPE_DEFINITIONS\ninclude " + FORMAT_FILE + ";\n",
                FORMAT_FILE, format));
    }

    /**
     * Result of a loading.
     *
     * @param description the model
     * @param diagnostics the diagnostics
     */
    record Loaded(Description description, Diagnostics diagnostics) {
    }

    /**
     * Loads a source.
     *
     * @param source the source
     * @param options the options
     * @return the result
     */
    static Loaded load(DescriptionSource source, CodecOptions options) {
        DiagnosticCollector diagnostics = new DiagnosticCollector(options.limit(Limit.KEPT_DIAGNOSTICS));
        Description description = DescriptionLoader.load(source, PROTOCOL_FILE, options, diagnostics);
        return new Loaded(description, diagnostics.snapshot());
    }

    /**
     * Loads a description with the default settings and options.
     *
     * @param format text of the format file
     * @return the result
     */
    static Loaded load(String format) {
        return load(source(SETTINGS, format), CodecOptions.defaults());
    }
}
