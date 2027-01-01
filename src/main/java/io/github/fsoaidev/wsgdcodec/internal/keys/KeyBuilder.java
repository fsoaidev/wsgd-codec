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
package io.github.fsoaidev.wsgdcodec.internal.keys;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Follows the place of the fields in a message, and gives their keys (FR-MAP-001 to FR-MAP-003). Used by one
 * thread, for one message.
 *
 * <p>Each method that goes deeper gives a mark. {@link #leave} takes this mark, and comes back.
 */
public final class KeyBuilder {

    /** Path of the current field. */
    private final StringBuilder path;

    /**
     * Name of the current field in the expressions: its path, without the numbers of the repeated names.
     */
    private final StringBuilder name;

    /** Places from the root to the current one, which is the first. */
    private final Deque<Place> places;

    /** Last number given to each key that was already taken. */
    private final Map<String, Integer> repeated;

    /** Creates a builder placed at the root of the message. */
    public KeyBuilder() {
        path = new StringBuilder();
        name = new StringBuilder();
        places = new ArrayDeque<>();
        places.push(new Place(0, 0, new Names()));
        repeated = new HashMap<>();
    }

    /**
     * Goes to a named field of the current structure. A name met again at the same place is followed by {@code #2},
     * then {@code #3}, and so on: {@code point.x}, then {@code point#2.x}. In a loop, the number of the iteration
     * comes next: {@code sample[0]}, then {@code sample[1]}.
     *
     * @param field its name
     * @return the mark of the current place
     */
    public int enterField(String field) {
        int mark = path.length();
        if (mark > 0) {
            path.append('.');
        }
        path.append(field);
        if (!name.isEmpty()) {
            name.append('.');
        }
        name.append(field);
        Names names = places.element().names();
        int count = names.count(field);
        if (count > 1) {
            path.append('#').append(count);
        }
        names.appendIterations(path);
        places.push(new Place(path.length(), name.length(), new Names()));
        return mark;
    }

    /** Forgets the names met at the root. The global data are not in the map: a field can have their name. */
    public void forgetNames() {
        places.getLast().names().numbers.clear();
    }

    /**
     * Gives the path that a field will have in the next loop, without the number of the iteration. Asked before the
     * loop starts, about a field whose name its structure uses once.
     *
     * @param field its name
     * @return the path
     */
    public String loopPath(String field) {
        StringBuilder found = new StringBuilder(path);
        if (!found.isEmpty()) {
            found.append('.');
        }
        found.append(field);
        places.element().names().appendIterations(found);
        return found.toString();
    }

    /** Notes that a loop starts at the current place. */
    public void openLoop() {
        places.element().names().loops.push(new Loop());
    }

    /** Notes that the last loop started at the current place goes to its next iteration, or to the first one. */
    public void enterIteration() {
        places.element().names().loops.element().next();
    }

    /** Notes the end of the last loop started at the current place. */
    public void closeLoop() {
        places.element().names().closeLoop();
    }

    /**
     * Goes to an element of the current array.
     *
     * @param index its number, from 0
     * @return the mark of the current place
     */
    public int enterElement(long index) {
        int mark = path.length();
        path.append('[').append(index).append(']');
        name.append('[').append(index).append(']');
        places.push(new Place(path.length(), name.length(), new Names()));
        return mark;
    }

    /**
     * Comes back to a place.
     *
     * @param mark mark of the place
     */
    public void leave(int mark) {
        path.setLength(mark);
        while (places.element().length() > mark) {
            places.pop();
        }
        name.setLength(places.element().nameLength());
    }

    /**
     * Path of the current field, whether the map holds it or not.
     *
     * @return the path
     */
    public String path() {
        return path.toString();
    }

    /**
     * Name of the current field, as the expressions write it in full.
     *
     * @return the name
     */
    public String name() {
        return name.toString();
    }

    /**
     * Gives a key that the map does not hold yet. This is the path, unless another value took it: this happens when
     * there is no name to number, as with two unnamed arrays. The key then ends with {@code #2}, then {@code #3}, and
     * so on.
     *
     * @param taken keys of the map
     * @return the key
     */
    public String newKey(Set<String> taken) {
        String key = path();
        String free = key;
        while (taken.contains(free)) {
            free = key + '#' + repeated.merge(key, 2, (count, _) -> count + 1);
        }
        return free;
    }

    /**
     * Place in the message.
     *
     * @param length length of its path
     * @param nameLength length of its name in the expressions
     * @param names names met there
     */
    private record Place(int length, int nameLength, Names names) {}

    /**
     * Names met at one place, with their numbers.
     *
     * <p>A name met in a loop has the same number in every iteration. Two loops that hold the same name give it two
     * numbers. The names of each depth of loops are counted apart, since their keys do not have as many indexes.
     */
    private static final class Names {

        /** Last number given to each name, outside the loops that are open. */
        private final Map<String, Integer> numbers = new HashMap<>();

        /** Loops that are open, the innermost one first. */
        private final Deque<Loop> loops = new ArrayDeque<>();

        /**
         * Counts a name.
         *
         * @param field the name
         * @return its number, from 1
         */
        int count(String field) {
            if (loops.isEmpty()) {
                return numbers.merge(field, 1, Integer::sum);
            }
            String depth = field + '[' + loops.size();
            int number = 1 + last(depth);
            loops.element().numbers.put(depth, number);
            return number;
        }

        /**
         * Finds the last number given to a name in a loop.
         *
         * @param depth the name, with the number of loops around it
         * @return the number, or 0
         */
        int last(String depth) {
            for (Loop loop : loops) {
                Integer last = loop.numbers.get(depth);
                if (last != null) {
                    return last;
                }
            }
            return numbers.getOrDefault(depth, 0);
        }

        /**
         * Writes the number of the current iteration of each loop, the outermost one first.
         *
         * @param path receives the numbers
         */
        void appendIterations(StringBuilder path) {
            for (Iterator<Loop> loop = loops.descendingIterator(); loop.hasNext();) {
                path.append('[').append(loop.next().iteration).append(']');
            }
        }

        /** Leaves the innermost loop, and keeps the numbers that it gave. */
        void closeLoop() {
            Loop closed = loops.pop();
            closed.next();
            keepHighest(closed.highest, loops.isEmpty() ? numbers : loops.element().numbers);
        }
    }

    /** Loop that is open. */
    private static final class Loop {

        /** Last number given to each name in the current iteration. */
        private Map<String, Integer> numbers = new HashMap<>();

        /** Highest number given to each name in the previous iterations. */
        private final Map<String, Integer> highest = new HashMap<>();

        /** Number of the current iteration, from 0. */
        private long iteration = -1;

        /** Goes to the next iteration, where each name takes the same number again. */
        void next() {
            keepHighest(numbers, highest);
            // Not cleared: this would take as long as in the iteration that met the most names.
            numbers = new HashMap<>();
            iteration++;
        }
    }

    /**
     * Adds numbers to others, and keeps the highest one for each name.
     *
     * @param added the numbers
     * @param highest receives them
     */
    private static void keepHighest(Map<String, Integer> added, Map<String, Integer> highest) {
        added.forEach((field, number) -> highest.merge(field, number, Math::max));
    }
}
