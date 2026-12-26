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

import java.util.HexFormat;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.function.UnaryOperator;

/**
 * Runs property tests: one rule, checked on many generated values (QR-MNT-003).
 *
 * <p>The same seed and the same generator always give the same values. A failure reports its seed. To
 * replay it, run the test again with {@code -Dwsgd.property.seed=<seed>}.
 */
public final class PropertyRunner {

    /** System property that sets the seed. Without it, each run uses a new one. */
    public static final String SEED_PROPERTY = "wsgd.property.seed";

    /** System property that sets the number of cases of each property. */
    public static final String CASES_PROPERTY = "wsgd.property.cases";

    /** Number of cases by default, and the lowest number accepted. */
    public static final int MINIMUM_CASES = 1_000;

    /** Longest text shown for a failing value. */
    private static final int MAXIMUM_TEXT_LENGTH = 500;

    /** Seed of the whole run. */
    private final long seed;

    /** Number of values to try. */
    private final int cases;

    /**
     * Creates a runner.
     *
     * @param seed seed of the whole run
     * @param cases number of values to try
     * @throws IllegalArgumentException if there are fewer than {@link #MINIMUM_CASES} cases
     */
    PropertyRunner(long seed, int cases) {
        if (cases < MINIMUM_CASES) {
            throw new IllegalArgumentException("at least " + MINIMUM_CASES + " cases are required, not " + cases);
        }
        this.seed = seed;
        this.cases = cases;
    }

    /**
     * Checks a rule, with the settings given by the system properties.
     *
     * @param <T> type of the values
     * @param generator source of the values
     * @param check rule to check
     * @throws AssertionError if the rule fails for one value
     */
    public static <T> void forAll(Generator<? extends T> generator, PropertyCheck<? super T> check) {
        fromSettings(System::getProperty).run(generator, check);
    }

    /**
     * Creates a runner from named settings.
     *
     * @param settings gives the text of a setting, or {@code null} if it is not set
     * @return the runner
     * @throws NumberFormatException if a setting is not a number
     */
    static PropertyRunner fromSettings(UnaryOperator<String> settings) {
        String seedText = settings.apply(SEED_PROPERTY);
        String casesText = settings.apply(CASES_PROPERTY);
        return new PropertyRunner(
                seedText == null ? new SplittableRandom().nextLong() : Long.parseLong(seedText),
                casesText == null ? MINIMUM_CASES : Integer.parseInt(casesText));
    }

    /**
     * Checks a rule on every case, and stops at the first failure.
     *
     * @param <T> type of the values
     * @param generator source of the values
     * @param check rule to check
     * @throws AssertionError if the rule fails; the cause is the original failure
     */
    <T> void run(Generator<? extends T> generator, PropertyCheck<? super T> check) {
        Objects.requireNonNull(generator, "generator");
        Objects.requireNonNull(check, "check");
        SplittableRandom root = new SplittableRandom(seed);
        for (int index = 1; index <= cases; index++) {
            // One source for each case: a value does not depend on how much the previous ones consumed.
            T value = generator.generate(root.split());
            // Described first, because the check may change the value.
            String text = describe(value);
            try {
                check.check(value);
            } catch (Throwable failure) {
                throw new AssertionError(
                        "Property failed on case " + index + " of " + cases + ", value: " + text
                                + ". Replay with -D" + SEED_PROPERTY + "=" + seed
                                + " -D" + CASES_PROPERTY + "=" + cases,
                        failure);
            }
        }
    }

    /**
     * Gives a short text for a value.
     *
     * @param value value to show, or {@code null}
     * @return bytes in hexadecimal, or the text of the value, cut if it is long
     */
    static String describe(Object value) {
        String text = value instanceof byte[] bytes
                ? bytes.length + " bytes [" + HexFormat.of().formatHex(bytes) + "]"
                : String.valueOf(value);
        return text.length() <= MAXIMUM_TEXT_LENGTH ? text : text.substring(0, MAXIMUM_TEXT_LENGTH) + "...";
    }
}
