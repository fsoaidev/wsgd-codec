# Functional requirements

Status: accepted. Version: 0.3.0.

## 1. Conventions

- Identifiers are stable. A removed requirement keeps its number, marked as
  withdrawn.
- "Shall" states a binding requirement. Terms are those of the
  [glossary](glossary.md).
- **Source** refers to: `Dn`, a project owner decision, recorded in `docs/adr`;
  `W-xx` and `F-xx`, rows of the [construct matrix](construct-matrix.md);
  `EXC-xx`, its exclusions; `AMB-xx`, the
  [language ambiguities](language-ambiguities.md); `SRC-xx` and `G-xx`, the
  [context](context.md).
- **Priority** is MoSCoW, for version 1.0.0.
- "Error" means that the operation stops and reports the cause. It never means
  an unexpected exception.

Quality requirements are in [quality requirements](quality-requirements.md).

## 2. Loading a description

| ID | Requirement | Rationale | Source | Priority | Acceptance criterion |
|---|---|---|---|---|---|
| FR-DSC-001 | The library shall load a description from a protocol file and the format files it includes. | Entry point of every use | G-01, W-01, W-19, F-36, AMB-18 | Must | A description made of one `.wsgd` and two included `.fdesc` files loads, and types from both files are usable. A file of a subfolder includes its neighbour by its name alone. |
| FR-DSC-002 | The library shall parse every construct of the matrix. | Existing descriptions load unchanged | G-01, D6 | Must | One test per matrix row loads a description that uses the construct, without an error. |
| FR-DSC-003 | If the text breaks the grammar, loading shall fail with an error that gives file, line and column. | Authors need to find the fault | G-06 | Must | For each invalid sample, the reported location is that of the first faulty token. |
| FR-DSC-004 | If a type, field, function or header member used by the description is not defined, or cannot be reached from the place that names it, or if a type, a constant or a function is defined twice, loading shall fail with a located error. | Detect faults before any message is processed | G-06, W-06, W-07, F-31, SRC-01, SRC-02 | Must | Each kind of fault has a sample that fails at load with its own error code. |
| FR-DSC-005 | When a construct is marked Skip, the library shall accept it, give it no effect, and emit the diagnostic level stated by the matrix or by its exclusion. | An ignored keyword must not go unnoticed | D6, D11, EXC-01, EXC-02, EXC-03, EXC-04, EXC-05, W-03, W-04, W-05, W-08, W-12, W-13, W-16, W-18, W-20, F-16, F-24, F-60, F-61, F-62, F-63 | Must | For each such row, decoding with and without the construct gives the same map, and one diagnostic of the expected level is present. |
| FR-DSC-006 | When a construct is marked Fail, the library shall load the description with a `WARNING`, and shall raise an error only when an operation reaches the construct. | A made-up value could select a wrong branch | D6, EXC-04, EXC-06, EXC-08, EXC-09, F-43, F-47, F-56, F-64 | Must | A message that avoids the construct is decoded; a message that reaches it gives an error naming the construct. |
| FR-DSC-007 | If an include refers to itself, directly or not, loading shall fail with a located error. | Loading must end | F-36 | Must | A cycle of two files is reported, with the include that closes it. |
| FR-DSC-008 | The library shall treat `hide` as having no effect on the field it precedes, and shall emit an `INFO` diagnostic. | Hidden data is still message data | D5, F-59 | Must | A hidden field is present in the decoded map and is encoded from the map. |
| FR-DSC-009 | The library shall give access to the protocol names stated by the description. | Lets an application identify a description | W-02 | Could | The three names are returned as written. |
| FR-DSC-010 | If a no-statement value is set on a type that is neither an integer, a float nor an enum, or does not fit its type, loading shall fail with a located error. On an enum, it shall have no effect. | Such a value could never match | F-13, AMB-07 | Must | `ns` on a text, and `ns=300` on a `uint8`, each fail. On an enum, `ns` gives a `WARNING`. |

