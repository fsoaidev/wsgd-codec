---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Accept constructs that have no purpose in the library

## Context and Problem Statement

Descriptions written for Wireshark contain display commands and other constructs
that mean nothing to a library. What should happen when one is met?

## Decision Drivers

- Existing descriptions must load
- The library never crashes on a known keyword
- Nothing wrong should go unnoticed

## Considered Options

- Accept, ignore, and report with a level
- Refuse the description
- Ignore silently

## Decision Outcome

Chosen option: "Accept, ignore, and report with a level", because it keeps files
usable and still tells the truth. `INFO` marks what cannot change the result,
`WARNING` what may. When a value cannot be known, such as Wireshark packet data,
the operation fails only if it needs that value. `hide` has no effect: the field
is decoded and encoded.

### Consequences

- Good: the construct matrix gives the behaviour of each construct
- Bad: a description may load and still fail on some messages

### Confirmation

Verified by the tests of FR-DSC-002, FR-DSC-005, FR-DSC-006, FR-DSC-008.

## Pros and Cons of the Options

### Accept, ignore, and report with a level

- Good: existing files work
- Good: the effect of each ignored construct is visible
- Bad: callers should read the diagnostics

### Refuse the description

- Good: no doubt about the result
- Bad: most existing files would be refused

### Ignore silently

- Good: quiet
- Bad: a distorted result would go unnoticed

## More Information

Project owner decisions: D5, D6, D11.
