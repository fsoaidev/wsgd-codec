# Public Java API

Status: accepted. Version: 0.5.0.

Signatures and contracts only. The Javadoc of the code carries these contracts
from version 0.1.0.

This page describes the whole API. A method is published only in the version
that makes it work:

| Version | Added |
|---|---|
| 0.1.0 | `WsgdCodec` with `load`, `protocol`, `loadDiagnostics` and `options`; `DescriptionSource`; `ProtocolInfo`; options, limits, diagnostics, codes and exceptions |
| 0.2.0 | `decode`, `DecodeResult`, `MessageDirection`. The types move to four packages, and `DescriptionSource.ofDirectory` becomes `DescriptionSources.ofDirectory` |
| 0.3.0 | `encode`, `EncodeResult` |
| 0.4.0 | No method. The reserved key `@id` names the message, in both directions. Diagnostic codes `IGNORED_SPECIFICATION`, `DISCOURAGED_NAME`, `UNTERMINATED_TEXT` and `LOOP_SIZE_EXCEEDED`. The default charset of the descriptions becomes ISO-8859-1, and a `char` is a `Long` |
| 0.5.0 | No method. When encoding, the map may leave the lengths out. Diagnostic codes `INVALID_SIZE` and `TRANSFORMATION_NOT_INVERTIBLE`. `NOT_ENCODABLE` also covers a value that several raw values can give through `tei` or `tef` |

Limits and options are complete from 0.1.0. Codes can be added. Those that concern messages
have no effect before the version that uses them.

## 1. Overview

| Item | Value |
|---|---|
| Module | `io.github.fsoaidev.wsgdcodec` |
| Exported packages | `api`, `api.diagnostic`, `api.option` and `spi`, below the name of the module |
| Maven coordinates | `io.github.fsoaidev:wsgd-codec` |
| Java version | 25 |

The packages follow [ADR 0026](../adr/0026-public-packages.md):

| Package | Types |
|---|---|
| `io.github.fsoaidev.wsgdcodec.api` | `WsgdCodec`, `DescriptionSources`, `DecodeResult`, `EncodeResult`, `MessageDirection`, `ProtocolInfo`, `ErrorCode`, `WsgdException`, `DescriptionException`, `DecodeException`, `EncodeException` |
| `io.github.fsoaidev.wsgdcodec.api.diagnostic` | `Diagnostic`, `Diagnostics`, `DiagnosticCode`, `DiagnosticLevel`, `SourceLocation` |
| `io.github.fsoaidev.wsgdcodec.api.option` | `CodecOptions`, `Limit` |
| `io.github.fsoaidev.wsgdcodec.spi` | `DescriptionSource`, which applications may implement |

Reading a value takes three statements:

```java
// example
WsgdCodec codec = WsgdCodec.load(Path.of("weather.wsgd"));
DecodeResult result = codec.decode(buffer);
Long humidity = (Long) result.values().get("humidity");
```

Encoding uses the same object:

```java
// example
Map<String, Object> values = new LinkedHashMap<>();
values.put("@id", "report");
values.put("samples[0].level", 12L);
values.put("samples[1].level", null);
EncodeResult written = codec.encode(values, buffer);
```

The key `@id` chooses the message, and also fills its field in the header. The
third entry writes the no-statement value of `level`, or raw 0 if it has none.
Lengths are left out: the library computes them.

## 2. Rules that apply to the whole API

- **`null` arguments** give a `NullPointerException`, unless stated otherwise.
- **Failures** give a `WsgdException`. No other exception reports a problem in a
  description, a buffer or a map.
- **Threads.** Every type is immutable and can be shared, except the buffers,
  the maps and the arrays, which belong to the caller. The caller must not
  change them during a call.
- **Buffers.** Heap, direct and read-only buffers are accepted, except a
  read-only buffer for encoding. The byte order set on the buffer is ignored and
  left unchanged: the description decides.
