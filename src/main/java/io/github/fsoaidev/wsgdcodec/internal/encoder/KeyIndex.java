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
package io.github.fsoaidev.wsgdcodec.internal.encoder;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongConsumer;

/**
 * Indexes that the keys of a map hold, sorted by path: they tell how many elements each array has (FR-ENC-016).
 */
final class KeyIndex {

    /** Largest number of digits of an index. */
    private static final int LARGEST_DIGITS = 18;

    /** Path that every key goes through. */
    private final Node root = new Node();

    /** Largest number of elements of a message. */
    private final long maximum;

    /**
     * Path that a key at least goes through.
     */
    private static final class Node {

        /** Paths that go on with a name, or with a number that makes a key unique. */
        private final Map<String, Node> names = new HashMap<>();

        /** Paths that go on with an index. */
        private final Map<Long, Node> elements = new HashMap<>();
    }

    /**
     * Reads the keys. Fails if an index is so large that no message can hold the element.
     *
     * @param keys the keys
     * @param options gives the largest number of elements
     * @param counter receives the number of steps of the work
     */
    KeyIndex(Collection<String> keys, CodecOptions options, LongConsumer counter) {
        maximum = options.limit(Limit.LOOP_ITERATIONS);
        for (String key : keys) {
            counter.accept(key.length());
            add(key);
        }
    }

    /**
     * Adds a key.
     *
     * @param key the key
     */
    private void add(String key) {
        Node node = root;
        int start = 0;
        while (start < key.length()) {
            int end = endOf(key, start);
            String part = key.substring(start, end);
            long index = indexOf(part);
            if (index >= maximum) {
                throw CodecFailure.because(ErrorCode.LIMIT_EXCEEDED, "the limit " + Limit.LOOP_ITERATIONS
                        + " is exceeded: at most " + maximum).limit(Limit.LOOP_ITERATIONS).key(key).build();
            }
            node = index < 0 ? node.names.computeIfAbsent(part, _ -> new Node())
                    : node.elements.computeIfAbsent(index, _ -> new Node());
            start = end;
        }
    }

    /**
     * Finds the end of a part of a path: a name with the dot before it, an index with its brackets, or a number that
     * makes a key unique after an index.
     *
     * @param path the path
     * @param start start of the part
     * @return its end
     */
    private static int endOf(String path, int start) {
        int end = start + 1;
        while (end < path.length() && path.charAt(end) != '.' && path.charAt(end) != '['
                && !(path.charAt(end) == '#' && path.charAt(end - 1) == ']')) {
            end++;
        }
        return end;
    }

    /**
     * Reads an index.
     *
     * @param part part of a path
     * @return the index, or -1 if this part is not one
     */
    private static long indexOf(String part) {
        if (part.charAt(0) != '[' || part.charAt(part.length() - 1) != ']' || part.length() < 3
                || part.charAt(1) == '0' && part.length() > 3) {
            return -1;
        }
        String digits = part.substring(1, part.length() - 1);
        for (int at = 0; at < digits.length(); at++) {
            if (digits.charAt(at) < '0' || digits.charAt(at) > '9') {
                return -1;
            }
        }
        return digits.length() > LARGEST_DIGITS ? Long.MAX_VALUE : Long.parseLong(digits);
    }

    /**
     * Finds a path.
     *
     * @param path the path
     * @return what the keys hold there, or {@code null}
     */
    private Node find(String path) {
        Node node = root;
        for (int start = 0; start < path.length() && node != null;) {
            int end = endOf(path, start);
            String part = path.substring(start, end);
            long index = indexOf(part);
            node = index < 0 ? node.names.get(part) : node.elements.get(index);
            start = end;
        }
        return node;
    }

    /**
     * Tells whether a key goes through a path.
     *
     * @param path the path
     * @return true if one does
     */
    boolean holds(String path) {
        return find(path) != null;
    }

    /**
     * Counts the elements that the keys give to an array: for each dimension apart, the highest index plus one.
     *
     * @param path path of the array
     * @param dimensions number of its dimensions
     * @return the number of elements of each dimension, in the order of the text; all 0 without any element
     */
    long[] counts(String path, int dimensions) {
        long[] counts = new long[dimensions];
        Node array = find(path);
        List<Node> level = array == null ? List.of() : List.of(array);
        for (int depth = 0; depth < dimensions; depth++) {
            List<Node> next = new ArrayList<>();
            for (Node node : level) {
                for (Map.Entry<Long, Node> element : node.elements.entrySet()) {
                    counts[depth] = Math.max(counts[depth], element.getKey() + 1);
                    next.add(element.getValue());
                }
            }
            level = next;
        }
        return counts;
    }
}
