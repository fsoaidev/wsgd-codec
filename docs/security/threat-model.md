# Threat model

Status: accepted. Version: 0.5.0.

Scope: the library, as bounded in the [context](../requirements/context.md).
Method: data flows and trust boundaries, then threats classified with STRIDE and
linked to CWE entries and to requirements.

## 1. Assets

| ID | Asset | Need |
|---|---|---|
| AS-01 | Availability of the host application: memory, processor time, stack | Availability |
| AS-02 | Memory and files outside the data given to the library | Confidentiality, integrity |
| AS-03 | Environment and system information of the host | Confidentiality |
| AS-04 | Content of messages and maps | Confidentiality, integrity |
| AS-05 | Accuracy of decoded and encoded values | Integrity |
| AS-06 | Released library and its dependencies | Integrity |

## 2. Threat agents

| ID | Agent | Controls |
|---|---|---|
| AG-01 | Remote sender of messages | The buffer to decode (IF-03) |
| AG-02 | Supplier of a description | The `.wsgd` and `.fdesc` text (IF-02) |
| AG-03 | User of the host application | The keys and values of the map to encode (IF-04) |
| AG-04 | Attacker of the supply chain | Dependencies, build tools, and the means of publication: signing key, token, workflows |
| AG-05 | Maintainer who makes a mistake | The tag, the version and the moment of a release |

The code of the host application is trusted. An attacker who can run code in the
same virtual machine is out of scope.

## 3. Data flows and trust boundaries

```mermaid
flowchart LR
  subgraph U["Untrusted input"]
    D["Description text, includes"]
    B["Buffer to decode"]
    M["Map to encode"]
  end
  subgraph L["wsgd-codec"]
    P["Loader and parsers"]
    K["Checked, immutable description"]
    E["Decoder, encoder, expressions"]
  end
  subgraph H["Host application"]
    O["Maps, bytes, diagnostics, errors"]
  end
  V["Environment variables"]
  D -->|"TB-1"| P --> K --> E
  B -->|"TB-2"| E
  M -->|"TB-3"| E
  V -.->|"TB-4, off by default"| E
  E --> O
  P --> O
```

| ID | Boundary | Rule |
|---|---|---|
| TB-1 | Description text | Checked completely at load. Only the expressions without any field are calculated then, within the limits (ADR 0029) |
| TB-2 | Buffer | Every read is checked against the message end |
| TB-3 | Map | Every key and value is checked before it is written |
| TB-4 | Environment | Closed unless the caller allows a name |

A description is close to a program: it has loops, functions and recursion. It
can therefore ask for unbounded work even without a parser fault. This is the
main risk of the library.

## 4. Threats

Likelihood and impact before treatment: L (low), M (medium), H (high).
Test types: U (unit), P (property), F (fuzzing), E (end to end), R (review or
automated check of the build).