- **Evolution.** A minor version may add enum constants. A `switch` on them needs
  a `default` branch. It may also add components to a record: applications do not
  call the constructors, which the library uses, and do not use record patterns.
- **Texts.** `toString()` of an exception gives the message, the code, the key, the
  offset and the place, with names escaped. That of a `SourceLocation` escapes the
  name of the file too. These texts may change between versions.

## 3. Entry point

```java
/** A loaded description with its options. Decodes and encodes messages. */
public final class WsgdCodec {

    /** Loads with default options. Includes are confined to the folder of the file. */
    public static WsgdCodec load(Path protocolFile);

    /** Loads with the given options. Includes are confined to the folder of the file. */
    public static WsgdCodec load(Path protocolFile, CodecOptions options);

    /** Loads from any source, for example class path resources. */
    public static WsgdCodec load(DescriptionSource source, String protocolFile, CodecOptions options);

    /** Decodes one message from the current position. */
    public DecodeResult decode(ByteBuffer buffer);

    /** Same, for a message sent in the given direction. */
    public DecodeResult decode(ByteBuffer buffer, MessageDirection direction);

    /** Encodes one message at the current position. */
    public EncodeResult encode(Map<String, ?> values, ByteBuffer buffer);

    /** Same, for a message sent in the given direction. */
    public EncodeResult encode(Map<String, ?> values, ByteBuffer buffer, MessageDirection direction);

    /** Names stated by the description. */
    public ProtocolInfo protocol();

    /** Diagnostics emitted while loading. */
    public Diagnostics loadDiagnostics();

    /** Options used by this codec. */
    public CodecOptions options();
}
```

### 3.1 `load`

| Point | Contract |
|---|---|
| Result | A codec that is ready to use. The files are no longer read afterwards |
| Links | A file reached through a link must also be in the folder of the protocol file, which itself follows this rule |
| Failure | `DescriptionException`, also when a file cannot be read; the cause is then the `IOException` |
| Requirements | FR-DSC-001 to FR-DSC-010, QR-PER-002, QR-SEC-004 |

### 3.2 `decode`

| Point | Contract |
|---|---|
| Before | The position is at the first byte of a message. The limit is at or after its end |
| End of the message | The total length, if the description states it: an expression on the fields of the header, or a sum only before version 0.5.0. An impossible length, or one that goes past the limit, gives `INVALID_MESSAGE_LENGTH`. Otherwise the limit: to read several messages in a row, set the limit after each one |
| After success | The position is at the end of the message. Bytes that the content leaves there give the diagnostic `REMAINING_BYTES` |
| After failure | The position is the initial one |
| Key of a failure | The header is read alone first, to choose the main type. A failure found there, or in the total length, gives the key from the header type: `kind`, even if the map would hold `header.kind`. The map always gives full keys |
| Message identifier | If a single field of the header chooses the content, the map gives its value under `@id`, first, and under its own key too. It is the same identifier, even if the header changes the byte order after it. No `@id` if the main type is not a switch, or if its choice is constant or uses several fields |
| Never changed | Content, limit, mark and byte order of the buffer |
| Direction | Needed only if the description has one main type per direction. Without it, the code is `DIRECTION_REQUIRED`. Ignored in other cases |
| Failure | `DecodeException` |
| Requirements | FR-DEC-001 to FR-DEC-028, FR-MAP-001 to FR-MAP-009 |

### 3.3 `encode`

