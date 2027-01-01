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
package io.github.fsoaidev.wsgdcodec.internal.evaluator;

import java.util.Set;

/**
 * Value that the content of the message can still change while the message is written: a length, or what is calculated
 * from it (ADR 0030, ADR 0033).
 */
public interface Pending {

    /**
     * Gives the value known at this point. Fails if there is none.
     *
     * @return the value, as the expressions see it
     */
    Object suppose();

    /** Notes that the content of the message depends on the value known at this point: it must be right in the end. */
    void rely();

    /**
     * Gives the lengths that this value comes from.
     *
     * @return the lengths, never empty
     */
    Set<Pending> lengths();

    /**
     * Tells how many calculations lead from a length to this value.
     *
     * @return the number, 0 for a length
     */
    int depth();

    /**
     * Tells when a length changed for the last time. A value calculated since then is still right.
     *
     * @return a number that grows
     */
    long version();
}
