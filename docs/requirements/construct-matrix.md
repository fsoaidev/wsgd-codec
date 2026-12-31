# Construct matrix

Status: accepted. Version: 0.4.0.

This matrix lists every construct found in the WSGD documentation and states
what the library does with it. Sources are listed in [context](context.md),
section 8. Open interpretations (`AMB-xx`) are in
[language ambiguities](language-ambiguities.md).

## 1. How to read the matrix

**Parsing.** Every construct below is parsed, whatever its priority. A known
construct never makes the library crash. This is a Must for all rows, so it has
no column.

**Decode and Encode**

| Value | Meaning |
|---|---|
| Full | Behaves as documented |
| Partial | Behaves as documented within the limits given in the note |
| Skip | Accepted, no effect, reported by a diagnostic |
| Fail | The description loads with a `WARNING`; the operation stops with an explicit error only if it reaches the construct |
| n/a | Nothing to do in this direction |

**Invertible**

| Value | Meaning |
|---|---|
| Yes | Encoding a decoded value always gives the same bits |
| Cond | True under the condition given in the note |
| No | Information is lost, or cannot be recovered |
| n/a | The construct holds no data |

**Priority** is MoSCoW for the behaviour: Must, Should, Could, Won't (for 1.0.0).
A `Won't` refers to an exclusion (`EXC-xx`) in section 4.

## 2. Protocol file (`.wsgd`)

| ID | Construct | Decode | Encode | Invertible | Priority | Note |
|---|---|---|---|---|---|---|
| W-01 | `#` comments | n/a | n/a | n/a | Must | Whole line or end of line |
| W-02 | `PROTONAME`, `PROTOSHORTNAME`, `PROTOABBREV` | n/a | n/a | n/a | Could | Exposed as information about the description. Uniqueness is not checked |
| W-03 | `PARENT_SUBFIELD`, `PARENT_SUBFIELD_VALUES`, `PARENT_SUBFIELD_RANGE` | Skip | Skip | n/a | Won't | EXC-01 |
| W-04 | `PARENT_HEURISTIC`, `HEURISTIC_FUNCTION` | Skip | Skip | n/a | Won't | EXC-01. The function is parsed, not run |
| W-05 | `ADD_FOR_DECODE_AS_TABLE` | Skip | Skip | n/a | Won't | EXC-01 |
| W-06 | `MSG_HEADER_TYPE` | Full | Full | Cond | Must | Read first to obtain the fields the main type needs. As invertible as its fields |
| W-07 | `MSG_ID_FIELD_NAME` | Full | Full | Yes | Must | Must belong to the header. The key `@id` holds the field that the main type uses, normally this one ([ADR 0032](../adr/0032-reserved-identifier-key.md)) |
| W-08 | `MSG_TITLE`, `MSG_SUMMARY_SUBSIDIARY_FIELD_NAMES` | Skip | Skip | n/a | Won't | EXC-02 |
| W-09 | `MSG_TOTAL_LENGTH` | Full | Partial | Cond | Must | Field or expression. Encoding needs an invertible expression, or a consistent value in the map. [ADR 0033](../adr/0033-sizes-from-the-content.md). Lossless if the content fills the length |
| W-10 | `MSG_HEADER_LENGTH` | Full | Full | n/a | Should | Constant. Checked against the header actually read or written |
| W-11 | `MSG_TRAILER_LENGTH` | Full | Full | n/a | Should | Constant. Bounds open-ended content, inside structures too. AMB-69 |
| W-12 | `PACKET_CONTAINS_ONLY_COMPLETE_MSG`, `PACKET_CONTAINS_ONLY_1_MSG` | Skip | Skip | n/a | Won't | EXC-01 |
| W-13 | `MANAGE_WIRESHARK_PINFO` | Skip | Skip | n/a | Won't | EXC-04. `WARNING` at load; the setting itself never stops an operation |
| W-14 | `MSG_MAIN_TYPE` | Full | Partial | Cond | Must | Entry point: switch with parameter, struct, or header type. A choice that uses no field of the header, or several, cannot be encoded. As invertible as its content. AMB-14 |
| W-15 | `MSG_FROM_MAIN_TYPE`, `MSG_TO_MAIN_TYPE` | Full | Partial | Cond | Should | As W-14. The caller gives the message direction. AMB-01 |
| W-16 | `SUBFIELD`, with or without `from` | Skip | Skip | n/a | Won't | EXC-05. `INFO` at load |
| W-17 | `GLOBAL_DATA_TYPE` and the `global.` prefix | Full | Full | n/a | Should | One instance per message (AMB-51). Variables, and structures of variables (AMB-67) |
| W-18 | `STATISTICS` | Skip | Skip | n/a | Won't | EXC-02 |
| W-19 | `PROTO_TYPE_DEFINITIONS` | n/a | n/a | n/a | Must | Starts the type definitions, at the end of the file |
| W-20 | `DEBUG` | Skip | Skip | n/a | Won't | EXC-02 |

