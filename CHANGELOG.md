# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Versions follow
[Semantic Versioning](https://semver.org/). Before 1.0.0, the API may change
from one minor version to the next.

## [0.5.0] - 2027-01-02

This version handles sizes that come from the message, contents that go up to its end, and
transformations by an expression. When encoding, it computes the lengths: leave them out of the
map. It is on GitHub only: the next version on Maven Central will be 1.0.0. An application compiled
with version 0.4.0 runs without being compiled again, but some descriptions give other keys or
values, or are refused: read "Incompatible changes".

### Added

- `print struct;` and `print switch;`, without effect, as the other forms of `print`.
- Forms that WSGD accepts: names of enum members that start with a digit, an alias before the type
  that it names, `bool8` in a bitfield, a backslash in the path of an `include`, a text on several
  lines, a structure of variables in the global data. A second `default` in a switch is accepted,
  and never chosen.
- When decoding, sizes that the message gives, or that must be calculated: arrays, texts, raw data. If a size
  is negative or is not an integer, the field is skipped, with the new diagnostic code `INVALID_SIZE`.
  Contents that go up to the end of the message: `[*]`, `[+]` and `raw(*)`. They stop before the
  trailer. If an element of such an array reads nothing before this point, decoding fails at once with
  `LIMIT_EXCEEDED`.
- When decoding, `MSG_TOTAL_LENGTH` can be any expression on the header.
- When encoding, the lengths are computed from the content: sizes of arrays, texts, raw data and loops,
  through variables and `set`. The map may leave them out. The highest index of the keys gives the number
  of elements. If several values suit, the map must give one: `LENGTH_REQUIRED` names it. The total length can
  have the same forms, and can come after a condition, a loop or a computed array.
- When encoding, contents that go up to the end of the message. If a reader would not stop where such a content
  ends, encoding fails with `LENGTH_INCONSISTENT`. Two arrays without a name in one structure share their keys:
  encoding an open one fails with `UNSUPPORTED_CONSTRUCT`.
- Transformations by an expression, `tei` and `tef`, in both directions. `tei` gives a `Long` and `tef` a
  `Double`. When encoding, the library writes the only raw value that gives the value of the map. If several
  raw values may give it, encoding fails with `NOT_ENCODABLE`. The new diagnostic code
  `TRANSFORMATION_NOT_INVERTIBLE` tells it when the description is loaded.

### Changed

**Incompatible changes**, to do as WSGD:

- In an array whose type is an alias of an array, the indexes of the alias come first in the key, and
  change the fastest. With `alias Pair uint8[2]`, the second value of a field `Pair[3]` has the
  index `[1][0]`, no longer `[0][1]`.
- In a bitfield, an enum is read without a sign: a negative member is never found there.
- If an enum member and a constant have the same full name, it now stands for the member.
- The size of a loop and the total length must be integers. A float is refused, even if it is whole, such as
  `n * 0.5` or the value of a field with a decimal quantum: `EVALUATION_FAILED` for a loop,
  `INVALID_MESSAGE_LENGTH` for the total length. The encoder no longer writes such a total length.
- When encoding, the keys of the map decide of the number of iterations of a loop whose size comes from a length.
  A wrong size is replaced, with `LENGTH_REPLACED`. Version 0.4.0 followed this size.
- When the description has sizes to compute, a key whose index is beyond the limit on elements fails at once with
  `LIMIT_EXCEEDED`.
- A constant size that is negative or is not an integer is refused when the description is loaded.
- Two transformations of one value are refused when the description is loaded: `tei` with `tef`, or one of them
  with `q` or `o`, those of an alias included.

### Fixed

- A long chain of aliases, more than a thousand of them, exhausted the stack when the description was
  loaded: `WsgdCodec.load` failed with a `StackOverflowError`. Version 0.4.0 has this fault. A chain of
  any length is now accepted.

## [0.4.0] - 2026-12-31

This version handles expressions, variables, conditions and loops, in both directions, and
follows the behaviour of WSGD in Wireshark. It is on GitHub only: the next version on Maven
Central will be 1.0.0. An application compiled with version 0.3.0 runs without being compiled
again, but must give the key `@id` to encode, and some descriptions give other values: read
"Incompatible changes".

### Added

- Expressions: operators, `?:`, texts. Constants, and values of `ns`,
  `q`, `o`, `min` and `max` that must be calculated.
- Variables with `var`, and `set`. A variable has a key in the decoded map. When encoding,
  it is calculated again, and its value in the map is ignored without a diagnostic.
- `if` and `else`, and switches at every place where a type is allowed, `switch_expr`
  included. When encoding, the values written choose the branch.
- Loops: `while`, `do`, `loop_size_bytes` and `loop_size_bits`, with `break` and `continue`.
  The keys have the number of the iteration: `sample[0]`. When encoding, the values written
  decide how many iterations there are, and the size of a loop must be in the map.
- Diagnostic code `LOOP_SIZE_EXCEEDED`.
- Global data, which start again with each message.
- The reserved key `@id`, which names the message: see the incompatible changes. The choice of
  the content can use an expression on the identifier, and the identifier can come after a
  condition or a loop.
- A content that depends on the total length needs this length in the map when encoding.
  Without it the code is `LENGTH_REQUIRED`, and with a wrong one `BRANCH_CHANGED_BY_LENGTH`.
- Aliases of arrays, `+` before a value of an enum, and almost every word as the name of a
  field: only `struct`, `switch` and `include` are refused. Diagnostic code
  `DISCOURAGED_NAME`, for the names that the documentation of WSGD forbids.
- `min` and `max` on an enum and on a boolean. `ns` on a text. Diagnostic code
  `IGNORED_SPECIFICATION`, for what has no effect: `ns` on an enum, a boolean, a structure, a
  bitfield or raw data, `ns` with a value that the field cannot hold, `min`, `max` and `q` on a
  type without a value of its own.
- Texts between apostrophes, the same name for two members of an enum, and the names of members
  alone in the cases of `switch Name Enum`.
- Each release on GitHub comes with the library, and an attestation of the tag from which it
  was built.
- Texts, and little endian integers of whole bytes, that start inside a byte.
- Diagnostic code `UNTERMINATED_TEXT`.

### Changed

**Incompatible changes.** The key `@id` names the message, whatever its content:

- When encoding, the map gives the message identifier with the key `@id` only. The key of its
  field, such as `header.kind`, does not choose the message any more: replace it with `@id`.
  Without `@id` the code is `IDENTIFIER_REQUIRED`, also if this other key holds another
  identifier.
- When decoding, the map starts with `@id`, and still has the key of the field. A decoded map
  can be encoded as it is, except if the identifier, or the size of a loop, is equal to its
  no-statement value, or if a value is out of its range.
- A message whose content is chosen by several fields of the header, or by none, is decoded
  without `@id`, and cannot be encoded.

The descriptions were compared with WSGD in Wireshark, and the
library now does as WSGD:

- The priorities of the operators are not those of the C language: each operator has its own
  rank. `3 * 3 / 5` is `3 * (3 / 5)`, and `1 << 2 < 3` is `1 << (2 < 3)`.
- `include` starts from the folder of the file that holds it, no longer from the root folder.
  A `DescriptionSource` still receives a path from the root.
- The text of a display goes on up to the closing brace: in `{d=at %d:max=5}`, there is no
  `max` any more. Write `{max=5:d=at %d}`.
- Without any `byte_order`, a message is little endian, no longer big endian. Write
  `byte_order big_endian;` at the start of the header to keep the values. The diagnostic
  `BYTE_ORDER_NOT_STATED` now comes only if the order matters, at the first field concerned.
- The byte order set by the header still applies after it, whatever the content. It ended with
  the header before, if the content did not hold it. As before, a command `byte_order` never
  applies to a field that precedes it, in the header too.
- A `char` is an integer from -128 to 127, in the map as in expressions, no longer a text of
  one character. When encoding, a text is refused for it.
- In an expression, a boolean has its raw value: 2 stays 2. The map still gives `true`.
- A text without its end mark goes on up to the end of the message, with the `WARNING`
  `UNTERMINATED_TEXT`. This was the error `TRUNCATED_MESSAGE`.
- Several `min` and `max`, those of an alias and then those of its field, form one list, tried in
  the order of the text. `{max=10}{max=50}` accepts 7 and refuses 12, and `{max=5}{min=20}`
  accepts 2 and 32. One range had to match before, and those of a field replaced those of its
  alias. The rule is in the language ambiguities (AMB-39). `{min=5:max=10}` does not change. A
  NaN is no longer out of range.
- A number that starts with 0 is octal: `010` is 8. `09` and `010.5` are refused.
- The cases that follow `default` are never chosen. Put `default` last. The diagnostic
  `IGNORED_SPECIFICATION` reports them.
- In an array of several dimensions, the first index changes the fastest: `[2][3]` reads
  `[0][0]`, `[1][0]`, `[0][1]`. Exchange the sizes to keep the values.
- With `expand`, the first member given with `-` is 0. It followed the last member of the base.
- A variable that only copies a field equal to its no-statement value is also `null`.
- `ns=0.1` on a `float32` is never found: this type cannot hold 0.1. Write the exact value, or
  use a `float64`.
- A variable or a constant of type `float32` keeps all its digits.
- A variable of a boolean type accepts any number of its size, with `UNUSUAL_BOOLEAN`.
- A loop whose size is negative is skipped, with `LOOP_SIZE_EXCEEDED`. This was an error.
- An `ns` that does not fit its type gives `IGNORED_SPECIFICATION`, no longer an error.
- Description files are read in ISO-8859-1 by default, no longer in UTF-8. For names or texts
  that are not in ASCII, call `withDescriptionCharset(StandardCharsets.UTF_8)`, and choose the
  same charset for the strings of the messages if the description compares them. The mark at
  the start of a UTF-8 file is skipped, whatever the charset.

Other changes:

- An expression that uses no field is calculated when loading. A fault in it, such as a
  division by zero or a constant too large for its type, gives a `DescriptionException`
  with its place.
- A backslash in a text is a plain character, as in WSGD: `"C:\temp\"` is a complete text.
  A text cannot hold a quote any more.
- A name that no field can give at the place that uses it, and a whole array changed by
  `set`, are refused when loading. A description that uses such a name in a part that
  no message reached was accepted before.
- The header of a message is read again once written. If a reader would take the message for
  another one, encoding fails with `IDENTIFIER_REQUIRED`.
- Branches count in the limit `MESSAGE_NESTING`.
- The limits `EVALUATION_STEPS` and `TEXT_LENGTH` also apply to the loading.

### Fixed

- If the content gives the total length another quantum than the header, encoding could write a
  length that a reader refuses with `ARITHMETIC_OVERFLOW`. It now fails with `LENGTH_INCONSISTENT`.
  Version 0.3.0 has this fault.

## [0.3.0] - 2026-12-29

This version encodes messages, for the descriptions that version 0.2.0 decodes. It is
the first one on Maven Central.

### Added

- `WsgdCodec.encode` and `EncodeResult`: write a message from a map. The map must give
  the identifier of the message. A missing value is written as its no-statement value,
  or as 0. Nothing is cut or guessed: a value that a reader would not get back is
  refused.
- The total length of a message is computed when encoding, or checked when several
  fields give it. The diagnostic `LENGTH_MAY_BE_REQUIRED` announces it at load.
- Error code `NO_MATCHING_CASE`.
- Publication on Maven Central, with sources, Javadoc and signatures.
- The Javadoc gives the types of the values and the form of the keys.
- Encoding example in the README, run as a test.
- Fuzzing of encoding and of round trips, with guard bytes around each message.

### Changed

- `toString()` of an exception also gives the code, the key, the offset and the place,
  with names escaped. `getMessage()` stays the same.
- `toString()` of a `DecodeResult` gives the number of values, no longer the values
  themselves: they could reach a log by accident. Use `values()` to show them.
- `SourceLocation.toString()` gives `file:line:column`, with the name of the file
  escaped.
- A minor version may add components to the records: applications do not call their
  constructors.

### Fixed

- The negative zero of a `float32` or `float64` keeps its sign when it is decoded.

## [0.2.0] - 2026-12-28

This version decodes messages of a fixed structure. It does not encode.

### Changed

- **Breaking:** the public types move from `io.github.fsoaidev.wsgdcodec` to four
  packages. Applications written for version 0.1.0 must change their imports:

  | New package, below `io.github.fsoaidev.wsgdcodec` | Types |
  |---|---|
  | `api` | `WsgdCodec`, `ProtocolInfo`, `ErrorCode`, `WsgdException`, `DescriptionException`, `DecodeException`, `EncodeException` |
  | `api.diagnostic` | `Diagnostic`, `Diagnostics`, `DiagnosticCode`, `DiagnosticLevel`, `SourceLocation` |
  | `api.option` | `CodecOptions`, `Limit` |
  | `spi` | `DescriptionSource` |

- **Breaking:** `DescriptionSource.ofDirectory` becomes `DescriptionSources.ofDirectory`,
  in the package `api`.

### Added

- Check of the SysML model in continuous integration.
- The bill of materials is attached to each release on GitHub.
- `decode` reads a message into a map: basic types, enums, bitfields, structures,
  arrays of fixed size and aliases, with byte orders and no-statement values.
- Main type chosen by a field of the header, and end of the message given by the
  total length: a sum of header fields and numbers.
- Quantum, offset and ranges, when they are plain numbers.
- Fuzzing of decoding, with guard bytes around each message.
- Decoding example in the README, run as a test.
- A `WARNING` at load for each construct that this version does not handle yet.
  Decoding fails if it reaches one.

## [0.1.0] - 2026-12-27

This version loads and checks descriptions. It neither decodes nor encodes.

### Added

- `WsgdCodec.load`: reads a protocol file and the files it includes, checks them
  and gives a codec that threads can share. Faults are located, and ignored or
  unsupported constructs are reported.
- `DescriptionSource.ofDirectory`: reads files inside one folder only.
- Fuzzing of the loading.
- Example in the README, run as a test.
- Check of the licences of the dependencies in each build.
- Procedure for defects, with a form for tickets.
- Grammars of the protocol file and of the format file. Every construct of the
  matrix is parsed, and the first syntax error is located.
- Public types: options, limits, diagnostics, codes, exceptions, locations,
  protocol names and description sources. The public package is now exported.
- Component `failure` in the architecture: internal failures become public
  exceptions at the entry points only.

### Removed

- macOS from the supported systems. The library is built and tested on Linux and
  Windows.

## [0.0.2] - 2026-12-26

### Added

- Maven build for JDK 25, with checks on coverage, comments, structure, likely
  faults and licence headers.
- Property tests with replayable seeds.
- Checks before a release: mutation score, bill of materials, known
  vulnerabilities and fuzzing.
- Continuous integration on Linux, Windows and macOS.
- Component `model` in the architecture.

There is no usable code yet.

## [0.0.1] - 2026-12-26

### Added

- Requirements, architecture, decision records, threat model and public API.

[0.5.0]: https://github.com/fsoaidev/wsgd-codec/compare/0.4.0...0.5.0
[0.4.0]: https://github.com/fsoaidev/wsgd-codec/compare/0.3.0...0.4.0
[0.3.0]: https://github.com/fsoaidev/wsgd-codec/compare/0.2.0...0.3.0
[0.2.0]: https://github.com/fsoaidev/wsgd-codec/compare/0.1.0...0.2.0
[0.1.0]: https://github.com/fsoaidev/wsgd-codec/compare/0.0.2...0.1.0
[0.0.2]: https://github.com/fsoaidev/wsgd-codec/compare/0.0.1...0.0.2
[0.0.1]: https://github.com/fsoaidev/wsgd-codec/releases/tag/0.0.1
