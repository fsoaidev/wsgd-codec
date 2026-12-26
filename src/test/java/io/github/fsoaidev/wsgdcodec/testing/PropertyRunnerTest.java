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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link PropertyRunner} (QR-MNT-003).
 */
class PropertyRunnerTest {

    /** Finds the seed in the text of a failure. */
    private static final Pattern REPORTED_SEED =
            Pattern.compile("-D" + Pattern.quote(PropertyRunner.SEED_PROPERTY) + "=(-?\\d+)");

    /** By default, a property runs 1,000 cases. */
    @Test
    void runsOneThousandCasesByDefault() {
        List<Long> values = new ArrayList<>();
        PropertyRunner.fromSettings(name -> null).run(RandomGenerator::nextLong, values::add);
        assertEquals(1_000, values.size());
    }

    /** The number of cases can be raised. */
    @Test
    void runsTheRequestedNumberOfCases() {
        List<Long> values = new ArrayList<>();
        PropertyRunner.fromSettings(Map.of(PropertyRunner.CASES_PROPERTY, "1500")::get)
                .run(RandomGenerator::nextLong, values::add);
        assertEquals(1_500, values.size());
    }

    /** The number of cases cannot go below the requirement. */
    @Test
    void refusesFewerCasesThanRequired() {
        assertThrows(IllegalArgumentException.class, () -> new PropertyRunner(1, 999));
    }

    /** A setting that is not a number is an error, not a silent default. */
    @Test
    void refusesMalformedSettings() {
        assertThrows(NumberFormatException.class,
                () -> PropertyRunner.fromSettings(Map.of(PropertyRunner.SEED_PROPERTY, "abc")::get));
    }

    /** The same seed gives the same values. */
    @Test
    void repeatsValuesForTheSameSeed() {
        assertEquals(valuesFor(42), valuesFor(42));
    }

    /** Without a seed, two runs explore different values. */
    @Test
    void changesTheSeedAtEachRun() {
        List<Long> first = new ArrayList<>();
        List<Long> second = new ArrayList<>();
        PropertyRunner.fromSettings(name -> null).run(RandomGenerator::nextLong, first::add);
        PropertyRunner.fromSettings(name -> null).run(RandomGenerator::nextLong, second::add);
        assertNotEquals(first, second);
    }

    /** A forced failure replays from its reported seed: same case, same value. */
    @Test
    void replaysAFailureFromItsReportedSeed() {
        AssertionError first = failureWith(PropertyRunner.fromSettings(name -> null));
        Matcher matcher = REPORTED_SEED.matcher(first.getMessage());
        assertTrue(matcher.find(), first.getMessage());
        String seed = matcher.group(1);

        AssertionError replayed = failureWith(
                PropertyRunner.fromSettings(Map.of(PropertyRunner.SEED_PROPERTY, seed)::get));
        assertEquals(first.getMessage(), replayed.getMessage());
    }

    /** The original failure is kept as the cause. */
    @Test
    void keepsTheOriginalFailure() {
        Exception original = new Exception("rule broken");
        AssertionError failure = assertThrows(AssertionError.class,
                () -> new PropertyRunner(1, 1_000).run(random -> 0, value -> {
                    throw original;
                }));
        assertSame(original, failure.getCause());
        assertTrue(failure.getMessage().startsWith("Property failed on case 1 of 1000, value: 0."));
    }

    /** The reported value is the generated one, even if the check changes it. */
    @Test
    void describesTheValueBeforeTheCheck() {
        AssertionError failure = assertThrows(AssertionError.class,
                () -> new PropertyRunner(1, 1_000).run(random -> new byte[] {1}, value -> {
                    value[0] = 2;
                    throw new IllegalStateException();
                }));
        assertTrue(failure.getMessage().contains("1 bytes [01]"), failure.getMessage());
    }

    /** Long values are cut, and {@code null} is accepted. */
    @Test
    void describesAnyValue() {
        assertEquals("null", PropertyRunner.describe(null));
        assertEquals("x".repeat(500), PropertyRunner.describe("x".repeat(500)));
        assertEquals("x".repeat(500) + "...", PropertyRunner.describe("x".repeat(501)));
    }

    /**
     * Collects the values that a seed gives.
     *
     * @param seed seed of the run
     * @return the values, in order
     */
    private static List<Long> valuesFor(long seed) {
        List<Long> values = new ArrayList<>();
        new PropertyRunner(seed, 1_000).run(RandomGenerator::nextLong, values::add);
        return values;
    }

    /**
     * Runs a property that fails about once in 50 cases.
     *
     * @param runner runner to use
     * @return the failure
     */
    private static AssertionError failureWith(PropertyRunner runner) {
        return assertThrows(AssertionError.class, () -> runner.run(
                random -> random.nextInt(1_000_000),
                value -> assertNotEquals(0, value % 50)));
    }
}
