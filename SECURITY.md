# Security policy

## Reporting a vulnerability

Do not open a public issue.

1. Use [private vulnerability reporting](https://github.com/fsoaidev/wsgd-codec/security/advisories/new)
   on GitHub.
2. If you cannot, write to <fsoaidev@gmail.com>.

Please give the version, the description file and the message or map that cause
the problem, and what happens. Send only data that you may share.

You will be told whether the report is accepted, and when a corrected version is
published. This is a personal project: there is no guaranteed delay.

## Supported versions

Only the latest version receives corrections. After version 0.3.0, the versions before
1.0.0 are on GitHub only: the [README](README.md) tells how to install them.

## Scope

Descriptions, messages and maps are untrusted input. The
[threat model](docs/security/threat-model.md) lists the threats and the planned
protections.

`wsgd-codec` is neither designed nor qualified for critical use: see the
[README](README.md).