## 3. Value map

| ID | Requirement | Rationale | Source | Priority | Acceptance criterion |
|---|---|---|---|---|---|
| FR-MAP-001 | The library shall identify each field by a key made of the names on its path, separated by dots. The only other key is `@id` (FR-MAP-009). | One predictable key per field | D2, D36, F-23 | Must | Field `size` of field `header` has the key `header.size`. The main message type adds no segment. |
| FR-MAP-002 | The library shall identify an array element by a zero-based index in brackets. | Elements must be told apart | D9, F-25 | Must | A structure array gives `items[0].id`; an array of integers gives `items[0]`. |
| FR-MAP-003 | The library shall give each occurrence of a field its own key, including unnamed fields and fields repeated by a loop. | A value must never overwrite another | F-30, F-33, F-34 | Must | A loop of three iterations gives three distinct keys per field, by the rules of [ADR 0015](../adr/0015-keys-of-unnamed-and-repeated-fields.md). |
| FR-MAP-004 | When a decoded raw value equals the no-statement value, the map shall contain the key with the value `null`. | "Not provided" differs from "not in the message" | D14, F-13 | Must | The key is present and its value is `null`. |
| FR-MAP-005 | When a field is not part of the message, the decoded map shall not contain its key. | Same reason | D14, F-32 | Must | Fields of a branch not taken have no key. |
| FR-MAP-006 | The decoded map shall list keys in the order in which fields are read, after `@id` if there is one. | Readable output and stable tests | G-02 | Should | Iterating over the map follows the message order. |
| FR-MAP-007 | The decoded map shall contain the variables of the message with their first value, but not the local variables of functions. | Descriptions compute useful values | F-39, SRC-03 | Must | A variable of a structure has a key; a variable of a function has none. |
| FR-MAP-008 | The library shall give each WSGD type one documented Java type. | Callers must not have to guess | G-02, F-02, F-04, F-05, F-06 | Must | For each basic type, the Java class of the decoded value is the one stated in [ADR 0012](../adr/0012-java-types.md). |
| FR-MAP-009 | When a single field of the header chooses the content of the message, the decoded map shall also give its value under the reserved key `@id`, in first position. The value shall be the one that a reader of the header alone gets, with the Java type of the field. This field shall keep its own key, with the same value. In the other cases, the map shall not contain `@id`. | One key names the message, whatever its structure | D36, W-07, W-14, W-15 | Must | By the rules of [ADR 0032](../adr/0032-reserved-identifier-key.md): two messages whose headers have different names both give `@id`. A main type that is not a switch, or whose choice uses several fields, gives none. With `M(kind & 15)`, `@id` is the value of `kind`. A `uint16` identifier placed before a command `byte_order` has the same value under both keys. Loading refuses a name that holds `@`. |

## 4. Decoding