## 3. Format file (`.fdesc`)

### 3.1 Basic types

| ID | Construct | Decode | Encode | Invertible | Priority | Note |
|---|---|---|---|---|---|---|
| F-01 | `spare` | Full | Full | Cond | Must | Not in the map; written as 0. Lossless only if the byte was 0 |
| F-02 | `char`, `schar`, `uchar` | Full | Full | Yes | Must | AMB-02 for the Java value |
| F-03 | `bool1`, `bool8`, `bool16`, `bool32` | Full | Full | Cond | Must | Lossless for 0 and 1. AMB-03 for other values |
| F-04 | `int2` to `int32`, `int40`, `int48`, `int64` | Full | Full | Yes | Must | AMB-04 for widths that are not whole bytes |
| F-05 | `uint1` to `uint32`, `uint40`, `uint48` | Full | Full | Yes | Must | No `uint64` in the language |
| F-06 | `float32`, `float64` | Full | Full | Cond | Must | Special NaN bit patterns may not be kept, nor the sign of a zero that has an offset |
| F-07 | `string` | Full | Full | Cond | Must | Ends at a zero byte. Lossless if the charset round-trips. AMB-05 |
| F-08 | `string(n)` | Full | Full | Cond | Must | Padded with zeros. Lossless if bytes after the first zero were 0. Too long: error. AMB-05 |
| F-09 | `string_nl`, `string_nl(n)` | Full | Partial | Cond | Should | The kind of line end is lost when decoded. AMB-06 |
| F-10 | `raw(n)` | Full | Full | Yes | Must | Bytes, on a byte boundary. Not usable in expressions |
| F-11 | `raw(*)` | Full | Full | Yes | Must | Up to the message end, less any trailer |
| F-12 | `padding_bits` | Full | Full | Cond | Must | Written as 0. Lossless only if the bits were 0 |

### 3.2 Specifications

| ID | Construct | Decode | Encode | Invertible | Priority | Note |
|---|---|---|---|---|---|---|
| F-13 | `{ns=...}` | Full | Full | Yes | Must | Raw value, compared before transformation. `null` in the map. On numbers and texts. AMB-07 |
| F-14 | `{q=...}`, `{o=...}` | Full | Partial | Cond | Must | Encoding divides, then rounds to the nearest raw value. Lossless while the decoded value has enough digits to tell two raw values apart. A zero quantum is an error at load |
| F-15 | `{tei=...}`, `{tef=...}` | Full | Partial | Cond | Should | Encoding supports the expressions that one raw value can explain ([ADR 0034](../adr/0034-transformations-by-expression.md)). Otherwise: error |
| F-16 | `{d=...}`, `{de=...}` | Skip | Skip | n/a | Won't | EXC-02 |
| F-17 | `{min=...}`, `{max=...}`, repeated | Full | Full | n/a | Must | Applied to the decoded value, and to the one that a reader will get when encoding. A value out of range is decoded with a `WARNING`, but never encoded. Several bounds are tried in their order. AMB-08, AMB-39 |
| F-18 | `{byte_order=...}` | Full | Full | Yes | Must | Applies to one field |

### 3.3 Composite types

