---
status: accepted
date: 2026-12-31
decision-makers: fsoaidev
---

# Compute sizes from the content, in one walk

## Context and Problem Statement

A size can come from the message: the number of elements of an array, the length of a text, the
size of a loop, the total length. When encoding, the field that gives it is often written before
what it measures, and the map may leave it out. How does the encoder find it, without any guess
and with a bounded amount of work?

## Decision Drivers

- Callers should not compute lengths (D3)
- Never guess a length, never write one that a reader would misread (D10, D15)
- A decoded map should be encoded as it is
- The work must stay in proportion to the message

## Considered Options

- One walk: reserve the place of each length, measure the content, then solve
- Encode again until the lengths are stable
- Compute every length from the keys of the map before the walk

## Decision Outcome

Chosen option: "One walk: reserve the place of each length, measure the content, then solve",
because it always ends, and each length is proved by what a reader will do with it.

### Consequences

- Good: most lengths can be left out of the map
- Good: the same method serves arrays, texts, loops and the total length
- Bad: a length that a condition reads must be in the map, if the content that it measures comes later
- Bad: a loop whose size is wrong in the map is now corrected; version 0.4.0 followed this size

### Confirmation

Verified by the tests of FR-ENC-004 to FR-ENC-007, FR-ENC-014, FR-ENC-016, and FR-ENC-023 to
FR-ENC-025, and by round trips.

## Pros and Cons of the Options

### One walk: reserve the place of each length, measure the content, then solve

- Good: bounded work, and one piece of code for every decision
- Bad: the value is not known while the walk goes from the field to its content

### Encode again until the lengths are stable

- Good: conditions can use any length
- Bad: may never be stable, or be stable for several values: choosing one is a guess

### Compute every length from the keys of the map before the walk

- Good: conditions can use the lengths of arrays
- Bad: the keys must first tell which branches exist, which [ADR 0030](0030-content-chosen-by-written-values.md)
  refuses

## More Information

### Reading a size

The rules below were observed in WSGD ([ADR 0031](0031-observed-behaviour.md)).

| Point | Rule |
|---|---|
| Value | What an expression sees: after `q`, `o`, `tei` and `set`; the raw value if the field is equal to its no-statement value |
| When | Once, before the first element. An element that changes the field changes nothing |
| Kind | An integer, a character, a boolean or an enum. A float is refused even if it is whole: `4 * 0.5` is not a size |
| Negative, a float or a text | The field is skipped, with a `WARNING`. The map has no key for it, and reading goes on. If the size is constant, loading fails |
| Size of a loop | A negative one skips the loop, with a `WARNING` (AMB-50). A float or a text stops the message with `EVALUATION_FAILED`, as WSGD stops it |
| 0 | Nothing is read, without a diagnostic |
| Beyond the data | `TRUNCATED_MESSAGE` |
| Several dimensions | If one of them is negative or not an integer, the whole field is skipped |

Example: `uint8 n; uint8[n - 1] a; uint8 next;` with the bytes `00 05` gives `n=0`, no key `a[...]`,
`next=5`, and a `WARNING`.

**Before any allocation**, the length of a text or of raw data is compared with the bytes that
remain. The elements of an array are never allocated in advance: each one is read, and counted
by the limits.

### Reading up to the end

*End* is the end of the message: its total length, or else the limit of the buffer. *Trailer* is
`MSG_TRAILER_LENGTH`, or 0. It is left out even inside a structure, and even without a total length.

| Construct | Rule |
|---|---|
| `[*]` | An element is read as long as the position is before *end - trailer*. There may be none |
| `[+]` | The same, but a first element is always read, even in the trailer. `EMPTY_ARRAY` if no byte remains at all |
| An element that starts before the trailer and ends in it | It is read whole. What follows then lacks data |
| An element that goes past *end* | `TRUNCATED_MESSAGE` |
| `raw(*)`, `subproto(*)`, `insproto(*)` | All the bytes up to *end - trailer*. There may be none. The position must be on a byte |
| Place | `[*]` and `[+]` can only be the last dimension: `[2][*]` is accepted, `[*][2]` is an error at load. The dimensions of an alias come first (AMB-34) |
| Inside a loop with a size | The size of the loop does not bound them |
| Elements that read nothing | The first one that reads no bit stops the message, with `LIMIT_EXCEEDED`, if another one would follow. A `[+]` can have its only element empty, in the trailer |

Example, with `MSG_TRAILER_LENGTH 1`: `uint8[*] a; uint8 last;` and the bytes `0a 0b 0c` give
`a[0]=10, a[1]=11, last=12`.