| ID | Requirement | Rationale | Source | Priority | Acceptance criterion |
|---|---|---|---|---|---|
| FR-DEC-001 | The library shall decode one message, from the current position of a `ByteBuffer`, into a value map. | Core function | D2, G-02 | Must | A reference message gives the expected map. |
| FR-DEC-002 | The library shall decode every basic type of the matrix, at any bit position the language allows. | Core function | F-02 to F-11, AMB-02, AMB-03, AMB-04 | Must | Reference vectors cover each type, its limits, and positions that are not whole bytes. A boolean that is neither 0 nor 1 is true, with a `WARNING`. A text without its zero byte ends with the message, with a `WARNING`. |
| FR-DEC-003 | The library shall apply the byte order given for the field, or else the one in effect at this point of the message: the last one met while processing it, or the one that applies at its start. A command shall never apply to what comes before it. The order given for a type shall not change the one in effect. | Core function | D8, F-18, F-37, AMB-04, AMB-10, AMB-30 | Must | The same bytes give the two expected values for each multi-byte type. A message with a little endian header and a big endian body gives the expected values, and so does the next message. Without any order, little endian applies, with a `WARNING`. |
| FR-DEC-004 | The library shall read the header to obtain the message identifier, then apply the main message type from the start of the message. The fields of the header shall have the same values in both readings. | The main type often depends on the header | W-06, W-07, W-14, SRC-06 | Must | Header fields appear once in the map, for each of the three forms of main type. A field of several bytes, placed in the header before a command `byte_order`, has the value of the first reading, by the rules of [ADR 0006](../adr/0006-byte-order.md). |
| FR-DEC-005 | Where a description has one main type per direction, the library shall use the direction given by the caller, and shall raise an error if none is given. | One identifier may have two meanings | W-15, AMB-01 | Should | The same bytes give two different maps for the two directions. |
| FR-DEC-006 | The library shall take the end of the message from the total length if there is one, otherwise from the buffer limit, and shall keep open-ended content before the trailer. | Needed by open-ended content | W-09, W-11, F-11, F-27 | Must | `raw(*)` followed by a trailer leaves the trailer bytes to the trailer. |
| FR-DEC-007 | The library shall compare the raw value with the no-statement value before any transformation. | Meaning given by the documentation | D13, F-13 | Must | With a quantum of 0.1 and `ns=65535`, bytes `FF FF` give `null`. |
| FR-DEC-008 | The library shall apply quantum and offset, or the transformation expression, to other values. | Core function | F-14, F-15 | Must | Results match hand-computed values within the precision of the target type. |
| FR-DEC-009 | When a decoded value is outside all its ranges, the library shall keep the value and emit a `WARNING`. | Real messages may be wrong and still need reading | F-17, AMB-08, SRC-04 | Must | The value is in the map and the diagnostic gives the key and the ranges, for an enum too. |
| FR-DEC-010 | When a value is not a member of its enum, the library shall return the number and emit a `WARNING`. | Same reason | F-20, F-21 | Must | An undeclared number is in the map, with its diagnostic. |
| FR-DEC-011 | The library shall read a bitfield as one unit in the current byte order, then assign its members from the lowest bits up. | Meaning given by the documentation | F-22, SRC-07 | Must | Reference vectors for 8, 16, 24 and 32 bits match in both byte orders. |
| FR-DEC-012 | The library shall decode arrays whose size is fixed, computed or open-ended. | Core function | F-25, F-26, F-27 | Must | Vectors cover zero, one and many elements; `[+]` with no element is an error. |
| FR-DEC-013 | The library shall decode only the content selected by `if`, `switch` and `switch_expr`. | Core function | F-28, F-29, F-32, AMB-15 | Must | Each branch, the default, and the absence of a match (AMB-15) have a vector. |
| FR-DEC-014 | The library shall run `while`, `do`, `loop_size_bytes` and `loop_size_bits` loops, with `continue` and `break`. | Core function | F-33, F-34, F-35 | Should | Vectors cover zero, one and many iterations, and each jump. |
| FR-DEC-015 | The library shall evaluate expressions, by the rules of [ADR 0028](../adr/0028-expressions.md), constants, variables, `set`, functions and built-in functions as the matrix states, each with the priority of its row. | Conditions and sizes depend on them | F-39 to F-42, F-44 to F-46, F-48 to F-51, AMB-11, AMB-12, AMB-16 | Must | A table of expressions gives the expected results. `set` changes later expressions, not the map. |
| FR-DEC-016 | The library shall keep global data for the duration of one message. | One call handles one message | W-17, SRC-09 | Should | Two successive calls start with the same initial global values. |
| FR-DEC-017 | The library shall apply position commands, within the bounds of the message. | Some formats read data twice | F-53, F-54 | Should | A backward jump rereads data; a jump out of the message is an error. |
| FR-DEC-018 | The library shall return the bytes of a sub-protocol as raw data. | The application may decode them | EXC-05, W-16, F-65 | Should | `subproto(4)` gives four bytes, and the next field is read after them. |
| FR-DEC-019 | The library shall decode through the Base64, UTF-8 and UTF-16 decoders, decoder functions of the description, and internal frames. | Completeness | F-55, F-57, F-58, AMB-13 | Could | Vectors cover each built-in decoder and one decoder function. |
| FR-DEC-020 | If the message ends before a field is complete, decoding shall fail with an error that gives the key and the bit offset. | Fault finding | G-06, SRC-04 | Must | Cutting a reference message at every byte always gives this error or a valid shorter message. |
| FR-DEC-021 | When bytes remain in the message after decoding, the library shall emit a `WARNING` that gives their number. | They may reveal a wrong description | AMB-14 | Must | Two extra bytes inside the total length give one diagnostic. |
| FR-DEC-022 | After success, the library shall set the buffer position to the end of the message; after an error, to its initial value. It shall not change the limit, the byte order or the content. | Lets the application decode the next message | SRC-03 | Must | Two messages in one buffer are decoded by two calls. |
| FR-DEC-023 | When discarded bits are not 0, the library shall emit an `INFO` diagnostic. | Tells the caller that a round trip will differ | F-01, F-12, F-08, F-22, G-04 | Should | A non-zero `spare` byte gives one diagnostic with its offset. |
| FR-DEC-024 | When the header length is stated and differs from the header actually read, the library shall emit a `WARNING`. | Reveals a wrong description | W-10 | Should | A stated length of 14 with a header of 11 bytes gives the diagnostic. |
| FR-DEC-025 | The library shall handle an alias as its original type, with the specifications of both. | Aliases carry units and ranges | F-19, AMB-07, AMB-09 | Must | An alias of an alias with a quantum, then a range, gives the same result as the full type written in the field. If both have ranges, those of the alias apply, with a `WARNING`. |
| FR-DEC-026 | If an expression has no result, the operation that needs it shall fail with an error that gives its place. If the expression uses only constants, loading shall fail. | A made-up result could select a wrong branch | D29, F-44, AMB-43, AMB-44 | Must | A division by zero gives the error when it is reached, and at load for a constant; the part of an expression that is not needed gives none. |
| FR-DEC-027 | If the first value given to a variable, or the value given to a constant, does not fit its type, the library shall fail with a located error. | Silent changes corrupt results | F-39, F-40, F-41, AMB-47 | Must | 300 for a `uint8`, and 2.5 for an integer, each fail. The same values given by `set` are accepted. |

