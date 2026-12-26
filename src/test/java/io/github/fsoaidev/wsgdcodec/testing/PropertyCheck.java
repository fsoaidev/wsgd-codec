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
package io.github.fsoaidev.wsgdcodec.testing;

/**
 * Rule that must hold for each generated value. It fails by throwing anything.
 *
 * @param <T> type of the values
 */
@FunctionalInterface
public interface PropertyCheck<T> {

    /**
     * Checks the rule for one value.
     *
     * @param value generated value
     * @throws Exception if the rule does not hold
     */
    void check(T value) throws Exception;
}
