---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Use two grammars with one expression language

## Context and Problem Statement

A `.wsgd` file is a list of lines, each with a keyword and a value that ends
with the line. A `.fdesc` file is a language with braces and semicolons. The
`.wsgd` file also holds expressions, and ends with a section in the `.fdesc`
language. Should one ANTLR grammar cover both?

## Decision Drivers

- Clear error messages
- Free text in values, such as a protocol name
- A single definition of expressions

## Considered Options

- Two grammars; the second one also parses expressions
- One grammar
- Hand-written reader for `.wsgd`, grammar for `.fdesc`

## Decision Outcome

Chosen option: "Two grammars; the second one also parses expressions", because
the two files have different structures. `WsgdFile` reads the lines, and gives
values that are expressions, and the text after `PROTO_TYPE_DEFINITIONS`, to
`Fdesc`. Locations are shifted so that errors point to the original file.

### Consequences

- Good: expressions are defined once
- Bad: free-text parts, such as display formats, need lexer modes

### Confirmation

Verified by the tests of FR-DSC-002, FR-DSC-003.

## Pros and Cons of the Options

### Two grammars; the second one also parses expressions

- Good: each grammar follows the nature of its file
- Good: line ends matter in one and not in the other
- Bad: the loader must pass text from one parser to the other

### One grammar

- Good: one file to read
- Bad: line ends must be handled in every rule; free text conflicts with
  keywords

### Hand-written reader for `.wsgd`, grammar for `.fdesc`

- Good: simple code for lines
- Bad: two parsing techniques; statistics blocks span several lines
