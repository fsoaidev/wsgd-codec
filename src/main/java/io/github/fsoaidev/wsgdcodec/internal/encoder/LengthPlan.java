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

import io.github.fsoaidev.wsgdcodec.internal.length.LengthSum;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import java.util.List;
import java.util.Map;

/**
 * How a content gives the total length of its message. Threads can share it.
 *
 * @param expression the total length, as the description states it
 * @param sum the same, as a sum
 * @param ranks for each name in the sum, the rank of its field in the list
 * @param fields the fields. Several names can designate the same one
 */
record LengthPlan(Expression expression, LengthSum sum, Map<String, Integer> ranks, List<LengthField> fields) {

    /** Copies the collections. */
    LengthPlan {
        ranks = Map.copyOf(ranks);
        fields = List.copyOf(fields);
    }

    /**
     * Field that takes part in the length.
     *
     * @param content the field in the content, with the key of the map
     * @param header the field in the header, as a reader sees it before it knows the content
     * @param factor how many times the sum counts it: usually 1, or 0 if it has no effect
     * @param isIdentifier true if it also chooses the content: it is never calculated, since another value could
     *     give another message
     */
    record LengthField(FieldPlace.Field content, FieldPlace.Field header, long factor, boolean isIdentifier) {

        /**
         * Tells whether encoding can calculate this field.
         *
         * @return true if the length depends on it, and if it is not the identifier
         */
        boolean isFree() {
            return factor != 0 && !isIdentifier;
        }
    }
}
