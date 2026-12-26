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

import java.util.random.RandomGenerator;

/**
 * Builds one test value from a source of random numbers.
 *
 * <p>A generator must take every choice from the given source. Otherwise a failure cannot be replayed.
 *
 * @param <T> type of the values
 */
@FunctionalInterface
public interface Generator<T> {

    /**
     * Builds one value.
     *
     * @param random source of every random choice
     * @return the value, which may be {@code null}
     */
    T generate(RandomGenerator random);
}
