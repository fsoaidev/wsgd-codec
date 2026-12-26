---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Fuzz with Jazzer, outside the ordinary build

## Context and Problem Statement

QR-REL-001 asks for one hour of fuzzing for each entry point before a release.
[ADR 0019](0019-property-test-tool.md) left the choice of the tool open until a
check with JDK 25. Which tool should be used?

## Decision Drivers

- Works with JDK 25
- Reaches code behind checks on several bytes, such as keywords and lengths
- Can be replaced if it stops following new JDK versions

## Considered Options

- Jazzer, in a separate Maven profile
- Jazzer, in the ordinary tests
- Random inputs from the generators of the project

## Decision Outcome

Chosen option: "Jazzer, in a separate Maven profile", because it is guided by
coverage, and the ordinary build stays free of its agents and native code. An
input that reveals a fault is kept as a plain JUnit test, so that each build
replays it without Jazzer.

### Consequences

- Good: a change of tool affects only the profile and the fuzz tests
- Good: the generators of ADR 0019 can give the first inputs
- Bad: Jazzer runs only on the systems for which it has a native library
- Bad: the JDK warns that Jazzer uses deprecated features; a later JDK may
  block them

### Confirmation

Verified by the test of QR-REL-001. A planted fault must be found.

## Pros and Cons of the Options

### Jazzer, in a separate Maven profile

- Good: guided by coverage
- Good: Apache 2.0 licence
- Bad: one more profile to maintain

### Jazzer, in the ordinary tests

- Good: replays its own inputs at each build
- Bad: loads agents in every test run, next to the one of JaCoCo

### Random inputs from the generators of the project

- Good: no dependency
- Bad: blind; a check on four bytes has one chance in 4 billion for each input
- Bad: hang detection and reduction must be written

## More Information

Trial of 2026-12-26 on Linux x86-64, OpenJDK 25.0.5.1, JUnit 6.1.3, Jazzer
0.30.0: a fault behind a check on four bytes was found after about 88,000 runs,
in less than one second. Jazzer documents its integration for JUnit 5; the trial
passed with JUnit 6 once the JUnit versions were aligned by its BOM.
