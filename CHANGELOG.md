# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Versions follow
[Semantic Versioning](https://semver.org/). Before 1.0.0, the API may change
from one minor version to the next.

## [Unreleased]

### Added

- `WsgdCodec.encode` and `EncodeResult`: write a message from a map, for the
  descriptions that decoding handles.
- The total length of a message is computed when encoding, or checked when several
  fields give it. The diagnostic `LENGTH_MAY_BE_REQUIRED` announces it at load.
- Error code `NO_MATCHING_CASE`.
- The Javadoc gives the types of the values and the form of the keys.

### Changed

- `toString()` of an exception also gives the code, the key, the offset and the place,
  with names escaped. `getMessage()` stays the same.
- `SourceLocation.toString()` gives `file:line:column`, with the name of the file
  escaped.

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

[Unreleased]: https://github.com/fsoaidev/wsgd-codec/compare/0.2.0...HEAD
[0.2.0]: https://github.com/fsoaidev/wsgd-codec/compare/0.1.0...0.2.0
[0.1.0]: https://github.com/fsoaidev/wsgd-codec/compare/0.0.2...0.1.0
[0.0.2]: https://github.com/fsoaidev/wsgd-codec/compare/0.0.1...0.0.2
[0.0.1]: https://github.com/fsoaidev/wsgd-codec/releases/tag/0.0.1
