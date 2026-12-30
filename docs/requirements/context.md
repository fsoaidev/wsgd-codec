# Context, stakeholders and actors

Status: accepted. Version: 0.4.0.

Terms in *italics* on first use are defined in the [glossary](glossary.md).

## 1. Purpose

`wsgd-codec` is a Java library that decodes and encodes binary messages. The
message layout is not written in Java: it is read from *descriptions* in the
WSGD format (`.wsgd` and `.fdesc` files).

- Decoding turns a `ByteBuffer` into a flat *value map*.
- Encoding turns a value map into bytes written to a `ByteBuffer`.

WSGD itself only dissects messages inside Wireshark. The library makes the same
descriptions usable by any Java application, and adds encoding.

## 2. Goals

| ID | Goal | Evidence of success |
|---|---|---|
| G-01 | Reuse existing WSGD descriptions without rewriting them | Every documented construct is parsed without a crash |
| G-02 | Decode messages into a map that is simple to use | Each decoded field is reachable by one predictable key |
| G-03 | Encode messages without computing lengths by hand | Invertible lengths are correct when the caller omits them |
| G-04 | Keep decoding and encoding consistent | Decoding then encoding an *invertible* message gives the same bytes |
| G-05 | Stay safe on untrusted input | Hostile descriptions, buffers and maps cause neither a hang nor unbounded memory use |
| G-06 | Explain what happened | Each ignored keyword and each failure has a *diagnostic* or an error that locates it |

## 3. System boundary

```mermaid
flowchart LR
  Author["DescriptionAuthor"] -->|"writes"| Files[("DescriptionSource<br/>.wsgd / .fdesc")]
  Dev["ApplicationDeveloper"] -->|"integrates and configures"| Host["HostApplication"]
  Host -->|"buffer or value map, message direction"| Lib["wsgd-codec"]
  Lib -->|"value map or buffer, diagnostics, errors"| Host
  Files -->|"description text"| Lib
  Peer["RemotePeer"] <-->|"binary messages"| Host
```

### 3.1 In scope

- Parsing `.wsgd` and `.fdesc` descriptions, including `include`.
- Decoding one message from a `ByteBuffer`.
- Encoding one message into a `ByteBuffer`.
- Reporting diagnostics and errors to the calling code.

### 3.2 Out of scope

| Item | Reason |
|---|---|
| User interface, command line, REST service | The product is a library only |
| Capturing, sending or receiving network traffic | Owned by the host application |
| Choosing a protocol from a port or a parent protocol | Wireshark role; the host application selects the description |
| Reassembling a message split over several packets | Owned by the host application |
| Display formatting, colours, Expert Info, filters, statistics | Wireshark presentation concerns |
| Loading Wireshark dissectors or plugins | No dependency on Wireshark |

### 3.3 External interfaces

| ID | Interface | Direction | Trust |
|---|---|---|---|
| IF-01 | Java API | Both | Calling code is trusted, the data it passes is not |
| IF-02 | Description text and its includes | In | Untrusted |
| IF-03 | `ByteBuffer` to decode | In | Untrusted |
| IF-04 | Value map to encode | In | Untrusted |
| IF-05 | Encoded bytes, decoded map, diagnostics and errors | Out | Not applicable |
| IF-06 | Environment variables, through the `getenv` function of the language | In | Sensitive |

## 4. Stakeholders

| ID | Stakeholder | Interest | Influence |
|---|---|---|---|
| STK-01 | Project owner and maintainer (`fsoaidev`) | Scope, architecture, quality, releases | Decides |
| STK-02 | Application developers | Small, stable and documented API; clear errors | High |
| STK-03 | Description authors | Same meaning as in WSGD; precise error locations | High |
| STK-04 | Operators of host applications | Bounded memory and time; usable diagnostics | Medium |
| STK-05 | Security reviewers | Threat model, limits, vulnerability handling | Medium |
| STK-06 | Contributors | Readable structure, tests, contribution rules | Medium |
| STK-07 | WSGD author and community | Licence respected, format not misrepresented | Low |

## 5. Actors

Names are the ones used in the model and, where relevant, in the code.
Human and system actors take part in normal use. Attackers are covered by the
threat model, not here.

