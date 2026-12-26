---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Share descriptions, never the state of an operation

## Context and Problem Statement

Servers decode many messages at the same time with one description. Which
objects can threads share?

## Decision Drivers

- Safe by construction
- No lock

## Considered Options

- Immutable description and codec, new state for each call
- State kept in the codec, one codec per thread
- Thread-local state

## Decision Outcome

Chosen option: "Immutable description and codec, new state for each call",
because what never changes needs no protection. The buffer and the map belong to
the caller, who must not change them during a call.

### Consequences

- Good: one description serves a whole application

### Confirmation

Verified by the tests of QR-REL-002, QR-REL-003.

## Pros and Cons of the Options

### Immutable description and codec, new state for each call

- Good: no lock, no hidden state
- Good: suits virtual threads
- Bad: one small allocation per call

### State kept in the codec, one codec per thread

- Good: fewer allocations
- Bad: easy to misuse; errors are hard to reproduce

### Thread-local state

- Good: hidden from callers
- Bad: memory kept by each thread, costly with virtual threads