| ID | Boundary | Agent | Threat | STRIDE | CWE | Likelihood | Impact | Requirements | Tests |
|---|---|---|---|---|---|---|---|---|---|
| TH-01 | TB-1 | AG-02 | Deeply nested text, or a long chain of aliases, exhausts the stack of the loader | D | CWE-674 | M | H | QR-SEC-002, QR-REL-001 | U, F |
| TH-02 | TB-1 | AG-02 | Very large files, or many includes, exhaust memory | D | CWE-770 | M | M | QR-SEC-002 | U |
| TH-03 | TB-1 | AG-02 | A crafted text makes parsing time explode | D | CWE-407 | M | M | QR-SEC-002, QR-REL-001 | F |
| TH-04 | TB-1 | AG-02 | An include reads a file outside the root, by path or by link | I | CWE-22, CWE-59 | H | H | QR-SEC-004 | U, F |
| TH-05 | TB-1 | AG-02 | Includes form a cycle | D | CWE-835 | M | M | FR-DSC-007 | U |
| TH-06 | TB-1 | AG-02 | A loop in the description never ends, or runs for too long | D | CWE-835, CWE-400 | H | H | QR-SEC-002 | U, F |
| TH-07 | TB-1 | AG-02 | Functions or structures call themselves without end | D | CWE-674 | H | H | QR-SEC-002 | U, F |
| TH-08 | TB-1 | AG-02 | Expressions build huge texts, for example by repeated concatenation or replacement | D | CWE-770 | M | H | QR-SEC-002 | U, F |
| TH-09 | TB-1 | AG-02 | A printf format asks for a huge width, or uses an unsupported conversion | D | CWE-134 | M | M | QR-SEC-009 | U, F |
| TH-10 | TB-4 | AG-02 | A description reads a secret through `getenv` and returns it in the map | I | CWE-497 | M | H | FR-CFG-003 | U |
| TH-11 | TB-1 | AG-02 | A calculation overflows, or divides by zero, and gives a wrong size or an unexpected exception | T, D | CWE-190, CWE-369 | H | M | QR-SEC-005, QR-REL-001 | U, P, F |
| TH-12 | TB-2 | AG-01 | A length or a position leads to a read outside the message | I, D | CWE-125 | H | M | QR-SEC-001, FR-DEC-017, FR-DEC-020 | U, P, F |
| TH-13 | TB-2 | AG-01 | A small message announces a huge size and triggers a huge allocation | D | CWE-789 | H | H | QR-SEC-003 | U, F |
| TH-14 | TB-2 | AG-01 | A message produces a flood of diagnostics or map entries | D | CWE-770 | H | M | QR-SEC-002, QR-SEC-010 | U, F |
| TH-15 | TB-2 | AG-01 | Malformed data raises an undocumented exception in the host application | D | CWE-248 | H | M | QR-REL-001 | F |
| TH-16 | TB-2 | AG-01 | Out-of-range values pass unnoticed because decoding is tolerant | T | CWE-20 | H | M | FR-DEC-009, FR-DEC-010, FR-DIA-002 | U, E |
| TH-17 | TB-3 | AG-03 | A key with a very large index, such as `a[2000000000]`, triggers a huge message | D | CWE-789 | H | H | QR-SEC-002, QR-SEC-003 | U, F |
| TH-18 | TB-3 | AG-03 | A value too large for its field is cut and changes its meaning | T | CWE-681 | M | H | FR-ENC-009, FR-ENC-011 | U, P |
| TH-19 | TB-3 | AG-03 | A false length makes the receiver read outside the message | T | CWE-130 | M | H | FR-ENC-004, FR-ENC-005, FR-ENC-006 | U, P |
| TH-20 | TB-3 | AG-03 | Encoding writes outside the space given | T | CWE-787 | M | H | QR-SEC-001, FR-ENC-019 | U, P, F |
| TH-21 | Output | AG-01, AG-03 | Message content or secrets reach the logs of the host through texts | I | CWE-209, CWE-532 | M | M | QR-SEC-006 | U, F |
| TH-22 | Output | AG-02, AG-03 | Names with line breaks or control characters forge log lines | T, R | CWE-117 | M | M | QR-SEC-008 | U, F |
| TH-23 | Output | AG-01 | Skipped bits left from earlier use of the buffer are sent out | I | CWE-226 | M | M | FR-ENC-015 | U, P |
| TH-24 | Internal | AG-01 | Two threads mix the data of two messages | I, T | CWE-362 | L | H | QR-REL-002 | U, P |
| TH-25 | Build | AG-04 | A dependency is vulnerable or has been tampered with | T, E | CWE-1395 | M | H | QR-FLX-002, QR-SEC-007, QR-SEC-011 | R |
| TH-26 | Internal | AG-02 | The library interprets a description differently from WSGD, and two systems disagree on a message | T | CWE-436 | M | M | QR-COM-001, FR-DSC-005 | E |
| TH-27 | Release | AG-04 | The signing key or the token of Maven Central is stolen, and a false version is published in the name of the project | S, T | CWE-522, CWE-494 | L | H | QR-SEC-012 | R |
| TH-28 | Release | AG-05 | A faulty or unchecked version is published on Maven Central, where nothing can be changed or removed | T, D | - | M | H | QR-SEC-012, QR-REL-001, QR-MNT-002 | R |
| TH-29 | Release | AG-04 | The library attached to a release on GitHub is replaced, or was not built from its tag | S, T | CWE-345, CWE-494 | L | H | QR-SEC-012 | R |
| TH-30 | TB-1, TB-2 | AG-01, AG-02 | An array up to the end, whose elements read nothing, never ends. The description can say so, or a size read in the message | D | CWE-835 | M | H | QR-SEC-002 | U, F |
| TH-31 | TB-3 | AG-03 | A crafted map makes the search of the lengths, or the count of the elements, cost far more than the message | D | CWE-407 | M | M | QR-SEC-002, QR-PER-001 | U, F |
| TH-32 | TB-3 | AG-03 | A content that goes up to the end hides another one: a reader finds other values than those of the map | T | CWE-436 | M | H | FR-ENC-025, FR-ENC-014 | U, P, F |

