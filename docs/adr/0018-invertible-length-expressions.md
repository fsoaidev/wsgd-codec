---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Invert length expressions by finding candidates

## Context and Problem Statement

To compute a length, the encoder must find the value `x` for which a size
expression gives the size `n` of the data written. Which expressions can it
handle?

## Decision Drivers

- Never write a wrong length
- Cover the usual forms
- Predictable behaviour, known when loading

## Considered Options

- Symbolic inversion of a list of forms, then a check
- Try every value of the field
- Linear forms only

## Decision Outcome

Chosen option: "Symbolic inversion of a list of forms, then a check", because it
covers the usual forms and always proves its result. The method and the forms
are given below.

### Consequences

- Good: a `WARNING` at load tells which lengths may need the caller
- Bad: products of two unknown lengths, such as rows by columns, need values
  from the map

### Confirmation

Verified by the tests of FR-ENC-004 to FR-ENC-007.

## Pros and Cons of the Options

### Symbolic inversion of a list of forms, then a check

- Good: exact and fast
- Good: the description can be classified at load
- Bad: other forms need a value from the caller

### Try every value of the field

- Good: handles any expression
- Bad: impossible beyond 16 bits; slow on hostile input

### Linear forms only

- Good: very simple
- Bad: leaves out conditions, which the documentation shows

## More Information

**Method**

1. Find the candidates for `x` that fit the type and the ranges of the field.
2. Evaluate the original expression with each one, and keep those that give `n`.
3. No candidate: fail. One: use it. Several: keep the value of the map if it is
   one of them, or else fail.

| Form, where `x` is the length and `a`, `b` are known | Number of candidates |
|---|---|
| `x`, `-x`, `x + b`, `x - b`, `b - x` | One at most |
| `x * a`, `x << a`, with `a` not 0 | One at most |
| `x / a`, `x >> a` | Often several |
| `x % a`, `x & a` | Often several |
| `cond ? e1 : e2`, where each part is one of these forms | Those of both parts, filtered by the condition |
| Any other form | Unknown: the value of the map is required, and checked |

`a` and `b` may use constants and fields that are already written. These forms
can be nested. When `x` has a transformation, its decoded value takes part in the
expression.

Operators have the priorities of [ADR 0028](0028-expressions.md): `x * 4 / 2` is
`x * (4 / 2)`, not `(x * 4) / 2`.

When one length measures several pieces of data, all must agree, or encoding
fails. The same method applies to `MSG_TOTAL_LENGTH` and to loop sizes.
