---
status: accepted
date: 2026-12-28
decision-makers: fsoaidev
---

# Publish signed versions on Maven Central by hand, from a checked tag

## Context and Problem Statement

Version 0.3.0 is the first one on Maven Central. QR-SEC-012 asks for signed files
built from a checked tag. A published version can never be changed or removed. What
signs and sends the files, what starts it, and who approves it?

## Decision Drivers

- No version becomes public without a decision of the project owner
- The signing key and the token reach as little code as possible
- An ordinary build needs no key
- What is published can be compared with the source

## Considered Options

- Workflow started by hand, with the official plugin of Central Portal
- Workflow started by the tag, with automatic publication
- Publication from the computer of the project owner

## Decision Outcome

Chosen option: "Workflow started by hand, with the official plugin of Central
Portal", because it keeps two decisions by hand, and leaves a public record of what
was built.

| Subject | Decision |
|---|---|
| Versions | 0.3.0, then 1.0.0. The versions between them are on GitHub only. A security correction is the only possible exception |
| Sending | `central-publishing-maven-plugin`, by Sonatype. It sends one bundle, waits for its validation, and stops: `autoPublish` stays false |
| Signature | `maven-gpg-plugin`, by Apache, with its Java signer: the key is read from the environment, and never written to the disk |
| Place in the POM | A separate profile. Without it, a build asks for no key |
| Content | The library, its sources, its Javadoc, its POM, and a signature for each file. The archives can be built again from the tag, within the limit given below |
| Start | By hand, with the tag as input |
| Checks before | The tag equals the version of the POM, the version is not a `SNAPSHOT`, and the workflow `release-check` succeeded on this commit |
| Approval | The project owner, twice: the job waits in the GitHub environment `maven-central`, then the button "Publish" of the portal |
| Secrets | `MAVEN_GPG_KEY`, `MAVEN_GPG_PASSPHRASE`, `CENTRAL_USERNAME` and `CENTRAL_PASSWORD`, in that environment only, and given to one step only |

### Consequences

- Good: a mistake can be stopped after the validation, before anything is public
- Good: anyone can build the tag again and compare the library: its content on any
  machine, its bytes with the same compression library
- Bad: a release takes several steps by hand
- Bad: until 1.0.0, whoever wants a later version than 0.3.0 has to build it
- Bad: Maven and its plugins run in the step that receives the secrets. Their
  versions are fixed, and this step runs no test
- Bad: the signature proves who published the files, not that they are free of faults

### Confirmation

Verified by the check of QR-SEC-012. Each refusal is seen on a planted case: a
different tag, a `SNAPSHOT` version, a commit without a release check. A trial without
sending, with a key made for the test, checks the content, the signatures and the
checksums. The scripts of [config/release](../../config/release) do this in each release
check. The workflow also checks the bundle that it sent, with the public key taken from a
key server.

## Pros and Cons of the Options

### Workflow started by hand, with the official plugin of Central Portal

- Good: maintained by the operator of Maven Central
- Good: runs on a new machine, whose log is public
- Bad: the validation by the portal can only be tried by sending a real version

### Workflow started by the tag, with automatic publication

- Good: no step to forget
- Bad: a tag set by mistake becomes a public version that cannot be removed

### Publication from the computer of the project owner

- Good: the key never leaves this computer
- Bad: nothing proves which source was built
- Bad: depends on the state of one computer

## More Information

- **What can be built again.** On 2026-12-29, the tag `0.3.0` was built again on Ubuntu
  24.04, with its OpenJDK 25.0.5.1, and compared with the files of Maven Central, built
  by GitHub with Temurin 25.0.5.

  | Compared | zlib 1.3 | zlib-ng, in the place of zlib |
  |---|---|---|
  | The POM | Same bytes | Same bytes |
  | Names, order, dates and content of the files in the three archives | Same | Same |
  | The three archives | Same bytes | Other bytes, and another size |

  The JDK compresses the archives with zlib. Some JDKs hold their own copy, others use
  the one of the system. Another library may compress the same content differently. So
  if an archive differs, compare the files that it holds. Windows was not tried. The
  signatures cannot be made again without the key.

- **Key.** It has a revocation certificate, kept apart. If the key or the token is
  stolen: revoke both, tell the users in a security notice, and publish a new version
  with a new key.
- **Faulty version.** A new version corrects it: see the procedure for defects in
  [CONTRIBUTING.md](../../CONTRIBUTING.md).
- **Bill of materials.** It stays attached to the release on GitHub
  ([ADR 0022](0022-build-security.md)).

Sources, consulted on 2026-12-28:
<https://central.sonatype.org/publish/requirements/>,
<https://central.sonatype.org/publish/publish-portal-maven/>,
<https://central.sonatype.org/faq/can-i-change-a-component/> and
<https://maven.apache.org/plugins/maven-gpg-plugin/sign-mojo.html>.

Project owner decisions: D27, D33.