| ID | Actor | Kind | Role | Uses the library |
|---|---|---|---|---|
| ACT-01 | `ApplicationDeveloper` | Human | Integrates the library, sets limits and options | At build time |
| ACT-02 | `DescriptionAuthor` | Human | Writes and corrects `.wsgd` and `.fdesc` files | Indirectly, reads diagnostics |
| ACT-03 | `HostApplication` | System | Loads descriptions, calls decode and encode | Directly, at run time |
| ACT-04 | `DescriptionSource` | System | Supplies description text and included files | Read by the library |
| ACT-05 | `RemotePeer` | System | Produces or consumes the binary messages | Indirectly, through the host |

## 6. Constraints

| ID | Constraint | Origin |
|---|---|---|
| CON-01 | Pure Java library built for JDK 25 | Project decision |
| CON-02 | Grammars are written with ANTLR | Project decision |
| CON-03 | Maven groupId is `io.github.fsoaidev` | Project decision |
| CON-04 | The project is released under Apache License 2.0 | Project decision |
| CON-05 | Work is based on the public WSGD documentation alone. WSGD source code (GPL v2+) is not consulted, and neither its code nor its examples are reused | Licence separation |
| CON-06 | File names and repository content are in English | Project decision |

## 7. Assumptions

| ID | Assumption | Consequence if false |
|---|---|---|
| ASM-01 | The public WSGD documentation is the only reference for the language. What it leaves open is compared with WSGD running in Wireshark | WSGD may change; each interpretation is recorded |
| ASM-02 | The host application gives the library a buffer that starts at a message boundary | Decoding fails or yields wrong values |
| ASM-03 | The host application knows the direction of a message when a description needs it | The right message type cannot be selected |
| ASM-04 | The library is not put to critical use: it is neither designed nor qualified for cases where an error could put people in danger. The integrator carries out their own safety analysis | An encoding or decoding error could contribute to harm that this project has not analysed |

## 8. Sources

| ID | Source | Consulted |
|---|---|---|
| SRC-01 | WSGD documentation, `.wsgd` file format: <http://wsgd.free.fr/wsgd_format.html> | 2026-12-26 |
| SRC-02 | WSGD documentation, `.fdesc` file format: <http://wsgd.free.fr/fdesc_format.html> | 2026-12-26 |
| SRC-03 | Project owner decisions | 2026-12-26 |
| SRC-04 | WSGD documentation, FAQ: <http://wsgd.free.fr/faq.html> | 2026-12-26 |
| SRC-05 | WSGD documentation, first protocol: <http://wsgd.free.fr/first_proto.html> | 2026-12-26 |
| SRC-06 | WSGD documentation, main message type: <http://wsgd.free.fr/wsgd_format_MSG_MAIN_TYPE_more_info.txt> | 2026-12-26 |
| SRC-07 | WSGD documentation, bit fields: <http://wsgd.free.fr/bitfield_more.html> | 2026-12-26 |
| SRC-08 | WSGD documentation, message identifier: <http://wsgd.free.fr/wsgd_format_MSG_ID_FIELD_NAME_more_info.txt> | 2026-12-26 |
| SRC-09 | WSGD documentation, global data: <http://wsgd.free.fr/wsgd_format_GLOBAL_DATA_more_info.txt> | 2026-12-26 |
| SRC-10 | WSGD documentation, heuristic function: <http://wsgd.free.fr/wsgd_format_HEURISTIC_FUNCTION_more_info.txt> | 2026-12-26 |
| SRC-11 | WSGD documentation, decoders that append data: <http://wsgd.free.fr/fdesc_format_decoder_append_more_data.html> | 2026-12-26 |
| SRC-12 | WSGD documentation, internal frame: <http://wsgd.free.fr/fdesc_format_internal_frame.html> | 2026-12-26 |
| SRC-13 | WSGD documentation, decoder reading rules: <http://wsgd.free.fr/fdesc_format_decoder_internal_frame_rules.html> | 2026-12-26 |
| SRC-14 | WSGD documentation, writing a decoder: <http://wsgd.free.fr/fdesc_format_decoder_more.html> | 2026-12-27 |

SRC-01, SRC-02, SRC-04, SRC-05, SRC-06 and SRC-14 were read in full from copies.
SRC-07 to SRC-13 were consulted through extracted content.
