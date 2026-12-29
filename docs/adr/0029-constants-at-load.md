---
status: accepted
date: 2026-12-29
decision-makers: fsoaidev
---

# Calculate constants once, right after reading the description

## Context and Problem Statement

A constant, or the value of `ns`, `q`, `o`, `min` and `max`, may be an expression without
any field. A fault in it, such as a division by zero, does not depend on the message.
When is it calculated, and by which component?

## Decision Drivers

- A wrong description is refused when loading, never when used
- Known constructs never stop the loading (FR-DSC-006)
- The loader does not depend on the engine
- One evaluator, with one set of rules

## Considered Options

- A separate step, started by `WsgdCodec` after the loader
- Inside the loader
- At first use

## Decision Outcome

Chosen option: "A separate step, started by `WsgdCodec` after the loader", because the
fault is seen at load while the loader stays independent of the engine. The evaluator
receives the description, and gives back the same one with the results in the place of
the expressions.

### Consequences

- Good: messages use plain values, and pay nothing for constants
- Good: any wrong constant gives a `DescriptionException`, with file, line and column
- Bad: `api` depends on `evaluator`, which it did not
- Bad: loading runs calculations written in the description, so the limits apply to it

### Confirmation

Verified by the tests of FR-DSC-010 and FR-DEC-026, and by `ArchitectureTest` for the
dependencies.

## Pros and Cons of the Options

### A separate step, started by `WsgdCodec` after the loader

- Good: each component keeps one task
- Bad: one more dependency for the entry point

### Inside the loader

- Good: a single step
- Bad: the loader would depend on the evaluator, or hold a second one

### At first use

- Good: nothing to calculate for a constant that is never used
- Bad: the fault appears in production, with the first message that needs it

## More Information

**What is calculated:** constants, in the order of the text (AMB-33); `ns`, `q`, `o`, `min`
and `max`; and every other expression that uses no field, such as a condition. The sizes of
arrays and texts are checked for faults only: their results are used from a later version.

| Fault | Code |
|---|---|
| The expression has no result | `EVALUATION_FAILED` |
| An integer exceeds 64 bits | `ARITHMETIC_OVERFLOW` |
| The value does not fit the type of the constant; a quantum is zero; `q`, `o`, `min` or `max` is a text | `INVALID_DEFINITION` |
| The value of `ns` does not fit its type | `INVALID_NO_STATEMENT` |
| Too much work | `LIMIT_EXCEEDED`: the loading has its own count of `EVALUATION_STEPS` |

**What the library cannot calculate.** A constant that uses an excluded construct, such as
`shark::`, or one that comes in a later version, such as a function, is not a fault of the
description. Loading gives a `WARNING`, and the constant has no value. The operation that
needs it fails with `UNSUPPORTED_CONSTRUCT`, and so does one that needs a constant
calculated from it.

This completes the sentence of [ADR 0011](0011-interpret-descriptions.md) on constants.

Project owner decision: D29.
