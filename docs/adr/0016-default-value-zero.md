---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Write raw zero for a missing value, and warn on conflict

## Context and Problem Statement

A field missing from the map, without a no-statement value, is written as 0. Is
this 0 raw or decoded? What if 0 is out of range, is not a member of the enum,
or selects the message type?

## Decision Drivers

- Partial maps must be usable
- Encoding is strict with the values it is given
- Never choose a message type by accident

## Considered Options

- Raw 0; `WARNING` on conflict; error for the message identifier
- Decoded 0; error on conflict
- Raw 0; error on conflict

## Decision Outcome

Chosen option: "Raw 0; `WARNING` on conflict; error for the message identifier",
because a missing value means "no information", and zero bits express that
better than a computed value. With an offset of -40, a missing temperature is
thus written as raw 0, which reads as -40. The `WARNING` names the key and the
broken rule.

### Consequences

- Good: the caller decides whether a warning is acceptable
- Bad: the library can write a message that breaks a range, but never without a
  warning

### Confirmation

Verified by the tests of FR-ENC-002, FR-ENC-021, FR-ENC-022.

## Pros and Cons of the Options

### Raw 0; `WARNING` on conflict; error for the message identifier

- Good: always possible to write
- Good: same principle as the no-statement value, also raw
- Bad: with an offset, the receiver does not read 0

### Decoded 0; error on conflict

- Good: the receiver reads 0
- Bad: not always possible: a quantum and an offset may skip 0

### Raw 0; error on conflict

- Good: no invalid message
- Bad: a partial map fails as soon as a field has a minimum above 0

## More Information

When the main type depends on the message identifier and the map does not give
it, or gives `null`, encoding fails. The library does not choose a message for
the caller. When the main type does not depend on it, the usual rule applies.
The map gives it with the key `@id` ([ADR 0032](0032-reserved-identifier-key.md)).