| Point | Contract |
|---|---|
| Before | The position is where the message must start |
| After success | The position is just after the message |
| After failure | The position is the initial one. Bytes between it and the limit may have changed |
| Map | Read only, never changed. May hold `null` values. A key that is `null`, or that is not a `String`, gives the code `INVALID_KEY` |
| Message identifier | If a single field of the header chooses the content, the map must give its value under `@id`. Missing or `null`: `IDENTIFIER_REQUIRED`. No case for it: `NO_MATCHING_CASE`. This is the only place to give it: the library writes it in its field. A decoded map also holds the key of this field, and is accepted as it is; another identifier there gives `IDENTIFIER_REQUIRED`. If several fields choose the content, or if the case does not hold the identifier on the same bits as the header: `UNSUPPORTED_CONSTRUCT`. A switch whose choice is constant cannot be encoded: `IDENTIFIER_REQUIRED`. If the main type is not a switch, `@id` gives `UNUSED_KEY` |
| Lengths | The total length, and from version 0.5.0 the sizes of arrays, texts, raw data and loops, are computed: the map may leave them out. A wrong value is replaced, with `LENGTH_REPLACED`. If several values suit, or if a condition uses the length before the content that it measures, the map must give it: otherwise `LENGTH_REQUIRED`. If one expression uses several lengths, the map must give all but one. If no value suits: `LENGTH_INCONSISTENT`. The rules are in [ADR 0033](../adr/0033-sizes-from-the-content.md) |
| Arrays | The highest index gives the number of elements of an array whose size is computed or open, for each dimension |
| Texts | A size of the map larger than the text is kept, and zeros complete it. Without a size, it is that of the text |
| Read-only buffer | `ReadOnlyBufferException` |
| Failure | `EncodeException` |
| Requirements | FR-ENC-001 to FR-ENC-025 |

If the buffer is too small, the code is `BUFFER_TOO_SMALL`: call again with a
larger buffer.

## 4. Results

```java
/** Result of decoding. */
public record DecodeResult(SequencedMap<String, Object> values, Diagnostics diagnostics) {}

/** Result of encoding. */
public record EncodeResult(int writtenBytes, Diagnostics diagnostics) {}

/** Names stated by the protocol file. A name that is not stated is an empty string. */
public record ProtocolInfo(String name, String shortName, String abbreviation) {}
```

`values` cannot be modified, and lists its keys in message order. To change a
decoded message, copy it first: `new LinkedHashMap<>(result.values())`.

Keys that start with `@` are reserved for the library: today, `@id` only
([ADR 0032](../adr/0032-reserved-identifier-key.md)). The other keys follow [ADR 0015](../adr/0015-keys-of-unnamed-and-repeated-fields.md), and
Java types follow [ADR 0012](../adr/0012-java-types.md). To tell the two cases
without a value apart:

| Test | Meaning |
|---|---|
| `containsKey(k)` is false | The field is not in the message |
| `containsKey(k)` is true and `get(k)` is `null` | The field is in the message, with its no-statement value |

## 5. Options

```java
/** Immutable options. Each method returns a changed copy. */
public final class CodecOptions {

    /** ISO-8859-1 strings and descriptions, default limits, no environment name allowed. */
    public static CodecOptions defaults();

    /** Charset of the strings in messages. */
    public CodecOptions withStringCharset(Charset charset);

    /** Charset of the description files. */
    public CodecOptions withDescriptionCharset(Charset charset);

    /** Sets one limit. The value must be positive, or an IllegalArgumentException is thrown. */
    public CodecOptions withLimit(Limit limit, long value);

    /** Replaces the names that getenv may read. */
    public CodecOptions withAllowedEnvironmentNames(Set<String> names);

    public Charset stringCharset();

    public Charset descriptionCharset();

    public long limit(Limit limit);

    public Set<String> allowedEnvironmentNames();
}

/** Limits on work and memory. */
public enum Limit {
    DESCRIPTION_FILE_SIZE,
    INCLUDED_FILES,
    TEXT_NESTING,
    MESSAGE_NESTING,
    LOOP_ITERATIONS,
    EVALUATION_STEPS,
    MAP_ENTRIES,
    TEXT_LENGTH,
    INTERNAL_FRAME_SIZE,
    KEPT_DIAGNOSTICS;

    /** Value used when the option is not set. */
    public long defaultValue();
}

/** Side that sent the message, named after the keywords of the description. */
public enum MessageDirection {
    /** Uses MSG_FROM_MAIN_TYPE. */
    FROM,
    /** Uses MSG_TO_MAIN_TYPE. */
    TO
}
```

