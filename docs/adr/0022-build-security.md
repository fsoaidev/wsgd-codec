---
status: accepted
date: 2026-12-26
decision-makers: fsoaidev
---

# Secure the build with CycloneDX, Grype and Betterleaks

## Context and Problem Statement

QR-SEC-011 asks for a bill of materials, and for a release that fails on a
dependency with a high or critical vulnerability. Secrets must stay out of the
repository. Which tools should do it?

## Decision Drivers

- Blocks on a severity, as the requirement states it
- Needs no account and no key
- The tools themselves are part of the supply chain

## Considered Options

- CycloneDX, Grype and Betterleaks
- OWASP Dependency-Check
- Trivy
- Gitleaks, for secrets only

## Decision Outcome

Chosen option: "CycloneDX, Grype and Betterleaks". The CycloneDX Maven plugin
writes the bill of materials of the run-time dependencies, and Grype reads that
same file, so what is published is what was checked. Betterleaks looks for
secrets in the history.

When a release is published on GitHub, a workflow writes the bill of materials of its
tag, checks it again, and attaches it with the library
([ADR 0027](0027-publication.md)). Only the job that attaches them can write to
the repository, and that job runs no code of the project.

GitHub adds, when the repository is public: CodeQL, secret scanning with push
protection, and Dependabot for updates of dependencies and actions.

Every action is pinned by commit, and every downloaded tool by version and
checksum.

### Consequences

- Good: no key to protect
- Bad: Grype downloads its database, so a scan needs the network and may give
  another result later with the same code
- Bad: Betterleaks is a recent project

### Confirmation

Verified by the test of QR-SEC-011. A known vulnerable dependency and a planted
fake secret must each block.

## Pros and Cons of the Options

### CycloneDX, Grype and Betterleaks

- Good: small tools, one for each task
- Bad: two of them run outside Maven

### OWASP Dependency-Check

- Good: runs inside Maven
- Bad: long download of the vulnerability database, and a key to manage

### Trivy

- Good: covers vulnerabilities and secrets
- Bad: its release and its GitHub actions were compromised in March 2026

### Gitleaks, for secrets only

- Good: widely used
- Bad: limited to security fixes; its author now works on Betterleaks

## More Information

Trial of 2026-12-26: the CycloneDX Maven plugin 2.9.3 ran with JDK 25. Grype and
Betterleaks do not depend on the JDK; they are still to be tried in continuous
integration.

Trivy incident:
<https://github.com/aquasecurity/trivy/security/advisories/GHSA-69fq-xp46-6x23>.
