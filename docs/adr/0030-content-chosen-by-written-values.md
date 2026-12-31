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

If no expression uses it, nothing changes: the length is computed (ADR 0003). The same
holds when only variables use it, and no branch depends on them: they are not written, so
the bytes stay the same.

**Loops.** The condition alone decides the number of iterations, as for a reader.

| Map | Encoding |
|---|---|
| A value is missing for an iteration that runs | Its default is written, as for any missing value |
| A value is given for an iteration that does not run | It is not written: `WARNING` `UNUSED_KEY` |

**`loop_size_bytes` and `loop_size_bits`.** Version 0.4.0 encodes such a loop when its size
is constant, or uses fields that the map gives. Iterations go on until the size is
reached, as when decoding.

| Case | Decoding | Encoding |
|---|---|---|
| The size is reached exactly | Normal end | Normal end |
| The last iteration goes past the size | The iteration ends, with a `WARNING` (AMB-50) | `LENGTH_INCONSISTENT` |
| The map has iterations beyond the size | | They are not written: `WARNING` `UNUSED_KEY` |
| The size comes from a field without value, directly or through variables | | `LENGTH_REQUIRED` |
| `break` leaves before the size | Normal end | Normal end, the size is not checked |
| The size is negative | The loop is skipped, with a `WARNING` (AMB-50) | The same |
| The size is not an integer | Version 0.4.0: `EVALUATION_FAILED`, unless it is whole. From version 0.5.0: the loop is skipped, with a `WARNING` | The same |

From version 0.5.0, [ADR 0033](0033-sizes-from-the-content.md) computes the size from the iterations when
a length gives it. The iterations of the map then decide, and a wrong size is replaced. This table still
applies to the other sizes.

**Header.** The key `@id` names the message ([ADR 0032](0032-reserved-identifier-key.md)). To know
where its value goes, the encoder follows the header and the chosen case statement by
statement, and takes the field of the content that the same statements lead to. A condition
before it moves its bits, but does not change which field it is.

| Header | Encoding |
|---|---|
| The identifier comes after a condition or a loop, or inside a condition | `@id` gives it |
| Several fields have its name, and none is inside a condition | The last one is the identifier, as for a reader |
| Several fields have its name, and one is inside a condition | `UNSUPPORTED_CONSTRUCT` |
| The content does not use the header type, and has conditions of its own | `UNSUPPORTED_CONSTRUCT` |
| The identifier is inside a loop | `UNSUPPORTED_CONSTRUCT` |
| The total length comes after a condition or a loop | `UNSUPPORTED_CONSTRUCT` in version 0.4.0. Supported from version 0.5.0 |

Once the message is written, the encoder reads its header again. If a reader would choose
another content, could not choose, or would find another identifier, encoding fails with
`IDENTIFIER_REQUIRED`.

Project owner decision: points validated on 2026-12-29 for version 0.4.0. The rule for the
identifier was changed the same day, on a proposal of the project owner, who also validated
the rules for the iterations that are missing from the map, or that it has in excess. On 2026-12-30, the
reserved key `@id` replaced the search of the identifier in the map (D36).
