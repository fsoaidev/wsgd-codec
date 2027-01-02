---
status: accepted
date: 2026-12-30
decision-makers: fsoaidev
---

# Follow the observed behaviour of WSGD

## Context and Problem Statement

The documentation of WSGD leaves many points open (AMB-01 to AMB-62). The library first
chose an interpretation for each one. The project owner then ran 1,039 small descriptions
in Wireshark, in two series: many of them show another behaviour. Which one should the library have?

## Decision Drivers

- Existing descriptions must keep their meaning (G-01)
- Never give a wrong value in silence
- Work without the source code of WSGD ([ADR 0007](0007-independent-implementation.md))
- Users of version 0.3.0 must see what changes

## Considered Options

- Follow WSGD, except where it gives a wrong value or stops
- Keep the interpretations, and document the differences
- Give the caller an option to choose

## Decision Outcome

Chosen option: "Follow WSGD, except where it gives a wrong value or stops", because
descriptions are written and tested with WSGD: its behaviour is what their authors saw.

### Consequences

- Good: a description means the same thing in Wireshark and in the library
- Good: each point can be checked again, with the files of the comparison
- Bad: version 0.4.0 changes values that version 0.3.0 gave. The changelog lists them
- Bad: some rules look strange, such as the priorities of the operators

### Confirmation

Verified by QR-COM-001: a test reads the table of the comparison, and runs each case with
the library. The cases that need a construct not supported yet stay in another table, and none
must remain in version 1.0.0, except those that an exclusion covers.

## Pros and Cons of the Options

### Follow WSGD, except where it gives a wrong value or stops

- Good: one meaning for each description
- Bad: a new version of WSGD could behave otherwise

### Keep the interpretations, and document the differences

- Good: nothing to change
- Bad: two tools read the same message in two ways, and nobody is told

### Give the caller an option to choose

- Good: no incompatibility
- Bad: twice as many rules to test, and the caller cannot know which one is right

## More Information

**Changes of version 0.5.0.** They come from the comparison of 1,391 more descriptions, which put
several constructs together, on 2026-12-30.

| Point | Version 0.4.0 | Version 0.5.0 |
|---|---|---|
| Array of an alias that is itself an array (AMB-34) | The dimensions of the field come first in the key | Those of the alias come first, and change the fastest |
| Negative member of an enum, in a bitfield (AMB-38) | Read with a sign | Read without a sign: this member is never found |
| `K::a`, when an enum member and a constant have this name (AMB-65) | The constant | The member |
| Two `default` in a switch (AMB-56) | Error | The first one wins, with a `WARNING` |
| `print struct;` and `print switch;` (EXC-02) | Error | Accepted, without effect |
| Member name that starts with a digit (AMB-63), alias before its type (AMB-64), `bool8` in a bitfield (AMB-66), backslash in the path of an `include` (AMB-18), text on several lines (AMB-24), structure in the global data (AMB-67) | Error | Accepted |

**Conditions of the comparison.** 2026-12-29 and 2026-12-30, Wireshark 5.0.1, with the plugin built for
Wireshark 5.0.0, on Windows. The files and the results are in
[wsgd-comparison](../../src/test/resources/wsgd-comparison/README.md). Only what WSGD
shows is described, in the words of this project.

State in version 0.5.0:

| Result | Cases | Library |
|---|---|---|
| Same behaviour | 764 | Nothing to change |
| Another behaviour | 168 | Follows WSGD |
| WSGD gives a wrong value, or stops | 73 | Gives an error, or the right value |
| WSGD refuses the description | 49 | Accepts it |
| WSGD sees a packet, or formats a text for the screen | 36 | Handles one message, and gives its values |
| Observed in WSGD only | 1,340 | Not compared yet |

**What changes from version 0.3.0.** The details are in the
[language ambiguities](../requirements/language-ambiguities.md).

