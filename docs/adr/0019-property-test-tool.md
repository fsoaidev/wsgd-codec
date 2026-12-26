---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Write property tests with JUnit and seeded generators

## Context and Problem Statement

[ADR 0009](0009-reinforced-testing.md) requires property tests. Which tool
should run them?

## Decision Drivers

- Part of the code is written with AI assistants
- Failures must be replayable
- Long-term maintenance

## Considered Options

- JUnit and generators written in the project
- jqwik 1.10 or later
- jqwik 1.9.3

## Decision Outcome

Chosen option: "JUnit and generators written in the project", because the
project respects the wish of the jqwik authors. What the tests need most,
generating valid descriptions with matching messages, must be written in any
case.

### Consequences

- Good: generators can also give the first inputs for fuzzing
- Bad: reduction is limited to shorter messages and fewer fields

### Confirmation

Verified by the tests of QR-MNT-003.

## Pros and Cons of the Options

### JUnit and generators written in the project

- Good: no extra dependency
- Good: full control of the seed
- Good: generators suited to descriptions and messages
- Bad: reducing a failing case to a small one must be written

### jqwik 1.10 or later

- Good: complete tool, with reduction of failing cases
- Bad: its authors exclude use by AI coding agents; maintenance mode

### jqwik 1.9.3

- Good: complete tool
- Bad: frozen version, and against the wish of its authors

## More Information

Sources, consulted on 2026-12-26: <https://jqwik.net/release-notes.html> and
<https://github.com/jqwik-team/jqwik>.

The fuzzing tool is chosen in version 0.0.2, after a check with JDK 25.
