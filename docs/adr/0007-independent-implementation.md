---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Work from the public WSGD documentation alone

## Context and Problem Statement

WSGD is under GPL v2 or later, and this project under Apache 2.0. How can the
library support the format without licence risk?

## Decision Drivers

- Keep Apache 2.0
- Be able to show independence

## Considered Options

- Public documentation only, no code and no example reused
- Study the source code
- Publish under GPL

## Decision Outcome

Chosen option: "Public documentation only, no code and no example reused",
because it keeps the licence safe. Gaps are filled by documented interpretations
and by comparing results with WSGD running in Wireshark.

### Consequences

- Good: clear provenance
- Bad: behaviour may differ on points that the documentation leaves open. Where it was
  observed, [ADR 0031](0031-observed-behaviour.md) tells what the library does

### Confirmation

Verified by the tests of QR-LEG-001, QR-COM-001.

## Pros and Cons of the Options

### Public documentation only, no code and no example reused

- Good: clean origin of all material
- Bad: the documentation has gaps

### Study the source code

- Good: exact behaviour
- Bad: risk of a derived work under GPL

### Publish under GPL

- Good: reuse allowed
- Bad: unusable in many applications

## More Information

Project owner decision: D12.

See [language ambiguities](../requirements/language-ambiguities.md).
