# Glossary

Status: accepted. Version: 0.0.1.

One term has one meaning across requirements, architecture, API and code.
Synonyms to avoid are listed where confusion is likely.

## 1. Descriptions

| Term | Definition |
|---|---|
| Description | A `.wsgd` file together with every `.fdesc` file it includes. |
| Protocol file | The `.wsgd` file. It names the header type, the message identifier, the total length and the main message type. |
| Format file | A `.fdesc` file. It defines data types and commands. |
| Construct | Any element of the description language: type, specification, command, function or parameter. |
| Command | A construct that acts during decoding instead of describing data, such as `set` or `print`. |
| Specification | An attribute in braces attached to a type, such as `{ns=...}` or `{min=...}`. |
| Ignored keyword | A valid keyword that has no purpose in the library. It is accepted, has no effect, and produces a diagnostic. |

## 2. Data types

| Term | Definition |
|---|---|
| Basic type | A type built into the language: integer, float, boolean, character, string or raw bytes. |
| Alias | A new name for an existing type, with optional specifications. |
| Enum | A named set of integer values stored on a given number of bits. |
| Bitfield | A group of members packed into 8, 16, 24 or 32 bits, listed from the lowest bits up. |
| Struct | An ordered sequence of fields and commands. |
| Switch | A choice of content driven by the value of a field or by conditions. |
| Array | A repetition of one type. Its size is fixed, computed, or open up to the end of the message. |
| Variable | A named value computed by the description. It has no bytes of its own in the message. |

## 3. Messages

| Term | Definition |
|---|---|
| Message | One complete unit of data laid out as the description states. |
| Main message type | The entry point of decoding: the type applied from the first byte of the message. It covers the whole message, header included. It can be a switch on the message identifier, a struct, or the header type alone. When the message direction matters, there is one per direction. |
| Header | The first part of every message. It holds the message identifier. |
| Trailer | An optional last part of constant length, after content that extends to the end of the message. |
| Message identifier | The header field whose value selects the message type. The value map gives it under the reserved key `@id`, besides the key of the field. |
| Message direction | The side that sent the message. It matters when one identifier has two meanings. |
| Field | A named piece of data that occupies bits in the message. |
| Unnamed field | A field declared with an empty name (`""`). |
| Length field | A field whose value sets the size of other data: a byte count or an element count. |
| Byte order | The order of the bytes of a multi-byte value: big endian or little endian. It never means the order of bits. |

## 4. Values

| Term | Definition |
|---|---|
| Raw value | The value read from the bytes once byte order is applied, before any transformation. The WSGD documentation calls it the read value. |
| Transformation | The calculation that turns a raw value into a decoded value, such as a quantum and an offset. |
| Decoded value | The value given to the caller, after transformation. Avoid: "physical value". |
| No-statement value | The raw value, set by `{ns=...}`, that means "not provided". It is compared before transformation and written without transformation or `min`/`max` check. Byte order still applies. |
| Default value | The value encoded when the map gives none: the no-statement value if there is one, otherwise raw 0. It never applies to a length field (see computed length), nor to a message identifier that selects the main type. |
| Constraint | One or more ranges, set by `min` and `max`, that the decoded value must respect. When several ranges are given, the value must fall in at least one. |

## 5. Value map

| Term | Definition |
|---|---|
| Value map | The flat map from keys to values that decoding returns and encoding reads. |
| Key | The path of a field, with names separated by dots: `header.size`. An unnamed field adds nothing to the path. A name met again at the same place, outside a loop, is followed by `#2`, `#3` and so on: `point#2.x`. |
| Reserved key | A key that starts with `@`, which no field can have. The only one is `@id`: see message identifier. |
| Indexed key | A key with a zero-based position in brackets: `items[0].id`, or `items[0]` when the element is a single value. In a loop, the position is the number of the iteration. |
| Null entry | A key that is present with the value `null`. In a decoded map: the field was in the message and held its no-statement value. |
| Missing key | A key that is not in the map. In a decoded map: the field was not in the message, for example in a branch not taken. |

When encoding, a null entry and a missing key are handled the same way: a field
that belongs to the message takes its default value.

## 6. Processing

| Term | Definition |
|---|---|
| Decode | Read a message from a buffer and return a value map. Avoid: "dissect", "parse". |
| Encode | Write a message to a buffer from a value map. Avoid: "serialize". |
| Parse | Read the text of a description. Never used for messages. |
| Invertible | Said of an expression or construct for which encoding can recover the one value that decoding needs. |
| Computed length | A length field value worked out by the library. If only one value is possible, it is used, and a different value in the map is reported as a warning. If several are possible, the value in the map is kept when it is consistent. If it is missing or inconsistent, encoding fails: neither the no-statement value nor 0 is used. |
| Round trip | Decoding a message, encoding the result, and comparing the bytes. |
| Limit | A configurable maximum that protects memory or time. |

## 7. Reporting

| Term | Definition |
|---|---|
| Diagnostic | A message about a description or an operation that does not stop it. It has a level, a code and, when known, a location. |
| `INFO` | Diagnostic level for an ignored keyword that cannot change the result. |
| `WARNING` | Diagnostic level for anything that may make the rest of the result wrong or differ from what the caller gave. |
| Error | A failure that stops the current operation. |
| Location | The file, line and column of a construct in a description. |