STRIDE letters: S spoofing, T tampering, R repudiation, I information
disclosure, D denial of service, E elevation of privilege. The library authenticates
nobody, so the only spoofing threat is about its publication.

The threats of the release are treated by the workflow of publication
([ADR 0027](../adr/0027-publication.md)): secrets given to one step, after the
approval of the owner, and two decisions by hand before a version is public.
For the files of a release on GitHub, the workflow `release` checks the tag, and attests
what it built. One job signs, another one writes to the release, and neither runs code of
the project.

## 5. Residual risks

| ID | Risk that remains | Owner | Advice |
|---|---|---|---|
| RR-01 | Limits bound the work of one operation, not the number of operations | Host application | Limit the rate of messages; lower the limits when messages are small |
| RR-02 | Decoding is tolerant: a value may be out of range | Host application | Check diagnostics before using values for a decision |
| RR-03 | Messages are neither authenticated nor encrypted by the library | Host application | Protect the transport |
| RR-04 | If the caller changes the buffer or the map during an operation, the result is undefined, but accesses stay within bounds | Host application | Do not share them between threads during a call |
| RR-05 | A folder may be replaced by a link between the check of a path and its reading. A file replaced by a link is refused | Host application | Keep the root directory writable by administrators only |
| RR-06 | Decoded values may hold any text or bytes | Host application | Escape them before display, storage or use in a command |
| RR-07 | A deep description may exhaust a stack smaller than 512 KiB, with the default nesting limit | Host application | Load descriptions in a thread with a larger stack, or lower `TEXT_NESTING` |
| RR-08 | A false version, or a version found faulty later, stays on Maven Central for ever, even once the key is revoked | Host application | Check the signature of a new version; fix the versions of dependencies; follow the changelog and the security notices |
| RR-09 | Someone who takes over the account of the owner can replace a file of a release, or make a release of false code with a true attestation | Host application | Check the attestation of a file and its tag, which reveals a replaced file; read the changes between two tags |

## 6. Threats removed by exclusion

| Exclusion | Threat avoided | CWE |
|---|---|---|
| EXC-06, AES decoder | Weak encryption mode, and a key stored in the description | CWE-327, CWE-321 |
| EXC-09, machine directories | Disclosure of paths of the host | CWE-497 |
| EXC-05, sub-protocol calls | Loading or running a dissector chosen by the input | CWE-829 |

## 7. Review

This model is reviewed when an entry point, a dependency or a construct is
added, and before each minor version.

### Review of version 0.5.0

Date: 2027-01-02. No new entry point. Sizes now come from messages and from maps, and expressions transform
the values. New threats: TH-30 to TH-32.

| Threats | State |
|---|---|
| TH-01 | Treated for the analyses made when loading: names that can be confused, and chains of types. Each one has a limit, beyond which the map must give the lengths |
| TH-11 | Treated for the transformations too: an overflow or a division by 0 is an error, in both directions |
| TH-13 | Treated for every size: that of a text or of raw data is compared with the bytes that remain, then allocated. The elements of an array are never allocated in advance. Tested with a size of 2 billion in a message of 10 bytes |
| TH-14 | Treated for arrays: each element counts as an iteration and as entries. A skipped field gives one diagnostic, within the number kept |
| TH-16 | Treated: a size that is not valid gives a `WARNING`, since what follows may then be read at a wrong place |
| TH-17 | Now reachable, and treated: the highest index decides of the number of elements. The index and the product of the dimensions are compared with the limit before anything is written |
| TH-18 | Treated for the transformations: the only raw value that gives the value of the map is written. If several may give it, encoding fails |
| TH-19 | Treated for every length: each one is checked with the expression that a reader uses, for each content that it measures. A text can only be completed by zeros |
| TH-26 | Reduced: 2,430 descriptions were run with WSGD in Wireshark. A test compares 1,090 of them with the library in each build. The differences kept are in [ADR 0031](../adr/0031-observed-behaviour.md) and [ADR 0034](../adr/0034-transformations-by-expression.md) |
| TH-29 | Treated, and verified on the files of version 0.4.0, downloaded from its release: their attestation names the workflow, the tag and the commit |
| TH-30 | Treated: the array stops at the first element that reads nothing. A message alone could cause it, with `uint8 n; raw(n)[*] a;` and a size of 0 |
| TH-31 | Treated: one pass over the keys, and a limited number of candidates, never listed one by one beyond 64. Tested with crafted maps of 30,000 keys |
| TH-32 | Treated: the encoder finds where a reader stops, and refuses the message if it is another place |
| Others | As in version 0.4.0 |

