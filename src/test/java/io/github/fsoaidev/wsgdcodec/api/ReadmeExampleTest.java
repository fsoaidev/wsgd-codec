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
package io.github.fsoaidev.wsgdcodec.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.Diagnostic;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Runs the example of the README, with the files and the result that the README shows
 * (FR-DSC-001, FR-DEC-001, FR-DEC-004, FR-DIA-002, QR-INT-001).
 */
class ReadmeExampleTest {

    /** Block of the README, with the language that follows its opening line. */
    private static final Pattern BLOCK = Pattern.compile("(?ms)^```(\\w+)\\R(.*?)^```$");

    /** Folder of the test. */
    @TempDir
    private Path folder;

    /** Contents of the blocks: the two files, then the code and the result of the check, then those of decoding. */
    private List<String> blocks;

    /**
     * Reads the README, and writes the two files of the example.
     *
     * @throws IOException if a file cannot be read or written
     */
    @BeforeEach
    void readExample() throws IOException {
        String text = Files.readString(Path.of("README.md")).replace("\r\n", "\n");
        Matcher block = BLOCK.matcher(text.substring(text.indexOf("## Example")));
        blocks = block.results().limit(7).map(one -> one.group(2)).toList();
        Files.writeString(folder.resolve("greenhouse.wsgd"), blocks.get(0));
        Files.writeString(folder.resolve("greenhouse.fdesc"), blocks.get(1));
    }

    /**
     * The code of the README is the code that these tests run.
     *
     * @throws IOException if this file cannot be read
     */
    @Test
    void showsTheCodeThatRuns() throws IOException {
        Path file = Path.of("src", "test", "java", "io", "github", "fsoaidev", "wsgdcodec", "api",
                "ReadmeExampleTest.java");
        String source = Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertEquals(blocks.get(2), methodOf(source, "check"));
        assertEquals(blocks.get(4), methodOf(source, "decode"));
    }

    /**
     * Finds the code of a method.
     *
     * @param source text of this file
     * @param name name of the method
     * @return the code, without its margin
     */
    private static String methodOf(String source, String name) {
        int start = source.indexOf("\n    static List<String> " + name + "(") + 1;
        String method = source.substring(start, source.indexOf("\n    }\n", start) + "\n    }\n".length());
        return method.replaceAll("(?m)^ {4}", "");
    }

    /** The messages give the values and the diagnostics that the README shows. */
    @Test
    void decodesTheMessagesShown() {
        Path file = folder.resolve("greenhouse.wsgd");
        assertEquals(blocks.get(5).lines().toList(), decode(file, "01 05 00 eb ff ff"));
        assertEquals(blocks.get(6).lines().toList(), decode(file, "02 05 03 00"));
    }

    /**
     * A message that is too short gives the error that the README shows.
     *
     * @throws IOException if the README cannot be read
     */
    @Test
    void givesTheDecodingErrorShown() throws IOException {
        List<String> lines = decode(folder.resolve("greenhouse.wsgd"), "01 05 00");
        assertEquals(1, lines.size());
        String readme = Files.readString(Path.of("README.md")).replaceAll("\\s+", " ");
        assertEquals(true, readme.contains("`" + lines.getFirst() + "`"), lines.getFirst());
        for (String message : List.of("`01 05 00 eb ff ff`", "`02 05 03 00`", "`01 05 00`")) {
            assertEquals(true, readme.contains(message), message);
        }
    }

    /** The example gives the result that the README shows. */
    @Test
    void givesTheResultShown() {
        assertEquals(blocks.get(3).lines().toList(), check(folder.resolve("greenhouse.wsgd")));
    }

    /**
     * A wrong description gives the error that the README shows.
     *
     * @throws IOException if the file cannot be written
     */
    @Test
    void givesTheErrorShown() throws IOException {
        Files.writeString(folder.resolve("greenhouse.fdesc"), blocks.get(1).replace("uint16{", "uint61{"));
        List<String> lines = check(folder.resolve("greenhouse.wsgd"));
        assertEquals(1, lines.size());
        String readme = Files.readString(Path.of("README.md")).replaceAll("\\s+", " ");
        assertEquals(true, readme.contains("`" + lines.getFirst() + "`"), lines.getFirst());
    }

    /**
     * Checks a description. This is the code shown by the README.
     *
     * @param protocolFile the protocol file
     * @return the lines to show
     */
    static List<String> check(Path protocolFile) {
        List<String> lines = new ArrayList<>();
        try {
            WsgdCodec codec = WsgdCodec.load(protocolFile);
            lines.add("Loaded: " + codec.protocol().name());
            for (Diagnostic one : codec.loadDiagnostics().kept()) {
                lines.add(one.level() + " " + one.code() + ": " + one.text());
            }
        } catch (DescriptionException e) {
            // The place is empty when the protocol file itself cannot be read.
            String place = e.location().map(at -> at.file() + ":" + at.line() + ":" + at.column() + ": ").orElse("");
            lines.add(place + e.code() + ": " + e.getMessage());
        }
        return lines;
    }

    /**
     * Decodes a message. This is the code shown by the README.
     *
     * @param protocolFile the protocol file
     * @param hexadecimal the bytes of the message
     * @return the lines to show
     */
    static List<String> decode(Path protocolFile, String hexadecimal) {
        WsgdCodec codec = WsgdCodec.load(protocolFile);
        ByteBuffer message = ByteBuffer.wrap(HexFormat.ofDelimiter(" ").parseHex(hexadecimal));
        List<String> lines = new ArrayList<>();
        try {
            DecodeResult result = codec.decode(message);
            result.values().forEach((key, value) -> lines.add(key + " = " + value));
            for (Diagnostic one : result.diagnostics().kept()) {
                lines.add(one.level() + " " + one.code() + " " + one.key().orElse("") + ": " + one.text());
            }
        } catch (DecodeException e) {
            lines.add(e.code() + " " + e.key().orElse("") + ": " + e.getMessage());
        }
        return lines;
    }
}
