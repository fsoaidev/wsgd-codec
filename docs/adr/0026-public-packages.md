---
status: accepted
date: 2026-12-28
decision-makers: fsoaidev
---

# Split the public types into api and spi packages

## Context and Problem Statement

Version 0.1.0 has all its public types in one package,
`io.github.fsoaidev.wsgdcodec`, next to the package `internal`. Eighteen types stand
side by side: the entry point, the codes, the options, and an interface that the
application implements. Encoding will add others. How are the public types arranged
before the first publication on Maven Central?

## Decision Drivers

- The name of a package tells whether an application calls a type or implements it
- The exceptions keep constructors that are not public
  ([ADR 0023](0023-internal-failures.md))
- The module exports nothing internal
- Changes that break applications come before Maven Central

## Considered Options

- One public package
- One `api` package for each domain, without `internal`
- `api` with sub-packages, `spi`, and `internal`

## Decision Outcome

Chosen option: "`api` with sub-packages, `spi`, and `internal`", because it separates
the types by use while the exceptions stay with the class that creates them. The
content of each package is given below.

### Consequences

- Good: an application finds the types to call in `api`, and the one to implement in
  `spi`
- Bad: applications written for version 0.1.0 must change their imports
- Bad: four packages to export instead of one
- Neutral: the internal packages still use data types of the API, as before

### Confirmation

`ArchitectureTest` checks the exported packages, the dependencies between them, what
the internal packages use, and the constructors of the exceptions. It also checks
that no public package is empty: a rule on an empty package would check nothing.

## Pros and Cons of the Options

### One public package

- Good: a single import, and package access between all the public types
- Bad: calls, data and extension points are mixed
- Bad: the list grows with each version

### One `api` package for each domain, without `internal`

Example: `decoder.api` next to `decoder`.

- Good: each domain shows its own entry
- Bad: an application calls one class only, `WsgdCodec`: the domains are not entry
  points
- Bad: the exceptions belong to several packages, so their constructors would have to
  be public
- Bad: nothing in the name tells that a package is not exported

### `api` with sub-packages, `spi`, and `internal`

- Good: usual names, known to Java developers
- Good: `internal` stays unchanged
- Bad: `ofDirectory` leaves the interface `DescriptionSource`, since `spi` must not use
  internal code

## More Information

| Package | Types |
|---|---|
| `api` | `WsgdCodec`, `DescriptionSources`, `DecodeResult`, `MessageDirection`, `ProtocolInfo`, `ErrorCode`, `WsgdException` and its three subclasses. `ErrorDetails` is not public |
| `api.diagnostic` | `Diagnostic`, `Diagnostics`, `DiagnosticCode`, `DiagnosticLevel`, `SourceLocation` |
| `api.option` | `CodecOptions`, `Limit` |
| `spi` | `DescriptionSource` |

- **Direction.** `api` may use its sub-packages and `spi`, never the reverse. Only
  `WsgdCodec` and `DescriptionSources` use internal packages.
- **Shared data.** Internal packages may use `api.diagnostic`, `api.option` and `spi`.
  Of `api`, they use only `ErrorCode`, `MessageDirection` and `ProtocolInfo`, which
  depend on nothing. This link in both directions existed with the single package.
- **Factory.** `DescriptionSources` follows the JDK, where `Collectors` gives
  implementations of `Collector`.
- **Root.** The package `io.github.fsoaidev.wsgdcodec` holds no type.