| ID | Construct | Decode | Encode | Invertible | Priority | Note |
|---|---|---|---|---|---|---|
| F-19 | `alias` | Full | Full | Yes | Must | Carries its specifications. AMB-07, AMB-09, AMB-34, AMB-64 |
| F-20 | `enumN`, value `-` | Full | Full | Yes | Must | Unknown value: number in the map and a `WARNING`. AMB-57, AMB-58, AMB-63, AMB-65 |
| F-21 | `enumN ... as`, `enumN ... expand` | Full | Full | Yes | Should | AMB-57, AMB-58 |
| F-22 | `bitfieldN` | Full | Full | Cond | Must | Byte order on the whole unit, then members from the lowest bits. AMB-38, AMB-66. Lossless if undeclared bits were 0 |
| F-23 | `struct`, named or inline | Full | Full | Cond | Must | As invertible as its content |
| F-24 | `print (...)` clause of a struct | Skip | Skip | n/a | Won't | EXC-02 |
| F-25 | Array of fixed size | Full | Full | Yes | Must | AMB-60 |
| F-26 | Array sized by a field or an expression | Full | Partial | Cond | Must | Computed length if one value is possible; otherwise the map value if consistent, else error |
| F-27 | `[*]`, `[+]` | Full | Full | Yes | Must | Needs the message end: total length or buffer limit. Last dimension only. AMB-68, AMB-69 |
| F-28 | `switch`, named or inline | Full | Full | Cond | Must | Integer, enum or string cases. AMB-56, AMB-62 |
| F-29 | `switch_expr`, named or inline | Full | Full | Cond | Should | Conditions evaluated on fields already known. AMB-56 |
| F-30 | Unnamed field (`""`) | Full | Full | Yes | Must | Key rule in [ADR 0015](../adr/0015-keys-of-unnamed-and-repeated-fields.md) |
| F-31 | Forward declarations | n/a | n/a | n/a | Must | |

### 3.4 Flow control

| ID | Construct | Decode | Encode | Invertible | Priority | Note |
|---|---|---|---|---|---|---|
| F-32 | `if`, `else` | Full | Full | Cond | Must | The condition must use values known at that point |
| F-33 | `while`, `do ... while` | Full | Full | Cond | Should | Iteration limit applies. Fields repeat under one name: key rule in [ADR 0015](../adr/0015-keys-of-unnamed-and-repeated-fields.md) |
| F-34 | `loop_size_bytes`, `loop_size_bits` | Full | Partial | Cond | Should | Computed as for arrays ([ADR 0033](../adr/0033-sizes-from-the-content.md)) |
| F-35 | `continue`, `break` | Full | Full | Cond | Should | As for the enclosing loop |

### 3.5 Declarations and expressions

| ID | Construct | Decode | Encode | Invertible | Priority | Note |
|---|---|---|---|---|---|---|
| F-36 | `include` | n/a | n/a | n/a | Must | Kept inside one root directory. Cycles are an error. AMB-18 |
| F-37 | `byte_order big_endian`, `little_endian` | Full | Full | Yes | Must | AMB-10 for the default, AMB-30 for the scope |
| F-38 | `byte_order as_host` | Full | Full | Yes | Could | Result depends on the machine: `WARNING` |
| F-39 | `var`, scalar or array | Full | Full | n/a | Must | In the decoded map; recomputed when encoding, never read from the map. AMB-47 to AMB-49 |
| F-40 | `set` | Full | Full | n/a | Must | Changes later expressions. The map keeps the value read from a field, and the first value of a variable |
| F-41 | `const` | Full | Full | n/a | Must | |
| F-42 | `system::os`, `system::bits`, `system::osbits` | Full | Full | n/a | Could | Result depends on the machine: `WARNING` |
| F-43 | `shark::` directory constants | Fail | Fail | n/a | Won't | EXC-09 |
| F-44 | Operators, `?:`, literals | Full | Full | Cond | Must | Rules in [ADR 0028](../adr/0028-expressions.md), invertible forms in [ADR 0018](../adr/0018-invertible-length-expressions.md). AMB-11, AMB-43 to AMB-46, AMB-55, AMB-61 |
| F-45 | Full and partial names | Full | Full | n/a | Must | The last match wins. AMB-12 |
| F-46 | `function`, `return`, `call` | Full | Partial | Cond | Should | Calculation: both directions. A function that reads message data: decoding only. Recursion limit applies |
| F-47 | `this_msg`, `nil` | Fail | Fail | n/a | Won't | EXC-08 |

### 3.6 Built-in functions

