---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Exclude critical use

## Context and Problem Statement

A decoding error could have serious effects in some systems. Which uses does the
project accept to support?

## Decision Drivers

- Honest statement of what has been verified
- No safety process in this project

## Considered Options

- Exclude critical use and say so
- Qualify the library
- Say nothing

## Decision Outcome

Chosen option: "Exclude critical use and say so", because the library is neither
designed nor qualified for cases where an error could put people in danger.
Integrators carry out their own safety analysis.

### Consequences

- Good: the limit appears in the README and in the Javadoc

### Confirmation

Verified by the tests of QR-SAF-001.

## Pros and Cons of the Options

### Exclude critical use and say so

- Good: clear for integrators
- Bad: some users must look elsewhere

### Qualify the library

- Good: wider use
- Bad: effort out of reach of the project

### Say nothing

- Good: no effort
- Bad: integrators could assume a guarantee that does not exist

## More Information

Project owner decision: D16.
