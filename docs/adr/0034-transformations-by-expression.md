---
status: accepted
date: 2026-12-31
decision-makers: fsoaidev
---

# Undo a transformation only if one raw value is possible

## Context and Problem Statement

`{tei=...}` and `{tef=...}` give the value of a field from an expression on `this`, its raw value.
When encoding, the library must find `this` again. Which expressions can it undo, and what happens
with the others?

## Decision Drivers

- Decoding does as WSGD (D34)
- Never write a raw value chosen among several
- Same precision as for a quantum and an offset

## Considered Options

- The forms of ADR 0018, then a check
- Forms linear in `this` only
- Try every raw value

## Decision Outcome

Chosen option: "The forms of ADR 0018, then a check", because it uses one method for lengths and
transformations, and includes conditions, which WSGD accepts.

### Consequences

- Good: one solver, already limited in work
- Good: a condition is undone when the value tells which part gave it
- Bad: some decoded maps cannot be encoded, because two raw values give the same value

### Confirmation

Verified by the tests of FR-DEC-008, FR-ENC-008 and FR-MAP-008.

## Pros and Cons of the Options

### The forms of ADR 0018, then a check

- Good: covers sums, products, shifts, differences and conditions
- Bad: a value can be refused while others of the same field are accepted

### Forms linear in `this` only

- Good: any value can be undone
- Bad: refuses conditions, even where one raw value is possible

### Try every raw value

- Good: any expression
- Bad: impossible beyond 16 bits, and slow on hostile input

## More Information

**Decoding**

| Point | Rule |
|---|---|
| `this` | The raw value, once its bytes are in order. An integer for an integer type and `char`, a float for a float type |
| Other names | Constants, and the fields already met, with the value that any expression sees |
| No-statement value | Compared first, with the raw value. If equal, no transformation |
| Result | An integer for `tei`, a float for `tef`. Checked for each value: another kind stops the message with `EVALUATION_FAILED` |
| Range of the result | 64 bits, whatever the type: `tei=this * 1000` on a `uint8` of 10 gives 10000, and `tei=0 - this` gives -10 |
| Comparison | Gives 0 or 1, an integer |
| `min` and `max` | Checked on the result |
| Message identifier | Chosen with the result: with `tei=this - 1`, the byte `02` is the message 1, and `@id` is 1 |
| Java type | `Long` for `tei`, `Double` for `tef` ([ADR 0012](0012-java-types.md)) |

Example: `uint8{tei=this > 5 ? this - 5 : 0} a` gives 5 for the byte `0a`, and 0 for the byte `03`.

**Refused at load**, with `INVALID_DEFINITION`: `tei` with `tef`; one of them with `q` or `o`; two of the
same. This also covers an alias and its field. It covers one of them on an enum, a boolean, a text,
raw data, a structure or a bitfield.

**Encoding.** The candidates for `this` come from the table of
[ADR 0018](0018-invertible-length-expressions.md), where `x` is `this` and `n` is the value of the map.
Each one is transformed again with the original expression, and the reader's value is then checked
against the ranges.

| Case | Result |
|---|---|
| Form linear in `this`: `this`, `-this`, `this + b`, `b - this`, `this * a`, `this << a`, nested or not, and `this / a` for floats | The nearest raw value, as for a quantum (FR-ENC-008) |
| Other form of the table, one candidate gives exactly the value | This one |
| No raw value gives it, or none that the type can hold | `VALUE_DOES_NOT_FIT` |
| Several raw values give it, or the form is not in the table | `NOT_ENCODABLE` |
| A field of 6 bits at most, whatever the form | Every raw value is tried, as for a length ([ADR 0033](0033-sizes-from-the-content.md)) |
| No value in the map, or `null` | The no-statement value, or raw 0, as for any field ([ADR 0016](0016-default-value-zero.md)) |

| Description | Map | Byte |
|---|---|---|
| `uint8{tei=this * 2 + 1} a` | `a=21` | `0a` |
| `uint8{tei=this > 5 ? this - 5 : 0} a` | `a=3` | `08` |
| Same | `a=0` | `NOT_ENCODABLE`: 0 to 5 all give 0 |
| `uint8{tei=this / 10} a` | `a=3` | `NOT_ENCODABLE`: 30 to 39 all give 3 |
| `uint8{tei=7} a` | `a=7` | `NOT_ENCODABLE` |

In an array, the expression sees the fields met before the first element, as in WSGD. It never sees an element of
its own array.

Limits of the library, each one with `UNSUPPORTED_CONSTRUCT`: an index that depends on `this`, and, when encoding,
an identifier whose transformation uses another field. This field is not written yet when `@id` chooses the message.

A float divided by 0 stops the message, as in any expression (ADR 0028), while WSGD shows an infinite value. So does a
result beyond 64 bits, while WSGD keeps its lowest bits.

A warning at load, `TRANSFORMATION_NOT_INVERTIBLE`, tells that a transformation cannot always be undone. Priorities are those of
[ADR 0028](0028-expressions.md): `this * 3 / 2` is `this * (3 / 2)`, which is `this`.

An expression that uses another field takes the value written for it. If this field is a length that is
not settled yet, [ADR 0033](0033-sizes-from-the-content.md) applies: the map must give it. If a
length has a transformation, its candidates go through both expressions.

Project owner decision, on 2026-12-31.
