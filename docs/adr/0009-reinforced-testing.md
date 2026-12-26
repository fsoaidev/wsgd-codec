---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Reinforce tests beyond coverage

## Context and Problem Statement

Coverage shows which code runs, not whether tests would detect a fault. Which
test strategy should the project follow?

## Decision Drivers

- Two directions that must agree
- Untrusted input
- Measurable thresholds

## Considered Options

- Branch coverage, mutation, property and fuzzing tests
- Unit tests with line coverage

## Decision Outcome

Chosen option: "Branch coverage, mutation, property and fuzzing tests", because
encoding and decoding are inverse operations, which suits property tests, and
the input is hostile, which calls for fuzzing. Thresholds: branches 90% overall
and 95% in the core; mutation score 80% and 90%.

### Consequences

- Good: faults in tests are found too
- Bad: mutation and fuzzing run before a release, not on each change

### Confirmation

Verified by the tests of QR-MNT-001, QR-MNT-002, QR-MNT-003, QR-REL-001.

## Pros and Cons of the Options

### Branch coverage, mutation, property and fuzzing tests

- Good: each kind finds different faults
- Bad: longer builds

### Unit tests with line coverage

- Good: fast
- Bad: weak against unexpected input

## More Information

Project owner decision: D17.

The tool for property tests is chosen in [ADR 0019](0019-property-test-tool.md).
