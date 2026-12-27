---
status: accepted
date: 2026-12-27
decision-makers: fsoaidev
---

# Check the SysML model with the pilot implementation

## Context and Problem Statement

The architecture is written in the textual notation of SysML v2. A wrong name in a
file is not visible when reading it, and the model had to be checked by hand after
each change. What checks it in continuous integration?

## Decision Drivers

- Follows the standard closely
- Finds wrong references between files, not only wrong syntax
- Version and content of the tool are fixed

## Considered Options

- SysML v2 pilot implementation
- OpenSysML
- Check by hand

## Decision Outcome

Chosen option: "SysML v2 pilot implementation", because it comes with the standard
and was already used by hand. The script `config/sysml/check-model.sh` downloads
version 0.64.0 from conda-forge, verifies its checksum, and loads the files in
their order. An error or a warning fails the check.

### Consequences

- Good: the same script runs in continuous integration and on a Linux computer
- Bad: a download of 120 MB in each run. If conda-forge does not answer, the check
  fails although the model is right
- Bad: a new version of the tool is not proposed by Dependabot
- Neutral: under EPL 2.0, with no effect here, since the tool only runs in the
  check and is not a dependency of the library

### Confirmation

Related to QR-MNT-005, whose allowed dependencies come from `structure.sysml`. The
check was seen failing on a reference to a missing element, on a file left out of
the list and on a wrong checksum.

## Pros and Cons of the Options

### SysML v2 pilot implementation

- Good: written with the standard, with its libraries
- Bad: large, and made for interactive use

### OpenSysML

- Good: under Apache License 2.0
- Bad: young, and not tried

### Check by hand

- Good: nothing to maintain
- Bad: was forgotten after some changes

## More Information

Trial of 2026-12-27, with JDK 25: the seven files of version 0.1.0 have no error
and no warning. The check takes about ten seconds, without the download.
