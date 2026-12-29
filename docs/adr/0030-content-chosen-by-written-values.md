---
status: accepted
date: 2026-12-29
decision-makers: fsoaidev
---

# Choose the content to encode from the values written

## Context and Problem Statement

Conditions, switches and loops decide which fields a message holds. When decoding, they
use values already read. When encoding, some values are missing from the map, and the
total length is known only at the end. What decides then?

## Decision Drivers

- A reader must take the same branches (FR-ENC-014)
- Decoding and encoding must not differ by accident
- Never guess a length

## Considered Options

- Same walk as decoding, on the values written
- Deduce the branches from the keys of the map
- Encode again until the length is stable

## Decision Outcome

Chosen option: "Same walk as decoding, on the values written", because one piece of code
takes every decision. The expressions see what a reader will see: the written value once
rounded, or the default value if the map gives none.

### Consequences

- Good: a branch cannot be chosen in two ways
- Bad: values given for a branch that is not taken are not written. Each one gives the
  `WARNING` `UNUSED_KEY`
- Bad: a content that depends on the total length needs this length in the map

### Confirmation

Verified by the tests of FR-ENC-013, FR-ENC-014 and FR-ENC-023, and by round trips.

## Pros and Cons of the Options

### Same walk as decoding, on the values written

- Good: works for loops as for conditions
- Bad: a missing value can choose a branch through its default

### Deduce the branches from the keys of the map

- Good: the caller needs to give only the content
- Bad: the condition may not agree, and a reader would then read something else

### Encode again until the length is stable

- Good: the total length may be left out
- Bad: may never be stable, or may be stable for several lengths: choosing one is a guess

## More Information

**Total length used by an expression.** Its place is written before the content is known.
The expressions use the value of the map.

| Map | Result |
|---|---|
| No length, or `null` | `LENGTH_REQUIRED` |
| The length that the content has at the end | It is kept |
| Another length | `BRANCH_CHANGED_BY_LENGTH` |

If no expression uses it, nothing changes: the length is computed (ADR 0003).

**`loop_size_bytes` and `loop_size_bits`.** Version 0.4.0 encodes such a loop when its size
is constant, or uses fields that the map gives. Iterations go on until the size is
reached, as when decoding.

| Case | Decoding | Encoding |
|---|---|---|
| The size is reached exactly | Normal end | Normal end |
| The last iteration goes past the size | The iteration ends, with a `WARNING` (AMB-50) | `LENGTH_INCONSISTENT` |
| The map has iterations beyond the size | | `LENGTH_INCONSISTENT` |
| The size comes from a field without value | | `LENGTH_REQUIRED` |
| `break` leaves before the size | Normal end | Normal end, the size is not checked |
| The size is negative | `EVALUATION_FAILED` | `EVALUATION_FAILED` |

Version 0.5.0 computes the size from the iterations. What version 0.4.0 accepts keeps the
same result.

**Header.** The encoder finds the identifier and the total length in the description,
before any message exists. If a condition, a switch or a loop comes before one of them in
the header, their place is unknown, and encoding fails with `UNSUPPORTED_CONSTRUCT`.
Decoding is not concerned.

Project owner decision: points validated on 2026-12-29 for version 0.4.0.