| ID | Construct | Decode | Encode | Invertible | Priority | Note |
|---|---|---|---|---|---|---|
| F-48 | `print(...)` used as an expression | Full | Full | No | Should | Returns text; not the command of F-60 |
| F-49 | `to_string`, `to_numeric`, `to_float`, `to_integer` | Full | Full | No | Should | A non-numeric text is an error |
| F-50 | `string.length`, `find`, `substr`, `erase`, `insert`, `replace`, `replace_all` | Full | Full | No | Should | |
| F-51 | `date.get_string_from_days`, `date.get_string_from_seconds` | Full | Full | No | Could | |
| F-52 | `getenv` | Fail | Fail | No | Could | Off by default; works only for names the host application allows. EXC-09 |

For this table, `Invertible` says whether a length can be recovered through the
function. The functions themselves run in both directions.

### 3.7 Positions, decoders and commands

| ID | Construct | Decode | Encode | Invertible | Priority | Note |
|---|---|---|---|---|---|---|
| F-53 | `save_position`, `goto_position` | Full | Partial | Cond | Should | Writing the same bits twice with different values is an error |
| F-54 | `move_position_bytes`, `move_position_bits` | Full | Partial | Cond | Should | As F-53. Skipped bits are written as 0 |
| F-55 | `decoder` with `decoder_base64`, `decoder_utf8`, `decoder_utf16be`, `decoder_utf16le` | Full | Fail | No | Could | EXC-07 |
| F-56 | `decoder_aes` | Fail | Fail | No | Won't | EXC-06 |
| F-57 | `decoder` with a function of the description; `{decoder=...}` on one type | Partial | Fail | No | Could | EXC-07. AMB-13. The braces may come before the size: `string{decoder=...}(n)` |
| F-58 | `internal_frame`, `frame_append_data`, `frame_append_hexa_data` | Partial | Fail | No | Could | EXC-07. AMB-13 |
| F-59 | `hide` | Skip | Skip | n/a | Must | The field itself is decoded and encoded normally |
| F-60 | `print`, `debug_print`, in every form | Skip | Skip | n/a | Won't | EXC-02 |
| F-61 | `output`, `chat`, `note`, `warning` | Skip | Skip | n/a | Won't | EXC-02 |
| F-62 | `error`, `fatal` | Skip | Skip | n/a | Won't | EXC-03, with a `WARNING` when reached |
| F-63 | `check_eof_distance_bytes`, `check_eof_distance_bits` | Skip | Skip | n/a | Won't | EXC-03 |
| F-64 | `pinfo.*` | Fail | Fail | n/a | Won't | EXC-04 |
| F-65 | `subproto(n)`, `insproto(n)`, `{dissector=...}` | Partial | Partial | Yes | Should | Handled as `raw(n)`; no sub-protocol is called. EXC-05 |

## 4. Exclusions

All exclusions are accepted for 1.0.0. An excluded construct can be supported
later without breaking the API.

| ID | Excluded behaviour | Constructs | Reason | Effect on a description that uses it |
|---|---|---|---|---|
| EXC-01 | Selecting a protocol and cutting a stream into messages | W-03, W-04, W-05, W-12 | The host application chooses the description and gives one message | `INFO`, no effect on values |
| EXC-02 | Presentation and debug output | W-08, W-18, W-20, F-16, F-24, F-60, F-61 | The library has no display; callers get typed values | `INFO`, no effect on values |
| EXC-03 | Error reporting written in the description | F-62, F-63 | The effect of `fatal` is not guaranteed by the documentation, and the end-of-data checks have no effect in WSGD | `WARNING` when `error` or `fatal` is reached; `INFO` for the checks |
| EXC-04 | Wireshark packet information | W-13, F-64 | The data exists only in Wireshark and varies with its version | Error if the value is needed; a made-up value could take a wrong branch |
| EXC-05 | Calling a sub-protocol | W-16, F-65 | One call handles one description | The bytes are returned; the host application may decode them with another description |
| EXC-06 | AES decoder | F-56 | ECB mode is weak, and the key would sit in the description | Error if reached; what follows cannot be read |
| EXC-07 | Encoding through a decoder or an internal frame | F-55, F-57, F-58 | The inverse function is not in the description | Decoding works; encoding stops with an error |
| EXC-08 | Keeping a reference to another message | F-47 | A call handles one message, without memory of the previous ones | Error if the value is needed |
| EXC-09 | Access to the machine | F-43, F-52 | Risk of leaking information, and results that vary from one machine to another | Error if the value is needed; `getenv` can be allowed name by name |