| Point | Before | Now |
|---|---|---|
| No byte order given (AMB-10) | Big endian | Little endian |
| Order set by the header (AMB-30) | Ends with the header | Still applies after the header, whatever the content ([ADR 0006](0006-byte-order.md)) |
| Priority of the operators (AMB-11) | That of the C language | One rank for each operator ([ADR 0028](0028-expressions.md)) |
| `char` (AMB-02) | Text of one character | Integer of 8 bits with a sign |
| `include` (AMB-18) | From the root folder | From the folder of the file that includes |
| Display text (AMB-23) | Ends at the next specification | Goes on up to the closing brace |
| Several `min` and `max`, in an alias and in a field too (AMB-39) | One range must match; those of the field only | One list of bounds, tried in their order |
| Text without its zero byte (AMB-05) | Error | Goes on up to the end of the message, with a `WARNING` |
| Little endian, or a text, inside a byte (AMB-04) | Error | Read |
| Range on an enum (AMB-31), alias of an array (AMB-34), `ns` on an enum (AMB-07), most words as names (AMB-25) | Error | Accepted |
| Charset of the description files (AMB-17) | UTF-8 | ISO-8859-1 |
| Number that starts with 0 (AMB-55) | Decimal | Octal |
| `default` before other cases (AMB-56) | The exact case wins | The other cases are never chosen |
| Array of several dimensions (AMB-60) | The last index changes the fastest | The first one does |
| Members added by `expand` (AMB-57) | Continue after the base | Start from 0 |
| `ns=0.1` on a `float32` (AMB-07) | Found | Never found, with a `WARNING` |
| `ns` on a text, or that no field can hold (AMB-07), texts between apostrophes (AMB-61), one name for two members (AMB-58), specifications without effect (AMB-59), members alone in a case (AMB-62) | Error | Accepted |

**Exceptions.** The library does not follow WSGD in three cases:

1. WSGD gives a wrong value, or stops. This covers what exceeds 64 bits, a shift outside 0
   to 63, a division or a remainder by 0, `0 ** -1`, a total length beyond the data, little
   endian on more than one byte when the width is not a whole number of bytes, and
   `string_nl(n)` with a line end inside, whose text WSGD loses. It also covers the fields
   of the header that come before a `byte_order`, and a text equal to its no-statement value (see
   below).
2. WSGD refuses a description that has one clear meaning. This covers `~`, `!`, a `? :`
   before the colon of another one, `else if`, a semicolon after a brace, `{hex}`, an integer
   given to a float variable and `3.0` to an integer one, a float as a condition, cases of
   several kinds, `byte_order` outside the types, a quantum in an alias and in its field, and
   the name of an array without an index. It also covers `+3`, spaces between braces, and quotes
   or spaces in the name of an included file.
3. WSGD keeps global data from one message to the next one of a packet. The library receives
   one message at a time, and starts again with each one (AMB-51).

**Not observed.** On the machine of the comparison, "little endian" and "the order of the
machine" cannot be told apart. The library uses little endian everywhere, so that the
result is the same on every machine. 

**Kept stricter.** What WSGD finds only when a message reaches it, or shows with a wrong value,
is refused at load if it is known there: `q=0`, an unknown name, a constant outside its type.

**Encoding a header that changes the order.** The main type starts with the order of the start of the
message, and each command applies from its place ([ADR 0006](0006-byte-order.md)). The encoder follows
the same rule, so it knows the order of a field when it writes it. One case remains: a content
that does not hold the header, while a condition of the header decides of the order. If a reader
of the result would not find the order used, encoding fails with `UNSUPPORTED_CONSTRUCT`.

**Fields before a `byte_order` of the header.** WSGD reads the header twice. It chooses the
message with the right order, then starts the second reading with the order that the header
left. A field of several bytes placed before the command is then shown with a wrong value:
with `uint16 kind; byte_order big_endian;` and the bytes `01 00 00 01`, WSGD chooses the
message 1 and shows 256. The library gives 1 in both readings
([ADR 0006](0006-byte-order.md)). This belongs to the first exception. It was observed on
2026-12-30. Project owner decision: D38.

**Text equal to its no-statement value.** An expression sees the text received, as it sees the raw
value of a number. WSGD gives it a fixed word of its own, which is not in the message: comparisons
and lengths are then wrong. With `string(1){ns="A"} v_a` and the byte `41`, `v_a == "A"` is true
in the library. The map holds `null`, as for a number. This belongs to the first exception.
Project owner decision: D39.

**Alias that names itself.** WSGD never ends with `alias A A;`. The library refuses, at load, any
alias that leads back to itself. This belongs to the first exception.

**Charsets.** WSGD compares the bytes of a description with those of a message. The library
does the same as long as the charset of the description and the one of the strings are the
same, which is the default. A caller who changes one should change the other.

Project owner decisions: D34, D39.