## 5. Encoding

| ID | Requirement | Rationale | Source | Priority | Acceptance criterion |
|---|---|---|---|---|---|
| FR-ENC-001 | The library shall encode one message from a value map into a `ByteBuffer`, from its current position. | Core function | D2, G-03, AMB-06, AMB-30 | Must | A reference map gives the expected bytes, also when the byte order changes within the message. A `string_nl` ends with a single line feed. |
| FR-ENC-002 | When a field other than a length, or than an identifier required by FR-ENC-022, is missing from the map or is `null`, the library shall write its no-statement value if it has one, otherwise raw 0. | Partial maps must be usable | D4, D14, F-13 | Must | Both forms of absence give the same bytes, for a field with and without `ns`. |
| FR-ENC-003 | The library shall write a no-statement value raw, without transformation or range check, in the byte order of the field. | It is defined on raw values | D13, F-13 | Must | With a quantum of 0.1 and `ns=65535`, `null` gives `FF FF`. |
| FR-ENC-004 | When only one value is possible for a length, the library shall write that value, and shall emit a `WARNING` if the map gives another. This never applies to a length that is also the message identifier: the value of `@id` is kept, or encoding fails. When a total length is constant, the library shall complete a shorter content with bytes at 0, with a `WARNING`, and shall refuse a longer one. | Callers should not compute lengths | D3, D10, W-09, F-26, F-34 | Must | Omitting the length gives the right bytes; a wrong length gives the same bytes and a diagnostic. |
| FR-ENC-005 | When several values are possible for a length, the library shall write the value of the map if it is consistent with the content. When a total length is a sum of several fields, and the map gives all of them but one, a single value is possible for this one. | The original value cannot be recovered | D10, F-26 | Must | For a size of `f > 7 ? 5 : 2` and 5 elements, `f = 9` is kept. |
| FR-ENC-006 | When several values are possible for a length and the map gives none, or an inconsistent one, encoding shall fail. | Never guess a length | D15 | Must | Same case: no `f`, `f` at `null`, and `f = 3` each give an error that names the key. |
| FR-ENC-007 | If a length depends on an expression that the library cannot invert, it shall accept a consistent value from the map, and shall otherwise fail. | Same reason | D10, D15, F-44 | Must | An expression outside the supported forms gives an error that names it. |
| FR-ENC-008 | The library shall write the raw value whose decoded value is nearest to the value of the map. Between two raw integers at the same distance, it shall take the even one. | Undo the transformation | F-14, F-15 | Must | For every raw value of an 8-bit field with a quantum and an offset, decoding then encoding gives it back. |
| FR-ENC-009 | If a value does not fit its type, or if a reader would get another value in its place, encoding shall fail. This covers a value written as the no-statement value, a text that holds its own end mark, and a character outside the charset. | Silent changes corrupt messages | F-02 to F-10, F-22 | Must | One below the minimum and one above the maximum of each type give an error that names the key. With a quantum of 0.1 and `ns=65535`, 6553.5 gives the same error. |
| FR-ENC-010 | If the value that a reader will get, once rounded for the field, is outside all its ranges, encoding shall fail. | Do not produce invalid messages | F-17 | Must | A value out of range gives an error; a no-statement value does not. |
| FR-ENC-011 | If a value has the wrong Java type, or names an unknown enum member, encoding shall fail. An integer that no member of the enum has shall be written, with a `WARNING`. | The map is untrusted | F-20, IF-04 | Must | Each wrong type gives an error that names the key, and the expected and actual types. |
| FR-ENC-012 | When the map holds a key that matches no field of the message, the library shall emit a `WARNING` that names it. | Reveals typing mistakes | G-06 | Must | A misspelt key gives one diagnostic. |
| FR-ENC-013 | The library shall recompute variables and shall ignore their values in the map, without a diagnostic. | A decoded map can be encoded as it is | F-39, SRC-03 | Must | Changing a variable in the map does not change the bytes. |
| FR-ENC-014 | The library shall select branches from the values it writes, including defaults and computed lengths. | The message must decode the same way | F-28, F-29, F-32 | Must | Decoding the encoded message takes the same branches. |
| FR-ENC-015 | The library shall write skipped, padding and undeclared bits as 0. | Predictable output | F-01, F-12, F-08, F-22, F-54 | Must | The bits are 0 even if the buffer held other data. |
| FR-ENC-016 | The number of elements of an open-ended or computed array shall be the highest index in the map plus one; missing elements inside it take their default values. | The map is flat and has no size | D9, F-26, F-27 | Must | Keys `a[0]` and `a[2]` give three elements. |
| FR-ENC-017 | If two writes give different values to the same bits, encoding shall fail. | A silent overwrite corrupts messages | F-53, F-54 | Should | A backward jump followed by a different value gives an error with the bit offset. |
| FR-ENC-018 | If encoding reaches a decoder, an internal frame, or a function that reads message data, it shall fail. | The inverse is unknown | EXC-07, F-46, F-55, F-57, F-58 | Must | The error names the construct. |
| FR-ENC-019 | If the buffer has not enough room, encoding shall fail and restore the buffer position. | The application can retry with a larger buffer | IF-05 | Must | For every size below the need, the error gives the key and the position is unchanged. |
| FR-ENC-020 | Encoding a decoded map shall give the same bytes when every construct of the message meets its invertibility condition, and when decoding reported no value outside its ranges. | Consistency of both directions | G-04 | Must | Property test over generated descriptions and messages. |
| FR-ENC-021 | When a raw 0 written for a missing value is outside the ranges of the field, or is not a member of its enum, the library shall emit a `WARNING`. | The caller must know that the message breaks a rule | D4, F-17, F-20 | Must | A missing field with a minimum of 5 is written as 0, with one diagnostic that gives its key. |
| FR-ENC-022 | When a single field of the header chooses the content of the message, the library shall choose this content from the value of the key `@id` alone, and shall write this field from it. Encoding shall fail if `@id` is missing or `null`, if no case suits, if the map gives another identifier under the key of the field, or if a reader of the message would not find the same identifier. If the main type is a switch, and no field of the header or several of them choose the content, encoding shall fail. | Never choose a message by accident, never interpret the map | D4, D36, W-07, W-14, W-15 | Must | By the rules of [ADR 0032](../adr/0032-reserved-identifier-key.md), the failure is `IDENTIFIER_REQUIRED`, `NO_MATCHING_CASE` if no case suits, or `UNSUPPORTED_CONSTRUCT` if several fields choose the content. No message needs the identifier under another key than `@id`, and a decoded map is encoded without a diagnostic about the field. If the main type is not a switch, `@id` gives `UNUSED_KEY`. |
| FR-ENC-023 | The library shall run a loop as long as its condition holds for the values that it writes. A loop with a size shall end exactly at this size, unless `break` leaves it, or encoding shall fail. | A reader must find the same iterations | F-33, F-34, F-35, AMB-50 | Should | Zero, one and many iterations are encoded, then decoded with the same number. |

