---
status: accepted
date: 2026-12-27
decision-makers: fsoaidev
---

# Convert internal failures at the API boundary

## Context and Problem Statement

[ADR 0013](0013-errors-and-diagnostics.md) gives callers three exceptions, which
the library alone creates. Their constructors are not public, so the internal
packages cannot call them. A package such as `bits` does not know either whether
it is decoding or encoding. How does a failure travel from the place where it is
found to the caller?

## Decision Drivers

- No internal type reaches the application
- Nothing is lost: code, limit, location, key, offset, cause, diagnostics
- A fault of the library is never disguised as a fault of the input

## Considered Options

- One internal exception, converted by the entry points
- Internal packages throw the public exceptions
- Internal methods return a result, success or failure

## Decision Outcome

Chosen option: "One internal exception, converted by the entry points", because
only the entry point knows the operation, and so which public exception to
create. The rules are given below.

### Consequences

- Good: one place per operation creates public exceptions
- Good: one place escapes the names shown in texts
- Bad: the package `api` uses two more internal packages, `failure` and
  `diagnostics`

### Confirmation

Verified by the tests of FR-DIA-003, FR-DIA-004, QR-REL-001, QR-SEC-008.
`ArchitectureTest` checks that no internal package uses the public exceptions, and
that their constructors are not public. The exceptions and `ErrorDetails`, from
which they are made, stay in the same package as `WsgdCodec`: `api`.

## Pros and Cons of the Options

### One internal exception, converted by the entry points

- Good: internal packages do not need to know the operation
- Bad: one more type, and one conversion

### Internal packages throw the public exceptions

- Good: no conversion
- Bad: needs public constructors, or a hidden access between packages
- Bad: `bits` or `limits` would have to be told which operation is running

### Internal methods return a result, success or failure

- Good: explicit
- Bad: every call needs a test, down to the reading of one bit

## More Information

### The package `failure`

`io.github.fsoaidev.wsgdcodec.internal.failure` holds two types:

| Type | Role |
|---|---|
| `CodecFailure` | Final, unchecked. Holds the code, the text and, when known, the limit, the location, the key, the bit offset and the external cause |
| `SafeText` | Builds texts. Escapes control characters and cuts names at 200 characters (QR-SEC-008) |

The package uses only data types of the API: `ErrorCode` from `api`, `Limit` from
`api.option` and `SourceLocation` from `api.diagnostic` (see
[ADR 0026](0026-public-packages.md)). Every internal package may use it, except `model`, which
depends on nothing. `diagnostics` uses `SafeText` too.

Names are escaped in texts only. The values given by `key()` and `location()`
stay exact, so that programs can use them.

### Conversion

Each public operation creates its diagnostic collector, passes it to the internal
packages, and catches `CodecFailure` in one place.

| Data | Rule |
|---|---|
| Exception | `DescriptionException` for `load`, `DecodeException` for `decode`, `EncodeException` for `encode` |
| Code, text, limit, location, key, offset | Copied |
| Diagnostics | Taken from the collector at the time of the failure, with the exact counts |
| Cause | The external cause, such as an `IOException`. Never the `CodecFailure` |
| Stack trace | Copied from the `CodecFailure`, so that the place of the fault stays visible |

Only `CodecFailure` is converted. Any other exception is a fault of the library,
or of a source written by the application. It passes unchanged, so that fuzzing
and users can see it.

### Description sources

The application can call the source given by `DescriptionSources.ofDirectory`
itself. The class behind it, in the package `loader`, therefore has two doors:

| Caller | Name refused | File missing or unreadable |
|---|---|---|
| Application, by `open` | `java.nio.file.AccessDeniedException` | The `IOException` of the JDK |
| Loader, by an internal method | `CodecFailure` with `INCLUDE_REFUSED` | `CodecFailure` with `SOURCE_UNREADABLE` |

With a source written by the application, any `IOException`, or a `null` stream,
gives `SOURCE_UNREADABLE`. This also applies to a source that wraps
`ofDirectory`: the file is still refused, but the code is less precise.
