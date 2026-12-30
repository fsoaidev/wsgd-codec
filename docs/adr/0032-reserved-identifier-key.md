---
status: accepted
date: 2026-12-30
decision-makers: fsoaidev
---

# Give the message identifier a reserved key

## Context and Problem Statement

To encode, the library must know which message to write. Until now it searched the map for
the key that the identifier has in one of the cases, such as `header.kind`. This key can
change from one message to another, and the library had to interpret the map to find it.
How should the caller name the message?

## Decision Drivers

- The same key for every message, whatever the description
- Never interpret the map, never choose a message by accident
- A decoded map can be encoded as it is

## Considered Options

- Reserved key `@id`
- Reserved key `_id`
- Key of the field in the chosen case, as before

## Decision Outcome

Chosen option: "Reserved key `@id`", because one key is enough for every message, and no
field can have this name: a WSGD name holds only letters, digits and underscores.

### Consequences

- Good: the encoder knows the message before it looks at any other key
- Good: an application chooses a message in the same way with every description
- Bad: maps written for version 0.3.0 must be changed
- Bad: a decoded map gives the identifier twice, under `@id` and under the key of the field

### Confirmation

Verified by the tests of FR-MAP-009 and FR-ENC-022, and by round trips.

## Pros and Cons of the Options

### Reserved key `@id`

- Good: cannot be the name of a field
- Bad: one key that does not follow the rule of the paths

### Reserved key `_id`

- Good: looks like an ordinary key
- Bad: `_id` is a valid name for a field, so both could be in one map

### Key of the field in the chosen case, as before

- Good: no special key
- Bad: the caller must know the structure of a message to name this message
- Bad: a key can be the identifier in one case, and another field in the next one

## More Information

**When the key exists.** Count the fields of the header that choose the content: those of the
parameter of `MSG_MAIN_TYPE`, or those of the conditions if the main type is a
`switch_expr`. A field used twice counts once. Constants and global data do not count.

| Fields of the header that choose the content | Decoding | Encoding |
|---|---|---|
| One | Gives `@id` | Needs `@id` |
| None: the main type is a switch whose choice is constant | No `@id` | `IDENTIFIER_REQUIRED` |
| Several | No `@id` | `UNSUPPORTED_CONSTRUCT` |

If the main type is not a switch, there is nothing to choose: decoding gives no `@id`, and
encoding reports a given one with `UNUSED_KEY`.

With `MSG_FROM_MAIN_TYPE` and `MSG_TO_MAIN_TYPE`, the count is made for the main type of the
direction. The field is the one that the main type uses, even if `MSG_ID_FIELD_NAME` names
another one.

**Value.** `@id` holds the value of this field, as a reader of the header alone gets it: same
Java type, and the name of the member for an enum. If the parameter is an expression, `@id`
is still the value of the field: for `M(kind & 15)`, it is the value of `kind`.

**One value.** The header has the same byte orders in both readings ([ADR 0006](0006-byte-order.md)), so
the identifier has one value, for `@id` as for the key of the field. For example, a header holds a
`uint16` identifier, then sets big endian. The bytes `01 00` are the identifier 1, and never 256.

**Decoding.** `@id` is the first key of the map, and counts as one of its entries for the limit
`MAP_ENTRIES`. The field also keeps its own key. The diagnostics about its value are given
once, with the key of the field.

**Encoding.**

| `@id` | Result |
|---|---|
| Missing, or `null` | `IDENTIFIER_REQUIRED` |
| Wrong Java type, unknown member, value too large or out of range | The same codes as for a field, with the key `@id` |
| No case suits, and there is no default | `NO_MATCHING_CASE` |
| A case suits | This case is written, and the field takes its bits from `@id` |

The caller gives the identifier with `@id` only, and never has to repeat it: the library writes it
wherever the message holds it. A decoded map also holds the key of the field, and can be encoded
as it is:

| Key of the field, in the chosen case | Result |
|---|---|
| Missing, or `null` | Accepted: `@id` gives the value |
| Holds the same identifier | Accepted, without a diagnostic |
| Holds another one | `IDENTIFIER_REQUIRED`, with the key of the field |

**Where the identifier goes.** The encoder follows the header and the chosen case statement by
statement, as [ADR 0030](0030-content-chosen-by-written-values.md) says, to find the field that
takes the same bits. It looks at this case only.

**Last check.** Once the message is written, the encoder reads its header again. The reader must
choose the same case and find the same identifier. Otherwise encoding fails with
`IDENTIFIER_REQUIRED`, and the key `@id`.

**Reserved keys.** Every key that starts with `@` is reserved for the library. An unknown one gives
`UNUSED_KEY`, as any key that matches nothing.

**Limits.** An identifier equal to its no-statement value gives `@id` with `null`. A `null` names no
message, so this decoded map cannot be encoded. A main type that is a struct holding a switch has no
`@id`: the header keeps its ordinary keys, which are then the same for every message.

A boolean does not keep its number: a `bool8` that holds 5 gives `@id` with `true`, as for any
boolean (AMB-03), and the `WARNING` `UNUSUAL_BOOLEAN`. Encoded again, `true` is written as 1. If the
cases tell 5 from 1, the message is then another one, or is refused.

Project owner decision: D36.