Fuzzing ran for one hour on each entry point, on the code of this version: 7,000,000 loadings, 1,750,000 messages to
decode, 340,000 maps to encode and 1,370,000 round trips. It found the two faults of TH-19 below; the encoding and
the round trips then ran again for one hour each, without a finding.

Findings of this version:

- **TH-01:** the fault of version 0.4.0 described below, corrected.
- **TH-01:** two searches made when loading, on names that can be confused and on chains of types, could
  take far longer than the description. They had no limit at first, and have one since before the release.
- **TH-30:** the limit on elements stopped such an array, but only after a million of them: about half a
  second for a message of two bytes.
- **TH-19**, found by fuzzing before the release: when the map left out a field that could give a size, but
  that no content measured, the calculations made from its default value were not checked. Encoding could write a
  message that nobody can read. It now fails.
- **TH-19**, found by the same fuzzing: a transformation that used a length could keep an old result when encoding,
  depending on an order that changed from one run to the next. The same map gave one message or another.

### Review of version 0.4.0

Date: 2026-12-30. No new entry point. Expressions, conditions and loops now run, on data that come
from descriptions, messages and maps. New threat: TH-29, on the files of a release.

| Threats | State |
|---|---|
| TH-06 | Treated by the limits on iterations and on steps, in both directions. A loop that reads nothing is stopped too. Tested, also under fuzzing |
| TH-07 | Treated for structures and for nested expressions, branches and loops. Functions are not handled yet |
| TH-08 | Treated for the concatenation of texts, by a limit on their length. Functions on texts are not handled yet |
| TH-09, TH-10 | Not reachable: this version runs no function |
| TH-11 | Treated: an overflow, a division by 0 or a shift out of bounds is an error, when loading as with a message |
| TH-13, TH-19 | Treated for the size of a loop: decoding stops at the end of the message, and encoding refuses a content that does not end with the size. Sizes of arrays and texts are not handled yet |
| TH-14 | Treated for loops by the limits on entries and steps |
| TH-17 | Not reachable by the keys: the values written end a loop, not the highest index of the map |
| TH-18 | Treated for the message identifier: the key `@id` alone gives it, and another value under the key of its field is refused. The header is read again in the message written: a reader must find the same identifier and the same content |
| TH-26 | Reduced: 1,039 descriptions were run with WSGD in Wireshark. A test compares 818 of them with the library in each build; the others need later constructs. The rules that differ are in [ADR 0031](../adr/0031-observed-behaviour.md) |
| TH-29 | Treated by the workflow `release`: it builds from the tag, attests each file, verifies the attestation before it attaches the file, and never replaces one. The attestation itself runs for the first time with this version |
| Others | As in version 0.3.0 |

Findings of this version:

- **TH-01**, found after the release: a chain of more than a thousand aliases exhausted the stack in the
  check of the names. Corrected in version 0.5.0 by a list of tasks, with tests of 20,000 aliases in both
  orders, and of cycles. The fuzzing of the loading now writes such chains.
- **TH-26:** the default byte order, the priorities of the operators, the order of the elements
  of an array of two dimensions and other rules were not those of WSGD. Version 0.3.0 could read
  a wrong value without any warning.
- **TH-26:** a `byte_order` of the header applied to the fields that precede it, when the
  header was read with the content. It now applies from its place only, in both directions. A
  value of the header can choose the order: the encoder keeps the one that a reader finds, or
  refuses the message.
- **TH-18:** version 0.3.0 searched the identifier in each possible content, and two keys could
  name two messages. One reserved key gives it now.

### Review of version 0.3.0

