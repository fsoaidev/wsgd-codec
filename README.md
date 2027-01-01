# wsgd-codec

A Java library that decodes and encodes binary messages from descriptions in the
Wireshark Generic Dissector (WSGD) format: `.wsgd` and `.fdesc` files.

Status: version 0.4.0 decodes and encodes messages with variables, conditions and
loops. Before 1.0.0, the API may change from one minor version to the next. The
[changelog](CHANGELOG.md) lists what differs from version 0.3.0: some values change.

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
enum8 Kind { climate 1  door 2 }

struct Header
{
  byte_order big_endian;
  Kind kind;
  uint8 sensor;
}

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

The order set in the header stays in effect for the rest of the message. The library follows
the behaviour of WSGD in Wireshark, down to its default byte order, which is little endian.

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
`greenhouse.fdesc:14:3: UNDEFINED_NAME: type 'uint61' is not defined`.

### Decoding

This code decodes a message with the same description:

```java
static List<String> decode(Path protocolFile, String hexadecimal) {
    WsgdCodec codec = WsgdCodec.load(protocolFile);
    ByteBuffer message = ByteBuffer.wrap(HexFormat.ofDelimiter(" ").parseHex(hexadecimal));
    List<String> lines = new ArrayList<>();
    try {
        DecodeResult result = codec.decode(message);
        result.values().forEach((key, value) -> lines.add(key + " = " + value));
        for (Diagnostic one : result.diagnostics().kept()) {
            lines.add(one.level() + " " + one.code() + " " + one.key().orElse("") + ": " + one.text());
        }
    } catch (DecodeException e) {
        lines.add(e.code() + " " + e.key().orElse("") + ": " + e.getMessage());
    }
    return lines;
}
```

Result for the message `01 05 00 eb ff ff`:

```text
@id = climate
header.kind = climate
header.sensor = 5
temperature = 23.5
humidity = null
```

The key `@id` names the message, whatever its content: it holds the field of the header that
chooses this content, here `kind`. The two bytes `00 eb` are 235, multiplied by 0.1. The humidity is `null` because
its two bytes hold the value 65535, which means "not provided" (`ns`).

Result for `02 05 03 00`, whose door sensor is unusual and which is one byte too
long:

```text
@id = door
header.kind = door
header.sensor = 5
open = true
WARNING UNUSUAL_BOOLEAN open: the boolean is neither 0 nor 1: it is taken as true
WARNING REMAINING_BYTES : bytes remain after the content of the message: 1
```

Decoding is tolerant: check the diagnostics before you rely on a value. A message
that is too short, such as `01 05 00`, gives an error instead:
`TRUNCATED_MESSAGE temperature: the message ends too early: 16 bits needed, 8 bits left`.

### Encoding

This code encodes a map with the same description:

```java
static List<String> encode(Path protocolFile, Map<String, ?> values) {
    WsgdCodec codec = WsgdCodec.load(protocolFile);
    ByteBuffer message = ByteBuffer.allocate(64);
    List<String> lines = new ArrayList<>();
    try {
        EncodeResult result = codec.encode(values, message);
        lines.add(HexFormat.ofDelimiter(" ").formatHex(message.array(), 0, result.writtenBytes()));
        for (Diagnostic one : result.diagnostics().kept()) {
            lines.add(one.level() + " " + one.code() + " " + one.key().orElse("") + ": " + one.text());
        }
    } catch (EncodeException e) {
        lines.add(e.code() + " " + e.key().orElse("") + ": " + e.getMessage());
    }
    return lines;
}
```

The keys and the types are those that decoding gives. The key `@id` chooses the message, and
the library also writes it in the header. Result for the map
`{@id=climate, header.sensor=5, temperature=23.5}`:

```text
01 05 00 eb ff ff
```

This is the first message of the previous section, to the byte. The humidity is not in
the map, so its no-statement value is written. A field without such a value is written
as 0. A mistake in a key gives a warning, as in
`{@id=climate, header.sensor=5, temprature=23.5}`:

```text
01 05 00 00 ff ff
WARNING UNUSED_KEY temprature: the key 'temprature' matches no field of the message
```

The library never guesses which message to write. Without `@id`, the result is
`IDENTIFIER_REQUIRED @id: the map does not give the message identifier`. A decoded map can be
encoded as it is: it also has `header.kind`, which must then hold the same identifier.

Lengths are computed from the content: the total length of the message, and the sizes of arrays, texts, raw
data and loops. Leave them out of the map. A wrong one is replaced, with the `WARNING` `LENGTH_REPLACED`.
If several values suit, the library does not guess: `LENGTH_REQUIRED` names the key to give.

A loaded description never changes, and threads can share it. The contracts are
in the [public API](docs/api/public-api.md).

### Conditions, variables and loops

A field inside a loop has the number of the iteration in its key: `sample[0]`, then
`sample[1]`. A variable (`var`) has a key too, with its first value. When encoding, it is
calculated again: its value in the map has no effect.

When encoding, the values that are written choose the branches and end the loops, as a
reader will do. A field of a branch that is not taken gives the `WARNING` `UNUSED_KEY`. If
a condition uses a length before the content that it measures, the map must give this length.

### What this version does not handle yet

- Transformations with `tei` and `tef`
- Functions, position commands and decoders

Such a construct gives a `WARNING` when loading. An operation that reaches it fails
with the code `UNSUPPORTED_CONSTRUCT`: it never gives a wrong value or a wrong message.

## Installation

JDK 25 is needed. Maven Central has version 0.3.0:

```xml
<dependency>
    <groupId>io.github.fsoaidev</groupId>
    <artifactId>wsgd-codec</artifactId>
    <version>0.3.0</version>
</dependency>
```

With modules, add `requires io.github.fsoaidev.wsgdcodec;` to `module-info.java`. Each
file is signed.

The next version on Maven Central will be 1.0.0. The versions between them are
[on GitHub](https://github.com/fsoaidev/wsgd-codec/releases) only. From version 0.4.0, each
release has the library, with an attestation: a public statement, signed by GitHub, of the
tag from which it was built. Download the JAR, check it with the
[command line of GitHub](https://cli.github.com), then put it in the local Maven
repository of your machine:

```shell
gh attestation verify wsgd-codec-<version>.jar --repo fsoaidev/wsgd-codec --source-ref refs/tags/<version>
mvn install:install-file -Dfile=wsgd-codec-<version>.jar
```

Or build the library from its tag, which gives the same result:

```shell
git clone --branch <version> https://github.com/fsoaidev/wsgd-codec.git
cd wsgd-codec
./mvnw clean install -DskipTests
```

On Windows, use `mvnw.cmd`. In both cases, your project then finds the library with the same
dependency and the new version.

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