Default values are in the
[quality requirements](../requirements/quality-requirements.md), section 11.
Requirements: FR-CFG-001 to FR-CFG-005, FR-DEC-005, QR-SEC-002.

## 6. Description source

```java
/** Gives access to description files. In the package spi. */
@FunctionalInterface
public interface DescriptionSource {

    /** Opens a file by the name written in the description. The library closes the stream. */
    InputStream open(String name) throws IOException;
}

/** Gives the sources that the library provides. In the package api. */
public final class DescriptionSources {

    /** Reads files below a folder, and refuses any name that leads out of it. */
    public static DescriptionSource ofDirectory(Path root);
}
```

- `ofDirectory` gives an `AccessDeniedException` for a name that leads out of the
  folder. With this source, `load` reports the code `INCLUDE_REFUSED`.
- With any other source, an `IOException` or a `null` stream gives the code
  `SOURCE_UNREADABLE`. Its unchecked exceptions reach the caller unchanged.
- The library stops reading at the limit `DESCRIPTION_FILE_SIZE`.
- The name written in an `include` is a path from the folder of the file that holds
  it (AMB-18). The source receives a path from the root: `sub/b.fdesc` when
  `sub/a.fdesc` includes `b.fdesc`. An absolute name is given as it is written.
- A custom source is code of the application. It must check names itself, since
  they come from the description.

Requirements: FR-DSC-001, FR-DSC-007, QR-SEC-003, QR-SEC-004.

## 7. Diagnostics

```java
/** Diagnostics of one operation. */
public record Diagnostics(List<Diagnostic> kept, long infoCount, long warningCount) {

    /** True if at least one warning was emitted, kept or not. */
    public boolean hasWarnings();
}

/** One remark that did not stop the operation. */
public record Diagnostic(
        DiagnosticCode code,
        String text,
        Optional<SourceLocation> location,
        Optional<String> key,
        OptionalLong bitOffset) {

    /** Same as code().level(). */
    public DiagnosticLevel level();
}

/** Level of a diagnostic. */
public enum DiagnosticLevel { INFO, WARNING }

/** Place in a description. Line and column start at 1. */
public record SourceLocation(String file, int line, int column) {}
```

`kept` is in the order of emission, and holds at most `KEPT_DIAGNOSTICS`
elements. The two counts include those that were not kept. `bitOffset` counts
from the first bit of the message. Texts are in English, may change between
versions, and never hold message content.

Control characters are escaped in texts, and names are cut at 200 characters. Keys
and file names given by `key()` and `location()` are exact instead: escape them
before writing them to a log. `Diagnostic.toString()` leaves them out.

