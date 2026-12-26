---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Represent "no statement" by null

## Context and Problem Statement

A description may state that one raw value means "not provided". How should the
map show it, and what should be written when a value is missing?

## Decision Drivers

- Tell "not provided" from "not in the message"
- Keep the number of array elements
- Follow the WSGD documentation

## Considered Options

- Key present with `null`; compared and written raw
- Key left out
- Special marker object

## Decision Outcome

Chosen option: "Key present with `null`; compared and written raw", because only
a visible entry keeps all the information. The comparison uses the raw value,
before transformation, because the documentation compares the value read and
then ignores transformations. When encoding, `null` and a missing key both give
the no-statement value if there is one, otherwise 0.

### Consequences

- Good: a decoded map encodes to the same bytes
- Bad: maps that refuse `null`, such as `Map.of`, cannot hold every decoded
  message

### Confirmation

Verified by the tests of FR-MAP-004, FR-MAP-005, FR-DEC-007, FR-ENC-002,
FR-ENC-003.

## Pros and Cons of the Options

### Key present with `null`; compared and written raw

- Good: both cases can be told apart
- Good: the last elements of an array are kept
- Bad: callers must handle `null`

### Key left out

- Good: no `null` in the map
- Bad: trailing elements vanish, so the array becomes shorter when encoded

### Special marker object

- Good: no `null`
- Bad: a library type inside every map

## More Information

Project owner decisions: D4, D13, D14.

Details are in [ADR 0016](0016-default-value-zero.md) and [ADR 0017](0017-no-statement-scope.md).