### Counting the elements when encoding

One pass over the keys, before the walk, notes the highest index of each dimension under each path.

| Case | Number of elements |
|---|---|
| Computed or open dimension | The highest index plus one, for each dimension apart. Keys `a[1][0]` and `a[0][2]` give 2 by 3 |
| Hole | Its elements take their default value |
| No key | 0 |
| Fixed dimension, or a size without any length to find | The size. A key beyond gives `UNUSED_KEY`; a missing element takes its default value |
| Elements that give no key, such as padding alone | Not counted: the map must give the length |
| `[+]` without a key | `EMPTY_ARRAY`: no element is invented. If an element may have no key, such as padding, one is written |

The keys do not always tell the number of elements. Then the size of the map is used, and must be there:

- The last elements may have no key: a structure whose fields are all in a branch, for example. A size of the map
  that is larger than the number of elements found in the keys is kept.
- Two fields of one structure have the same name and a loop holds one of them, or two arrays have no name: the
  keys of one can be taken for those of the other, since a loop without iterations gives no key. This is searched
  once, at load, through 16 types without a name inside each other and 1,000,000 statements; beyond, the keys of
  the whole description tell nothing (TH-01). For `[*]` and `[+]`, no length of the map can help: encoding such
  keys fails with `UNSUPPORTED_CONSTRUCT`. Giving a name to one of the arrays is enough.
- Padding that goes up to the end, such as `spare[*]`, has no key and no length: none is written. If a reader would
  then not find the same message, encoding fails with `LENGTH_INCONSISTENT`.

An index beyond the limit on elements fails at once with `LIMIT_EXCEEDED`, before anything is written.
So does the product of the dimensions.

### Finding the lengths

A *length* is a field of integers on which a size depends, directly or through variables and `set`.
When the walk meets it, its place is reserved.

**What measures it.** Each size met later gives one condition on it.

| Content | Condition |
|---|---|
| Array | The size is the number of elements |
| `raw(n)`, `subproto(n)`, `insproto(n)` | The size is the number of bytes of the value |
| `string(n)` | The size is at least the number of bytes of the text, in the charset of the strings |
| `string_nl(n)` | The same. If the size is larger than the text, a line feed follows the text |
| Loop with a size | The size is the number of bytes, or of bits, that its iterations write |
| `MSG_TOTAL_LENGTH` | The size is that of the message |

**Which value is written.**

| Map | Result |
|---|---|
| A value that meets every condition | It is kept, without a diagnostic |
| `null`, and the no-statement value meets every condition | The no-statement value is written |
| Any other case, one value possible | This value. `LENGTH_REPLACED` if the map gave another one |
| Any other case, several values possible | `LENGTH_REQUIRED` if the map gives none, or `LENGTH_INCONSISTENT` |
| No value possible: the contents disagree, or the field is too small | `LENGTH_INCONSISTENT` |

- For a text alone, the value possible is the length of the text, or of the text and its line feed: a
  shorter content of the field is not an ambiguity but a padding, which only the caller can want.
- The no-statement value is a candidate only if the map gives `null`, or if nothing else suits. With
  `uint8{ns=4}{q=2} n` and 4 elements, a missing `n` is written 2, and `null` is written 4.
- Raw data without a value in the map has 0 bytes, as an array without a key has 0 elements. A text without
  a value takes its default, which is empty or its no-statement text, and a larger size is kept.
- There is one walk: the size of a text is settled when the text is written. If a longer text, or an array,
  then needs a larger value of the same length, the contents disagree. A value of the map that suits both is kept.
- A length that nothing measures, because its content is in another branch, is an ordinary field.
- The candidates come from [ADR 0018](0018-invertible-length-expressions.md). With several
  lengths in one expression, such as `rows * cols`, the map must give all of them but one.
- A size can depend on a length through variables and `set`: the encoder follows the calculation.
  After `set n = n - 2;`, a size `[n]` with 5 elements makes the field 7. Each step counts
  as work. A chain can have 64 calculations, and depend on 64 lengths; beyond, the map must give the length.

**Skipped content.** If the map gives a length that makes a size negative, and no key for the content,
the length is kept, with the same `WARNING` as when decoding. If the map has keys for the content,
or leaves the length out, the length is computed.

