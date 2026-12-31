---
status: accepted
date: 2026-12-30
decision-makers: fsoaidev
---

# Apply no-statement values to numbers and texts

## Context and Problem Statement

The documentation shows `{ns=...}` on integers and floats only. It does not
mention aliases, enums, bit-field members or array elements, nor the form of the
value.

## Decision Drivers

- Do as WSGD ([ADR 0031](0031-observed-behaviour.md))
- Tell the author when a value has no effect

## Considered Options

- Any type that resolves to an integer, a float or a text
- Only types written directly as integer or float
- All types, enums and structures included

## Decision Outcome

Chosen option: "Any type that resolves to an integer, a float or a text", because
this is what WSGD does, and an alias is only another name for its type. Up to
version 0.3.0, texts were refused, and so was a value that does not fit its type.
The rules are given below.

### Consequences

- Good: a description means the same thing in Wireshark and in the library
- Bad: `ns` has no effect on an enum, a boolean, a structure, a bitfield and raw data, nor
  with a value that the field cannot hold. The library accepts them as WSGD does, with a
  `WARNING` at load (AMB-07, AMB-59)

### Confirmation

Verified by the tests of FR-DEC-007, FR-DEC-025, FR-DSC-010.

## Pros and Cons of the Options

### Any type that resolves to an integer, a float or a text

- Good: covers aliases, bit-field members and array elements without a special
  rule
- Bad: enums are left out

### Only types written directly as integer or float

- Good: literal reading
- Bad: an alias would lose its meaning

### All types, enums and structures included

- Good: most general
- Bad: WSGD ignores it there

## More Information

- **Comparison** takes place before transformation, after byte order.
- **Value**: a constant expression, of the kind of the field: a number for a number, a
  text for a text. Otherwise loading fails. A value that the field never holds is accepted
  with a `WARNING`: 65535 on an `int16`, whose raw value would be -1, or a text longer than
  the field.
- **Check at load**: a number written directly, with or without a sign, is checked
  by the loader. Any other expression is calculated just after it, then checked
  ([ADR 0029](0029-constants-at-load.md)). The same applies to a zero quantum.
- **Floats**: nothing is rounded. A `float32` is never equal to 0.1, which it cannot hold;
  it can be equal to 2.5. A `float64` can be equal to 0.1.
- **Texts**: the text given to the application is compared, without its end mark nor the zeros
  that complete the field. `ns=""` has no effect.
- **Aliases** pass their value on. If the field sets its own, that one wins.
- **Arrays**: each element is compared.
- **Expressions** that use such a field see its raw value, or the text received (D39). A variable that only copies it is
  also `null` (AMB-16).
- **Encoding** writes the value for `null`. If the field cannot hold it, the default value is
  written ([ADR 0016](0016-default-value-zero.md)).
- **Length fields**: a size is computed from the raw value. When encoding, the
  rules of [ADR 0003](0003-computed-lengths.md) apply, never the no-statement
  value.
