---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Support big and little endian, without bit order

## Context and Problem Statement

WSGD lets a description choose the byte order. How far should the library go?

## Decision Drivers

- Same meaning as WSGD
- No invented feature

## Considered Options

- Byte order only, global and per field
- Byte order and bit order

## Decision Outcome

Chosen option: "Byte order only, global and per field", because the language has
no bit order. The order given for a field wins over the global one.

### Consequences

- Good: one rule for all multi-byte types
- Bad: when no order is given, little endian applies, with a `WARNING` (AMB-10)

### Confirmation

Verified by the tests of FR-DEC-003, FR-DEC-011.

## Pros and Cons of the Options

### Byte order only, global and per field

- Good: matches the documentation
- Bad: formats that number bits from the lowest need bit fields

### Byte order and bit order

- Good: covers more formats
- Bad: not part of the language

## More Information

The default was big endian up to version 0.3.0. WSGD reads little endian, so the library
does too ([ADR 0031](0031-observed-behaviour.md)).

Project owner decisions: D8, D34.
