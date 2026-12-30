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

**Scope of a command.** `byte_order` takes effect where it is met, and lasts until the next one. It
never applies to what comes before it, even in the same structure. It goes on after the end of
the structure, of the `if` or of the iteration that holds it. Each message starts again with the
order stated outside the types, or else the default one.

**Order of one type.** `{byte_order=...}` applies to this type only. It wins over the order in effect,
and does not change it for what follows.

**Header read twice.** The library reads the header alone, then the main type from the first byte.
The second reading starts with the same order as the first one, so each field of the header has
the same value in both. Each command of the header takes effect again at the place where the
first reading met it, even if the content does not hold the header, as long as the content has
met no command of its own.

| Header, with little endian by default | Bytes | Values |
|---|---|---|
| `uint16 a; byte_order big_endian; uint16 b;` | `05 00 00 07` | `a` = 5, `b` = 7 |
| `uint8 a; byte_order big_endian;`, then a content `uint8 x; uint16 y;` | `05 00 07` | `x` = 5, `y` = 7 |

The default was big endian up to version 0.3.0. WSGD reads little endian, so the library
does too ([ADR 0031](0031-observed-behaviour.md)).

Project owner decisions: D8, D34, and the scope of a command, confirmed on 2026-12-30.