## 6. Diagnostics and errors

| ID | Requirement | Rationale | Source | Priority | Acceptance criterion |
|---|---|---|---|---|---|
| FR-DIA-001 | Each diagnostic shall have a level (`INFO` or `WARNING`), a stable code and a text and, when known, a location, a key and an offset. | Programs need codes, people need text | D11, G-06 | Must | Every code is documented and covered by a test. |
| FR-DIA-002 | The library shall return the diagnostics of an operation to its caller, in the order in which they arise. | No hidden channel | G-06 | Must | Diagnostics are available without any logging set-up. |
| FR-DIA-003 | Each error shall have a stable code and a text and, when known, a location, a key and an offset. | Same reason | G-06 | Must | Every code is documented and covered by a test. |
| FR-DIA-004 | When an operation fails, the diagnostics emitted before the failure shall remain available. | They often explain the failure | G-06 | Must | A failure that follows a `WARNING` gives access to both. |

## 7. Configuration

| ID | Requirement | Rationale | Source | Priority | Acceptance criterion |
|---|---|---|---|---|---|
| FR-CFG-001 | The caller shall be able to set the charset of strings; the default shall be ISO-8859-1. | The language does not state it | AMB-05, F-07, F-08, F-09 | Must | The same bytes give two texts for two charsets. |
| FR-CFG-002 | The caller shall be able to set each limit of QR-SEC-002. | Needs differ between applications | G-05 | Must | A lower limit makes a previously accepted input fail with the code of that limit. |
| FR-CFG-003 | The library shall refuse `getenv`, unless the caller has allowed the requested name. | Avoid leaking secrets | EXC-09, F-52 | Must | By default, any name gives an error; an allowed name gives its value. |
| FR-CFG-004 | The library shall emit a `WARNING` when a description depends on the machine it runs on. | Results would differ between machines | F-38, F-42 | Could | `as_host` and `system::os` each give the diagnostic. |
| FR-CFG-005 | The caller shall be able to set the charset of description files; the default shall be ISO-8859-1. Bytes that do not suit it shall be replaced, with a `WARNING`. | Older files may use another charset, often only in comments | AMB-17, IF-02 | Should | A file with an accent in ISO-8859-1 in a comment loads with one diagnostic if the caller chooses UTF-8, and with none by default. |