Date: 2026-12-29. New entry point: `WsgdCodec.encode`. It belongs to the boundary
TB-3, already in the model. First publication on Maven Central. No new threat.

| Threats | State |
|---|---|
| TH-17 | Not reachable by the keys: this version encodes arrays of fixed size only. A key such as `a[2000000000]` matches no field, and gives a `WARNING` |
| TH-18 | Treated: a value that does not fit, or that a reader would not get back, is refused |
| TH-19 | Treated for the total length: computed, then checked with the sum that the decoder uses. Sizes of arrays and texts are not handled yet |
| TH-20 | Treated: the space is checked before each write. Tested for each smaller buffer, and with guard bytes under fuzzing |
| TH-23 | Treated: the bits that nothing sets are 0. Tested under fuzzing with two buffers that hold other bytes |
| TH-15, TH-24 | Treated for encoding too: fuzzing, and tests with parallel encoding |
| TH-21, TH-22 | Treated for encoding: a text gives types, sizes and escaped names, and never a value |
| TH-27, TH-28 | Treated by the workflow `publish`, whose checks are tried in each release check. Version 0.3.0 was sent with it |
| Others | As in version 0.2.0 |

Findings of this version:

- **TH-21:** the text of a `DecodeResult` gave every value of the message, and could
  bring them to a log. It gives their number only.
- **TH-22:** the text of a `SourceLocation` did not escape the name of the file.
- **TH-26:** a content that does not hold the header could give a message that nobody
  can read. The header is now read again in each message written.

### Review of version 0.2.0

Date: 2026-12-28. New entry point: `WsgdCodec.decode`. It belongs to the boundary
TB-2, already in the model. No new threat.

| Threats | State |
|---|---|
| TH-12 | Treated, and tested with guard bytes under fuzzing. Position commands are not handled yet |
| TH-13 | Treated for the sizes written in the description and for the total length. Sizes read in the message are not handled yet |
| TH-14 | Treated by the limits on entries, elements and steps, and by the number of diagnostics kept |
| TH-07 | Treated for structures. Functions are not handled yet |
| TH-11 | Treated for transformations and for the total length. Other calculations are not handled yet |
| TH-15 | Treated, and tested under fuzzing |
| TH-16 | Treated: a value out of its ranges, or unknown in its enum, gives a `WARNING` |
| TH-21 | Treated: a text gives keys, types, sizes and offsets, and never a value. The size of a message can be one of its values: see below |
| TH-24 | Treated, and tested with parallel decoding |
| TH-26 | Each choice is written in the language ambiguities. A construct that is not handled stops the operation, rather than give a wrong value |
| TH-06, TH-08, TH-09, TH-10 | Not reachable: this version evaluates no expression and runs no loop |
| TH-17 to TH-20, TH-23 | Not reachable: this version does not encode |

Findings of this version:

- **TH-07, TH-14:** structures without data, each made of two others, could ask for
  any amount of work on a short message. Each field and command now counts as a
  step.
- **TH-14:** names have no maximum length, so a short message could fill the memory
  with keys. The length of a key now counts in the limits.
- **TH-21:** the text of `INVALID_MESSAGE_LENGTH` gives the total length, which comes
  from the message. It is a size, as QR-SEC-006 allows.

### Review of version 0.1.0

Date: 2026-12-27. New entry points: `WsgdCodec.load` and `DescriptionSource.ofDirectory`.
They belong to the boundary TB-1, already in the model. No new threat.

| Threats | State |
|---|---|
| TH-01, TH-02, TH-03, TH-04, TH-05 | Treated for the loading, and tested |
| TH-22 | Treated for the texts of the loading, and tested |
| TH-24 | Treated by an immutable description; to be tested again with decoding |
| TH-25 | Bill of materials, search for vulnerabilities, and licences of the dependencies |
| TH-10 | `getenv` is not run by this version. A name that is not allowed gives a `WARNING` at load |
| Others | Not reachable: this version runs no expression, and reads no message and no map |

Findings of this version:

- **TH-01:** the checks used more stack than the parser, and a deep description
  could exhaust 512 KiB. Corrected, with a test at the limit. The margin is small:
  see RR-07.
- **TH-02:** enums that copy one another could multiply the members in memory.
  Members are shared, and the number of enums that expand one another is limited.
- **TH-03:** names chosen to have equal hash codes could slow the searches down.
  The maps used keep a bounded time.
