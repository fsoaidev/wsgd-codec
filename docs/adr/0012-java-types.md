---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Use few Java types for decoded values

## Context and Problem Statement

Each WSGD type needs a Java type in the map. WSGD has no `uint64`: its
documentation advises `int64`. The largest unsigned type is `uint48`, so every
integer fits in a `long`.

## Decision Drivers

- Callers should not need to know the size of a field
- No loss of precision
- Maps easy to build by hand

## Considered Options

- One Java type per family
- Smallest type that fits
- `BigInteger` for large values

## Decision Outcome

Chosen option: "One Java type per family", because it gives the simplest
contract. See the table below.

### Consequences

- Good: `(Long) values.get(key)` works for every integer field
- Bad: `byte[]` values are compared by identity, so two maps with raw data are
  not equal to each other

### Confirmation

Verified by the tests of FR-MAP-008, FR-ENC-009, FR-ENC-011.

## Pros and Cons of the Options

### One Java type per family

- Good: `Long` for every integer
- Good: a change of size in the description does not break callers
- Bad: uses a little more memory

### Smallest type that fits

- Good: compact
- Bad: callers need casts that depend on the description

### `BigInteger` for large values

- Good: no limit
- Bad: useless here, since no value exceeds 64 bits

## More Information

| WSGD type | Decoded as | Accepted when encoding |
|---|---|---|
| `intN`, `uintN`, `char`, `schar`, `uchar` | `Long` | `Byte`, `Short`, `Integer`, `Long`, `BigInteger` in range |
| Integer with a quantum and an offset that are both integers, or with `tei` | `Long` | As above |
| Integer with any other transformation, `tef` included | `Double` | Any of the above, `Float`, `Double` |
| `float32`, `float64` | `Double` | As above |
| `boolN` | `Boolean` | `Boolean` |
| `string`, `string_nl` | `String` | `String` |
| Enum, known member | `String`, the member name | `String`, or an integer type |
| Enum, unknown value | `Long` | As above |
| `raw`, sub-protocol data | `byte[]`, a copy | `byte[]` |

Up to version 0.3.0, a `char` was a `String` of one character. WSGD reads an integer of 8
bits with a sign, like `schar`, so the library does too (AMB-02,
[ADR 0031](0031-observed-behaviour.md)).

A `float32` widened to `Double` and written back gives the same bits, except for
some special NaN values. When two members of an enum have the same value, the
first one declared gives the name. An empty name stands for no member and is
refused.