| `DiagnosticCode` | Level | Meaning | Source |
|---|---|---|---|
| `IGNORED_CONSTRUCT` | `INFO` | A construct has no effect in the library | FR-DSC-005, FR-DSC-008 |
| `DISCARDED_BITS` | `INFO` | Bits that are not 0 were skipped; encoding would write 0 | FR-DEC-023 |
| `REPORTED_BY_DESCRIPTION` | `WARNING` | An `error` or `fatal` command was reached | FR-DSC-005 |
| `UNSUPPORTED_CONSTRUCT` | `WARNING` | A construct will stop any operation that reaches it | FR-DSC-006 |
| `LENGTH_MAY_BE_REQUIRED` | `WARNING` | A length may have to be given when encoding | FR-ENC-005, FR-ENC-007 |
| `TRANSFORMATION_NOT_INVERTIBLE` | `WARNING` | Several raw values can give the same value: encoding may refuse it | FR-ENC-008 |
| `BYTE_ORDER_NOT_STATED` | `WARNING` | A field of several bytes can be read before any byte order is stated: little endian is assumed | AMB-10 |
| `IGNORED_SPECIFICATION` | `WARNING` | A part of the description has no effect here: a specification that means nothing for its type, an `ns` that the field never holds, or the cases that follow `default` | AMB-07, AMB-56, AMB-59 |
| `DISCOURAGED_NAME` | `WARNING` | The documentation of WSGD forbids this name, or this repetition of a name, in an enum too | AMB-25, AMB-48, AMB-58 |
| `MACHINE_DEPENDENT` | `WARNING` | The result depends on the machine | FR-CFG-004 |
| `MALFORMED_TEXT` | `WARNING` | A description file, or a text of a message, does not match its charset | FR-CFG-005, AMB-05 |
| `UNTERMINATED_TEXT` | `WARNING` | The message ends before the end mark of a text | AMB-05 |
| `VALUE_OUT_OF_RANGE` | `WARNING` | A decoded value is outside its ranges | FR-DEC-009 |
| `UNKNOWN_ENUM_VALUE` | `WARNING` | A number is not a member of its enum | FR-DEC-010, FR-ENC-011 |
| `UNUSUAL_BOOLEAN` | `WARNING` | A boolean is neither 0 nor 1 | AMB-03 |
| `NO_MATCHING_CASE` | `WARNING` | No case of a switch matches, and there is no default | AMB-15 |
| `REMAINING_BYTES` | `WARNING` | Bytes remain at the end of the message, after its content | FR-DEC-021 |
| `LOOP_SIZE_EXCEEDED` | `WARNING` | The last iteration of a loop went past the size of this loop, or this size is negative: the loop is skipped | FR-DEC-014, AMB-50 |
| `INVALID_SIZE` | `WARNING` | A size is negative or is not an integer: the field is skipped | FR-DEC-028 |
| `HEADER_LENGTH_MISMATCH` | `WARNING` | The header does not have the stated length | FR-DEC-024 |
| `LENGTH_REPLACED` | `WARNING` | A length in the map was wrong and was computed | FR-ENC-004 |
| `UNUSED_KEY` | `WARNING` | A key matches no field of the message | FR-ENC-012 |
| `INVALID_DEFAULT` | `WARNING` | The 0 written for a missing value breaks a rule | FR-ENC-021 |

`DiagnosticCode` is an enum with a method `DiagnosticLevel level()`.

## 8. Errors

```java
/** Failure of an operation. Created by the library only. */
public abstract sealed class WsgdException extends RuntimeException
        permits DescriptionException, DecodeException, EncodeException {

    public ErrorCode code();

    /** The limit that was exceeded, if the code is LIMIT_EXCEEDED. */
    public Optional<Limit> limit();

    public Optional<SourceLocation> location();

    public Optional<String> key();

    public OptionalLong bitOffset();

    /** Diagnostics emitted before the failure. */
    public Diagnostics diagnostics();
}

/** A description cannot be loaded. */
public final class DescriptionException extends WsgdException {}

/** A message cannot be decoded. */
public final class DecodeException extends WsgdException {}

/** A map cannot be encoded. */
public final class EncodeException extends WsgdException {}
```

Column "By" tells which operations use the code: L (load), D (decode),
E (encode).

