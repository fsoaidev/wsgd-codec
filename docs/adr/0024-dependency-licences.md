---
status: accepted
date: 2026-12-27
decision-makers: fsoaidev
---

# Check the licences of the dependencies in each build

## Context and Problem Statement

The project is released under Apache License 2.0 (CON-04). A dependency under
another licence could add conditions that the project cannot meet. Which licences
are accepted, and what checks them?

## Decision Drivers

- Covers indirect dependencies
- An unknown licence blocks, as a refused one does
- Works with JDK 25, inside Maven

## Considered Options

- MojoHaus license-maven-plugin
- Mycila license-maven-plugin, already used for the headers
- A script that reads the bill of materials

## Decision Outcome

Chosen option: "MojoHaus license-maven-plugin", because it is the only plugin
tried that sees indirect dependencies. It runs in each build.

| Dependencies | Accepted licences |
|---|---|
| Distributed with the library, or needed to run it | Apache-2.0, BSD-3-Clause, MIT |
| Used by the tests and the fuzzing, never distributed | The same, and EPL-2.0 |

Any other licence needs a new decision. A new way of writing an accepted licence
is added to the POM, once the licence itself has been read.

### Consequences

- Good: a change of licence in an update is seen before it is merged
- Bad: the check trusts the name that a dependency declares, and does not read
  its files
- Bad: the name "BSD", declared by ArchUnit, is taken for the three-clause form
- Bad: the plugins of Maven and the tools of the build are not covered. They are
  not distributed

### Confirmation

Verified by the check of QR-LEG-002, in each build. QR-FLX-002 also refuses any
run-time dependency other than the ANTLR runtime. Each case was seen failing on a planted dependency: EPL among
the distributed ones, GPL and LGPL in the tests, a licence outside the list on an
indirect dependency, and no licence at all.

## Pros and Cons of the Options

### MojoHaus license-maven-plugin

- Good: writes the list of the dependencies with their licences
- Neutral: under LGPL 3, with no effect here, since it only runs in the build

### Mycila license-maven-plugin

- Good: no new tool
- Bad: let an indirect dependency under LGPL pass in our trial

### A script that reads the bill of materials

- Good: no new plugin
- Bad: code to write and to maintain; not tried

## More Information

Trial of 2026-12-27, with JDK 25: MojoHaus 2.7.1 and Mycila 5.1.2. This records a
project rule. It is not legal advice.
