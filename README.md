# wsgd-codec

A Java library that decodes and encodes binary messages from descriptions in the
Wireshark Generic Dissector (WSGD) format: `.wsgd` and `.fdesc` files.

Status: version 0.1.0 loads a description and checks it. It does not decode nor
encode messages yet: decoding comes with 0.2.0, and encoding with 0.3.0. Before
1.0.0, the API may change from one minor version to the next.

## Example

A description has a protocol file, here `greenhouse.wsgd`:

```text
PROTONAME          Greenhouse sensors
PROTOSHORTNAME     Greenhouse
PROTOABBREV        greenhouse
MSG_HEADER_TYPE    Header
MSG_ID_FIELD_NAME  kind
MSG_TITLE          kind
MSG_MAIN_TYPE      Message(kind)

PROTO_TYPE_DEFINITIONS
include greenhouse.fdesc;
```

and at least one format file, here `greenhouse.fdesc`, in the same folder:

```text
byte_order big_endian;

enum8 Kind { climate 1  door 2 }

struct Header { Kind kind; uint8 sensor; }

struct Climate
{
  Header header;
  int16{q=0.1} temperature;
  uint16{q=0.1:ns=65535} humidity;
}

struct Door { Header header; bool8 open; }

switch Message
{
  case Kind::climate : Climate "";
  case Kind::door    : Door "";
}
```

This code loads the description and lists what the library has to say about it. The
types come from the packages `io.github.fsoaidev.wsgdcodec.api` and
`io.github.fsoaidev.wsgdcodec.api.diagnostic`:

```java
static List<String> check(Path protocolFile) {
    List<String> lines = new ArrayList<>();
    try {
        WsgdCodec codec = WsgdCodec.load(protocolFile);
        lines.add("Loaded: " + codec.protocol().name());
        for (Diagnostic one : codec.loadDiagnostics().kept()) {
            lines.add(one.level() + " " + one.code() + ": " + one.text());
        }
    } catch (DescriptionException e) {
        // The place is empty when the protocol file itself cannot be read.
        String place = e.location().map(at -> at.file() + ":" + at.line() + ":" + at.column() + ": ").orElse("");
        lines.add(place + e.code() + ": " + e.getMessage());
    }
    return lines;
}
```

Result:

```text
Loaded: Greenhouse sensors
INFO IGNORED_CONSTRUCT: 'MSG_TITLE' has no effect in this library
```

`MSG_TITLE` only concerns the display in Wireshark, hence the diagnostic. With
`uint61` in place of `uint16` for the humidity, the result would be
`greenhouse.fdesc:11:3: UNDEFINED_NAME: type 'uint61' is not defined`.

A loaded description never changes, and threads can share it. The contracts are
in the [public API](docs/api/public-api.md).

## Installation

JDK 25 is needed. The library is not on Maven Central yet. From a copy of this
repository at the tag `0.1.0`, `./mvnw install` puts it in the local Maven
repository. Then:

```xml
<dependency>
    <groupId>io.github.fsoaidev</groupId>
    <artifactId>wsgd-codec</artifactId>
    <version>0.1.0</version>
</dependency>
```

## Limits of use

`wsgd-codec` is not intended for critical use. It is neither designed nor
qualified for cases where an error could put people in danger. Integrators must
carry out their own safety analysis.

## Documentation

- [Context, stakeholders and actors](docs/requirements/context.md)
- [Glossary](docs/requirements/glossary.md)
- [Functional requirements](docs/requirements/functional-requirements.md)
- [Quality requirements](docs/requirements/quality-requirements.md)
- [Traceability matrix](docs/requirements/traceability-matrix.md)
- [Construct matrix](docs/requirements/construct-matrix.md)
- [Language ambiguities](docs/requirements/language-ambiguities.md)
- [Threat model](docs/security/threat-model.md)
- [Architecture](docs/architecture/README.md)
- [Architecture decisions](docs/adr/README.md)
- [Public API](docs/api/public-api.md)

## Build

With JDK 25: `./mvnw clean verify`. See [CONTRIBUTING.md](CONTRIBUTING.md), and
[SECURITY.md](SECURITY.md) to report a vulnerability.

## Relation to WSGD

This is an independent project. It is based on the public WSGD documentation
alone and reuses neither the code nor the examples of WSGD.

## License

[Apache License 2.0](LICENSE).