| `ErrorCode` | By | Meaning | Source |
|---|---|---|---|
| `SOURCE_UNREADABLE` | L | A file is missing or cannot be read | FR-DSC-001 |
| `SYNTAX_ERROR` | L | The text breaks the grammar | FR-DSC-003 |
| `UNDEFINED_NAME` | L | A name is used but not defined | FR-DSC-004 |
| `DUPLICATE_NAME` | L | A type, constant or function is defined twice | FR-DSC-004 |
| `INVALID_DEFINITION` | L | A definition breaks a rule, such as a zero quantum, or a mandatory keyword is missing | FR-DSC-004 |
| `INVALID_NO_STATEMENT` | L | `ns` is not allowed on the type, or does not fit it | FR-DSC-010 |
| `INCLUDE_CYCLE` | L | A file includes itself | FR-DSC-007 |
| `INCLUDE_REFUSED` | L | An include leads out of the root folder | QR-SEC-004 |
| `LIMIT_EXCEEDED` | L, D, E | A limit was reached; see `limit()` | QR-SEC-002 |
| `UNSUPPORTED_CONSTRUCT` | D, E | A construct that is excluded, or not handled yet, was reached | FR-DSC-006 |
| `UNSUPPORTED_BYTE_ORDER` | L, D, E | Little endian on several bytes, whose number is not whole | AMB-04 |
| `DIRECTION_REQUIRED` | D, E | The description needs a direction | FR-DEC-005 |
| `ENVIRONMENT_REFUSED` | D, E | `getenv` asked for a name that is not allowed | FR-CFG-003 |
| `EVALUATION_FAILED` | L, D, E | An expression has no result, such as a division by zero, or a variable cannot hold it | FR-DEC-026, FR-DEC-027 |
| `ARITHMETIC_OVERFLOW` | L, D, E | An integer result exceeds 64 bits | QR-SEC-005 |
| `INVALID_FORMAT` | L, D, E | A printf conversion is not supported | QR-SEC-009 |
| `POSITION_OUT_OF_MESSAGE` | D, E | A command moves out of the message | FR-DEC-017 |
| `EMPTY_ARRAY` | D, E | `[+]` has no element | FR-DEC-012 |
| `TRUNCATED_MESSAGE` | D | The message ends inside a field | FR-DEC-020 |
| `INVALID_MESSAGE_LENGTH` | D | The total length is impossible, or goes past the limit | FR-DEC-006 |
| `INVALID_KEY` | E | A key is `null`, or is not a `String` | FR-ENC-011 |
| `WRONG_VALUE_TYPE` | E | The Java type does not suit the field | FR-ENC-011 |
| `UNKNOWN_ENUM_MEMBER` | E | The name is not a member of the enum | FR-ENC-011 |
| `VALUE_DOES_NOT_FIT` | E | The field cannot hold the value, or a reader would get another one | FR-ENC-009 |
| `VALUE_OUT_OF_RANGE` | E | The value, once rounded for the field, is outside its ranges | FR-ENC-010 |
| `IDENTIFIER_REQUIRED` | E | The key `@id` is missing or `null`, or the message would not carry its value | FR-ENC-022 |
| `NO_MATCHING_CASE` | E | No case of the main type suits `@id`, and there is no default | FR-ENC-022 |
| `LENGTH_REQUIRED` | E | Several lengths are possible, or none can be deduced, and the map gives none | FR-ENC-006, FR-ENC-007 |
| `LENGTH_INCONSISTENT` | E | The length does not match the content, or no length matches it | FR-ENC-006, FR-ENC-007 |
| `BRANCH_CHANGED_BY_LENGTH` | E | A computed length changes a condition already used | FR-ENC-014 |
| `CONFLICTING_WRITE` | E | Two values are written to the same bits | FR-ENC-017 |
| `NOT_ENCODABLE` | E | A decoder, internal frame or reading function was reached, or several raw values give the value of a field with `tei` or `tef` | FR-ENC-008, FR-ENC-018 |
| `BUFFER_TOO_SMALL` | E | The message does not fit in the buffer | FR-ENC-019 |

`ErrorCode` is an enum. The serialized form of the exceptions is not part of the
API, and leaves out the diagnostics.

## 9. Link with the model

| Model element | Java |
|---|---|
| `LoadPort`, `LoadResult`, `Description` | `WsgdCodec.load`, and the `WsgdCodec` object itself |
| `DecodePort`, `DecodeResult` | `WsgdCodec.decode`, `DecodeResult` |
| `EncodePort`, `EncodeResult` | `WsgdCodec.encode`, `EncodeResult` |
| `SourcePort` | `DescriptionSource` |
| `EnvironmentPort` | `CodecOptions.withAllowedEnvironmentNames` |
| `CodecOptions`, `LimitSet` | `CodecOptions`, `Limit` |
| `Direction::fromSide`, `Direction::toSide` | `MessageDirection.FROM`, `MessageDirection.TO` |
| `Diagnostic`, `CodecError` | `Diagnostic`, `WsgdException` |
