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

**Versions on GitHub.** Each release on GitHub, whether the version goes to Maven Central
or not, comes with the library and its bill of materials. The workflow `release` builds
them from the tag, after the same checks as above, and attests them: GitHub signs a public
statement that gives the workflow, the tag and the commit from which each file was built.
There is no signature with the key of the project, which is only used for Maven Central.

### Consequences

- Good: a version on GitHub can be used without building it, and anyone can check from
  which source it comes
- Bad: this check needs the command line of GitHub
- Bad: such a file is not in a Maven repository: its user installs it by hand
- Good: a mistake can be stopped after the validation, before anything is public
- Good: anyone can build the tag again and compare the library: its content on any
  machine, its bytes with the same compression library
- Bad: a release takes several steps by hand
- Bad: Maven and its plugins run in the step that receives the secrets. Their
  versions are fixed, and this step runs no test
- Bad: the signature proves who published the files, not that they are free of faults

### Confirmation

Verified by the check of QR-SEC-012. Each refusal is seen on a planted case: a
different tag, a `SNAPSHOT` version, a commit without a release check. A trial without
sending, with a key made for the test, checks the content, the signatures and the
checksums. The scripts of [config/release](../../config/release) do this in each release
check. The workflow also checks the bundle that it sent, with the public key taken from a
key server. For GitHub, the workflow `release` verifies the attestation of each file before it
attaches it. The first real release verifies it once more, on the files that a user
downloads: until then, QR-SEC-012 is verified in part.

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
- **Signature of the versions on GitHub.** A signature with the key would have worked too.
  The attestation was preferred: it adds no use of the key, it needs no lasting secret, and it
  names the source. It cannot be tried without a release, because each attestation stays in
  a public register. The workflow checks it before it attaches anything.
- **Faulty workflow.** If the workflow `release` fails, the release stays without files, and
  can still be built from its tag. The library is not attached by hand.
- **Bill of materials.** It stays attached to the release on GitHub
  ([ADR 0022](0022-build-security.md)).

Sources, consulted on 2026-12-28:
<https://central.sonatype.org/publish/requirements/>,
<https://central.sonatype.org/publish/publish-portal-maven/>,
<https://central.sonatype.org/faq/can-i-change-a-component/> and
<https://maven.apache.org/plugins/maven-gpg-plugin/sign-mojo.html>.
Consulted on 2026-12-29: <https://github.com/actions/attest>,
<https://docs.github.com/en/actions/concepts/security/artifact-attestations> and
<https://cli.github.com/manual/gh_attestation_verify>.

Project owner decisions: D27, D33, D35.
