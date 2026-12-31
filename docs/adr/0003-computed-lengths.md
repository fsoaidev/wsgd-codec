---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Compute lengths when encoding

## Context and Problem Statement

Messages hold lengths that describe other data. Who gives their value when
encoding: the caller or the library?

## Decision Drivers

- Callers should not compute lengths
- A wrong length is a security risk for the receiver
- Never guess

## Considered Options

- Compute; use the map only when several values are possible; otherwise fail
- Always compute, ignore the map
- Trust the map

## Decision Outcome

Chosen option: "Compute; use the map only when several values are possible;
otherwise fail", because it never guesses. If one value is possible, it is
written, and a different value in the map gives a `WARNING`. If several are
possible, the value of the map is kept when it is consistent. If it is missing,
`null` or inconsistent, encoding fails; neither the no-statement value nor 0 is
used.

### Consequences

- Good: callers can leave lengths out
- Bad: some descriptions need the caller to give a length

### Confirmation

Verified by the tests of FR-ENC-004 to FR-ENC-007.

## Pros and Cons of the Options

### Compute; use the map only when several values are possible; otherwise fail

- Good: right by construction in the usual case
- Good: keeps the original value when it cannot be deduced
- Bad: the library must invert size expressions

### Always compute, ignore the map

- Good: simplest rule for callers
- Bad: an arbitrary choice when several values give the same size

### Trust the map

- Good: nothing to compute
- Bad: wrong lengths reach the receiver

## More Information

Project owner decisions: D3, D10, D15.

The supported expressions are in [ADR 0018](0018-invertible-length-expressions.md).

[ADR 0033](0033-sizes-from-the-content.md) completes two points for version 0.5.0. A length that is
`null` in the map stands for the no-statement value, which is written if it suits the content: a decoded
map can then be encoded. A missing length still never takes it. A text can be shorter than its
field: without a length in the map, the size is that of the text.
