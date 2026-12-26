---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Provide a pure Java library built on ANTLR

## Context and Problem Statement

The project must make WSGD descriptions usable by Java applications. Which form
should the product take, and how should descriptions be parsed?

## Decision Drivers

- Easy to embed in any application
- Few dependencies
- Grammars that people can read and review

## Considered Options

- Java library, JDK 25, ANTLR grammars
- Library and REST service
- Hand-written parser

## Decision Outcome

Chosen option: "Java library, JDK 25, ANTLR grammars", because it serves the
goal with the smallest scope. Maven coordinates are
`io.github.fsoaidev:wsgd-codec`.

### Consequences

- Good: no server, no user interface and no network code to maintain
- Bad: other languages need their own binding

### Confirmation

Verified by the tests of QR-FLX-001, QR-FLX-002, QR-SEC-007.

## Pros and Cons of the Options

### Java library, JDK 25, ANTLR grammars

- Good: one dependency at run time, the ANTLR runtime
- Good: grammars are separate from the code
- Bad: applications must run on JDK 25 or later

### Library and REST service

- Good: usable from other languages
- Bad: adds a server to secure and to operate

### Hand-written parser

- Good: no dependency at run time
- Bad: more code to test; the language is known only from its documentation, so
  the grammar will change

## More Information

Project owner decisions: D1, D7.
