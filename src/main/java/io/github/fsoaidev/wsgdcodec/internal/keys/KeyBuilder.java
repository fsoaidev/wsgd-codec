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
        places.push(new Place(0, 0, new HashMap<>()));
        repeated = new HashMap<>();
    }

    /**
     * Goes to a named field of the current structure. A name met again at the same place is followed by {@code #2},
     * then {@code #3}, and so on: {@code point.x}, then {@code point#2.x}.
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
        int count = places.element().names().merge(field, 1, Integer::sum);
        if (count > 1) {
            path.append('#').append(count);
        }
        places.push(new Place(path.length(), name.length(), new HashMap<>()));
        return mark;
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
        places.push(new Place(path.length(), name.length(), new HashMap<>()));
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
     * @param names number of times that each name was met there
     */
    private record Place(int length, int nameLength, Map<String, Integer> names) {}
}