| Description | Map | Bytes |
|---|---|---|
| `uint8 n; uint8[n] a;` | `a[0]=10, a[1]=11` | `02 0a 0b` |
| Same | `n=5, a[0]=10` | `01 0a`, `LENGTH_REPLACED` |
| `uint8 n; string(n) t;` | `t="AB"` | `02 41 42` |
| Same | `n=4, t="AB"` | `04 41 42 00 00` |
| Same | `n=1, t="AB"` | `02 41 42`, `LENGTH_REPLACED` |
| `uint8 n; uint8[n / 2] a;` | `a[0]=10` | `LENGTH_REQUIRED`: 2 and 3 suit |
| Same | `n=3, a[0]=10` | `03 0a` |
| `uint8 n; uint8[n] a; uint8[n] b;` | `a[0]=1, a[1]=2, b[0]=3` | `LENGTH_INCONSISTENT` |

### Lengths used by a condition

An expression that is not a size, such as a condition, sees the fields already written, in the same
structure or before it, as a reader does ([ADR 0030](0030-content-chosen-by-written-values.md)). The map
is needed only for a length whose value is not known yet at this point.

| Field that the condition reads | Value that it sees |
|---|---|
| Ordinary field, with `hide` or not | The value written, its default included |
| Variable | Its value, calculated again from what is before it. The map is not read for it. If it uses a length, the two rows below apply to this length |
| Length that a content already written measures | The value that this content gives, by the rules above. The map may leave it out |
| Length whose content comes later | The value of the map. `null` stands for the no-statement value. Without it: `LENGTH_REQUIRED` |

If several values suit the content already written, and the map gives none, the code is `LENGTH_REQUIRED`
too. At the end, if a length is not the one that a condition has seen, the code is
`BRANCH_CHANGED_BY_LENGTH`.

| Description | Map | Result |
|---|---|---|
| `uint8 n; uint8[n] a; if (n > 1) { uint8 b; }` | `a[0]=1, a[1]=2, b=3` | `02 01 02 03`: `a` has given `n` |
| Same | `n=5, a[0]=1` | `01 01`, `LENGTH_REPLACED`: the condition sees 1 |
| `uint8 k; uint8 n; if (k == 1) { uint8[n] a; }` | `k=1, a[0]=9` | `01 01 09`: `k` is an ordinary field |
| `uint8 k; var uint8 n = k + 1; if (n > 1) { uint8 b; }` | `k=1, b=3` | `01 03`: `n` is calculated |
| `uint8 n; if (n > 0) { uint8[n] a; }` | `a[0]=1` | `LENGTH_REQUIRED`: the content comes later |
| Same | `n=1, a[0]=1` | `01 01` |
| Same | `n=2, a[0]=1` | `BRANCH_CHANGED_BY_LENGTH` |

A decoded map always has these lengths. A variable that only leads to sizes needs nothing.

### Loops with a size

If a length gives the size, the content decides, as for an array: the number of iterations is the
highest index of the iteration among the keys of the loop, plus one. If the size depends on no
length, version 0.4.0 does not change: iterations go on until the size.

| `uint8 n; loop_size_bytes (n) { uint8 x; }` | Version 0.4.0 | Version 0.5.0 |
|---|---|---|
| `x[0]=1, x[1]=2` | `LENGTH_REQUIRED` | `02 01 02` |
| `n=1, x[0]=1, x[1]=2` | `01 01`, `UNUSED_KEY` | `02 01 02`, `LENGTH_REPLACED` |
| `n=3, x[0]=1, x[1]=2` | `03 01 02 00` | `02 01 02`, `LENGTH_REPLACED` |

If `break` leaves the loop, a reader leaves it at the same place: the size only has to be larger than
the start of the last iteration. A value of the map that suits is kept; otherwise the size is
the one of what was written.

### What a reader finds

Open contents have no length. After the walk, the encoder checks that a reader stops at the same place:
the last element starts before *end - trailer*, or is the first of a `[+]`, and what follows it starts
at *end - trailer* or after. For `raw(*)`, what follows starts exactly there, or after if it is empty.
Otherwise the code is `LENGTH_INCONSISTENT`, with the key of the content. This refuses elements in a
second `[*]`, or a field after `[*]` that no trailer announces. It also refuses an element that takes no
space before another one, since a reader stops there.

### Work

Counting the keys costs one step for each index of each key. A condition on a length is checked in
constant time. The candidates are listed only if there are 64 of them at most, for example for a field of 6 bits:
otherwise, if several may suit, the map is needed. So encoding stays in proportion to the message (QR-PER-001).
The room left in the buffer is checked before a text is completed with zeros.

Project owner decision, on 2026-12-31: a missing length is computed for a text that could be padded, a
condition sees the fields already written and needs the map only for a length not known yet, and a
wrong loop size is replaced.

Project owner decision, on 2027-01-02: an open array stops at its first element that reads nothing, rather than
at the limit on elements, which took seconds with the default limits.
