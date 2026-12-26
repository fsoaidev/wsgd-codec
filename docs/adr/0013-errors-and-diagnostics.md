---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Throw unchecked exceptions, return diagnostics

## Context and Problem Statement

An operation may fail, or succeed with remarks. How should callers receive each?

## Decision Drivers

- Failures must not be ignored by accident
- Diagnostics must not depend on a logging library
- Programs need stable codes

## Considered Options

- Unchecked exceptions for failures, diagnostics in the result
- Checked exceptions
- A sealed result type, success or failure

## Decision Outcome

Chosen option: "Unchecked exceptions for failures, diagnostics in the result",
because it is what Java developers expect. A sealed family `WsgdException` has
three members: `DescriptionException`, `DecodeException` and `EncodeException`.
Each gives a code, a text and, when known, a location, a key, an offset, and the
diagnostics emitted before the failure.

### Consequences

- Good: codes can be tested and documented
- Good: no logging dependency
- Bad: misuse of the API, such as a `null` argument, gives the standard Java
  exceptions, as documented

### Confirmation

Verified by the tests of FR-DIA-001 to FR-DIA-004, QR-REL-001, QR-SEC-006.

## Pros and Cons of the Options

### Unchecked exceptions for failures, diagnostics in the result

- Good: usual in current Java libraries
- Good: a failure cannot be mistaken for a result
- Bad: the compiler does not force callers to handle failures

### Checked exceptions

- Good: handling is forced
- Bad: awkward in lambdas and streams

### A sealed result type, success or failure

- Good: explicit, no exception
- Bad: unusual for Java callers; every call needs a test
