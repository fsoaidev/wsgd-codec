---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Interpret descriptions at run time

## Context and Problem Statement

After loading, the library must run a description on many messages. Should it
walk a model in memory, or generate code?

## Decision Drivers

- Descriptions are untrusted
- Limits must apply to every step
- Descriptions can be loaded at any time

## Considered Options

- Interpret an immutable model
- Generate Java source at build time
- Generate bytecode at run time

## Decision Outcome

Chosen option: "Interpret an immutable model", because safety and simplicity
matter more than speed here. The model can be prepared at load, with names
resolved and constants computed, which removes most of the cost. Constants are computed
just after the loading, in a step of their own: see [ADR 0029](0029-constants-at-load.md).

### Consequences

- Good: one engine to test for both directions
- Bad: a faster engine would be a later project; the public API does not depend
  on this choice

### Confirmation

Verified by the tests of QR-PER-001, QR-PER-002, QR-SEC-002.

## Pros and Cons of the Options

### Interpret an immutable model

- Good: no code comes from untrusted text
- Good: limits and locations are available at each step
- Good: works without a compiler
- Bad: slower than compiled code

### Generate Java source at build time

- Good: fastest
- Bad: a build step for each description; no loading at run time

### Generate bytecode at run time

- Good: fast, and loads at run time
- Bad: hard to test and to debug; runs code derived from untrusted text
