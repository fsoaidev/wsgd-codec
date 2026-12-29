---
status: accepted
date: 2026-12-29
decision-makers: fsoaidev
---

# Calculate expressions exactly, and fail rather than guess

## Context and Problem Statement

Conditions, variables and constants need the result of expressions. The WSGD
documentation shows operators in examples only. What do they give for large numbers,
for a division by zero, or for values of different kinds?

## Decision Drivers

- Never give a wrong value in silence
- The same result on every machine
- The habits of the C language, which the documentation follows
- Limits apply to every step

## Considered Options

- Rules of C, made exact: what has no exact meaning is an error
- Rules of C as they are
- Decimal numbers of any size

## Decision Outcome

Chosen option: "Rules of C, made exact: what has no exact meaning is an error", because
usual descriptions keep the meaning that their authors expect, and a doubtful case is
seen at once. The rules are given below.

### Consequences

- Good: a wrong condition cannot come from an overflow or from a mix of kinds
- Bad: a description that relies on a silent conversion is refused by the operation that
  reaches it
- Good: compared with WSGD on 2026-12-29, most calculations give the same result. The
  rules were changed where WSGD showed a clear one, and the differences that stay are on
  purpose. All of them are listed below (QR-COM-001)

### Confirmation

Verified by the tests of FR-DEC-015, FR-DEC-026, FR-DEC-027 and QR-SEC-005: a table of
expressions, each operator at its limits, and a comparison with a simple calculation in
`BigInteger`.

## Pros and Cons of the Options

### Rules of C, made exact: what has no exact meaning is an error

- Good: every surprise has a code and a place in the description
- Bad: more cases to document

### Rules of C as they are

- Good: nothing to explain
- Bad: an overflow has no defined result, or a wrapped one (CWE-190)

### Decimal numbers of any size

- Good: no overflow
- Bad: division, shifts and `~` lose their usual meaning
- Bad: memory use must be limited too

## More Information

**Kinds of values**

| Kind | Given by |
|---|---|
| Integer, 64 bits with a sign | Integers, enums, booleans (0 or 1), and results of comparisons and logical operators (0 or 1) |
| Float, 64 bits | Floats, and integers whose quantum or offset is not an integer |
| Text | Texts and characters |

The language has no 64-bit unsigned type: `uint48` is the largest one. So every field
fits. An integer written in the description beyond 64 bits is refused at load. Raw data
has no value in an expression. A field equal to its no-statement value gives its raw
value (AMB-16).

**Operators**

| Operator | Rule | Example |
|---|---|---|
| `+` `-` `*` on integers | Exact. Beyond 64 bits: `ARITHMETIC_OVERFLOW` | |
| `/` on integers | Rounds toward 0 | `-7 / 2` is `-3` |
| `%` | Integers only. Takes the sign of the left operand | `-7 % 2` is `-1` |
| An integer with a float | The integer becomes a float | `3.0 / 4` is `0.75` |
| `**` | Groups from the right (AMB-27). Two integers give an exact integer. With a negative exponent, it is rounded toward 0, as for `/` | `2 ** 3 ** 2` is `512`; `2 ** -1` is `0`; `2.0 ** -1` is `0.5` |
| `<<` | Integers only. A multiplication by a power of two: beyond 64 bits, `ARITHMETIC_OVERFLOW` | `-1 << 3` is `-8` |
| `>>` | Integers only. Keeps the sign | `-8 >> 1` is `-4` |
| `&` `^` <code>&#124;</code> `~` | Integers only, on 64 bits | `~0` is `-1` |
| `==` `!=` `<` `<=` `>` `>=` | Two numbers, compared without rounding, or two texts, by the codes of their characters | `1 == 1.0` is `1` |
| `+` on two texts | Joins them | `"a" + "b"` is `"ab"` |
| `&&` <code>&#124;&#124;</code> `!` `?:` and conditions | A number other than 0 is true. A text is an error | `!5` is `0` |

`&&`, `||` and `?:` calculate only the operands that they need, from left to right. So
`n != 0 && 10 / n > 2` never divides by zero.

**What has no result** gives `EVALUATION_FAILED`: a division or a remainder by 0, on
integers as on floats; 0 with a negative exponent; a shift by less than 0 or by more than 63; an operand of the wrong
kind; a number compared with a text; a result that is infinite or not a number, while the
operands are finite; a name that has no value at this point; an index outside the array.
A field can itself hold an infinite value or NaN: these follow IEEE 754.

**Texts.** A backslash is a plain character, and the first quote always ends the text
(AMB-24). So `"\t"` has two characters, `"C:\temp\"` is complete, and a text cannot hold a
quote. A text is limited by `TEXT_LENGTH`.

**Work.** Each value and each operator counts for one step of `EVALUATION_STEPS`; a text
counts for its length too. An expression uses the stack only as deep as its text is
nested, which `TEXT_NESTING` limits.

**Names**

- The full name, or the end of it. The last one met in the message wins.
- `name[index]` is an element of an array. The number of an iteration and the one of a
  repeated name are not parts of the name: in a loop, `sample` is the last one read.
- Loading fails for a name that no path from the start of a message can define before the
  place that uses it. If only some paths define it, the operation fails when it needs the
  name without a value.

**Variables**

- A variable is a field whose raw value comes from an expression: its quantum, its offset,
  its ranges and its no-statement value apply as for a field (AMB-47).
- The value must fit the type: `300` is an error for a `uint8`, and so is `2.5` for any
  integer. The code is `EVALUATION_FAILED`, or `INVALID_DEFINITION` for a constant.
  Nothing is cut. A `float32` is rounded to its precision.
- For an array, every element gets the value.
- `set` gives the value as the expressions see it: no transformation applies. On a
  variable, the map gets this last value. On a field, the map keeps the value read.
- Two values of the same name in one sequence of statements, the second one a variable,
  are an error at load: the documentation forbids it.
- Global data follow the same rules, are not in the map, and start again with each reading
  of the message: once to read the header, once for the content.

**Comparison with WSGD.** The project owner ran 56 calculations, and texts, on 2026-12-29:
plugin built for Wireshark 5.0.0, used with Wireshark 5.0.1. 45 calculations give the
same result. Priorities, and the way operators are grouped, are confirmed (AMB-27).

Two rules of this decision were changed to follow what was observed:

| Case | Before | Now, as WSGD |
|---|---|---|
| Two integers with a negative exponent | A float: `2 ** -1` was `0.5` | An integer: `2 ** -1` is `0` |
| A backslash in a text | Started an escape | Is a plain character |

These differences stay, since a wrong value in silence is worse than an error:

| Case | WSGD | Library |
|---|---|---|
| `+` or `**` beyond 64 bits | Wrong value | `ARITHMETIC_OVERFLOW` |
| Shift outside 0 to 63 | Wrong value | `EVALUATION_FAILED` |
| `1.0 / 0` | `inf` | `EVALUATION_FAILED` |
| Integer divided by 0, or its remainder | `tshark` stops abnormally | `EVALUATION_FAILED` |

WSGD refuses these, and the library accepts them. A description made for WSGD does not
hold them, so its meaning does not change:

- the operators `~` and `!`
- a `? :` inside another one without parentheses
- an integer given to a float variable
- `3.0` given to an integer variable

Not compared, and chosen to agree with the rest: `1 ** -1`, `(-1) ** -1`, `0 ** -1`, a
negative exponent with a float, and the backslashes of a `.wsgd` file.

Project owner decision: points validated on 2026-12-29 for version 0.4.0, then changed the
same day after this comparison.
