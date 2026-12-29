---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Limit no-statement values to integers and floats

## Context and Problem Statement

The documentation shows `{ns=...}` on integers and floats only. It does not
mention aliases, enums, bit-field members or array elements, nor the form of the
value.

## Decision Drivers

- Stay close to the documentation
- Detect faults when loading

## Considered Options

- Any type that resolves to an integer or a float
- Only types written directly as integer or float
- All types, enums and strings included

## Decision Outcome

Chosen option: "Any type that resolves to an integer or a float", because an
alias is only another name for its type. The rules are given below.

### Consequences

- Good: faults are found at load
- Bad: `ns` has no effect on an enum. WSGD accepts it there, so the library does too, with
  a `WARNING` (AMB-07, [ADR 0031](0031-observed-behaviour.md))

### Confirmation

Verified by the tests of FR-DEC-007, FR-DEC-025, FR-DSC-010.

## Pros and Cons of the Options

### Any type that resolves to an integer or a float

- Good: covers aliases, bit-field members and array elements without a special
  rule
- Bad: enums are left out

### Only types written directly as integer or float

- Good: literal reading
- Bad: an alias would lose its meaning

### All types, enums and strings included

- Good: most general
- Bad: not supported by any text

## More Information

- **Comparison** takes place before transformation, after byte order.
- **Value**: a constant expression. It must fit the type, or loading fails: 65535
  is refused on an `int16`, whose raw value would be -1.
- **Check at load**: a number written directly, with or without a sign, is checked
  by the loader. Any other expression is calculated just after it, then checked
  ([ADR 0029](0029-constants-at-load.md)). The same applies to a zero quantum.
- **Floats**: the value is first rounded to the size of the field, then compared.
  NaN matches any NaN.
- **Aliases** pass their value on. If the field sets its own, that one wins.
- **Arrays**: each element is compared.
- **Expressions** that use such a field see its raw value (AMB-16).
- **Length fields**: a size is computed from the raw value. When encoding, the
  rules of [ADR 0003](0003-computed-lengths.md) apply, never the no-statement
  value.
