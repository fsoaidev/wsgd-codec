---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Exchange values through a flat map with path keys

## Context and Problem Statement

Decoding returns values and encoding receives them. Which data structure should
carry them?

## Decision Drivers

- Simple to read, to log and to build by hand
- One key per field
- Same form in both directions

## Considered Options

- Flat map, keys such as `header.size` and `items[0].id`
- Nested maps and lists
- Generated Java classes

## Decision Outcome

Chosen option: "Flat map, keys such as `header.size` and `items[0].id`", because
callers read any value with a single key. Names in descriptions hold only
letters, digits and underscores, so dots and brackets cannot collide with them.

### Consequences

- Good: a decoded map can be changed and encoded again
- Bad: the number of elements is the highest index plus one

### Confirmation

Verified by the tests of FR-MAP-001, FR-MAP-002, FR-ENC-016.

## Pros and Cons of the Options

### Flat map, keys such as `header.size` and `items[0].id`

- Good: one lookup per value
- Good: easy to compare and to print
- Bad: array sizes must be deduced from the keys

### Nested maps and lists

- Good: close to the message structure
- Bad: reading a value takes several casts

### Generated Java classes

- Good: typed access
- Bad: needs a build step for each description

## More Information

Project owner decisions: D2, D9.
