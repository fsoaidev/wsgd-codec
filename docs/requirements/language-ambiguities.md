# Language ambiguities

Status: accepted. Version: 0.0.1.

Points that the WSGD documentation leaves open, with the interpretation proposed
for the library. Each one should be compared with the behaviour of WSGD in
Wireshark when that becomes possible. The source code of WSGD is not consulted.

| ID | Question | What the documentation says | Proposed interpretation |
|---|---|---|---|
| AMB-01 | Which main type goes with which direction? | The choice follows the parent port values; "from" and "to" are not tied to a side | "From" is a message sent by the side that owns the parent value, often the server. The caller gives the direction |
| AMB-02 | Is a `char` a letter or a number? | Only the type names are given | Text of one character for `char`; numbers for `schar` and `uchar` |
| AMB-03 | What is a boolean that is neither 0 nor 1? | Nothing | True, with a `WARNING`, because encoding would write 1 |
| AMB-04 | How does little endian apply to a width that is not a whole number of bytes, or to a field not aligned on a byte? | Byte order is described for bytes only | Bits are read in order, highest first. Little endian on such a field is an error at load, or when reached |
| AMB-05 | Which charset do strings use? What if no zero byte is found? | Nothing | The caller sets the charset, ISO-8859-1 by default because every byte is valid. The string stops at its size; without a size, a missing zero is an error |
| AMB-06 | Which line end is written for `string_nl`? | Both forms are accepted when reading | A single line feed |
| AMB-07 | Is `ns` allowed on an enum, an alias or a bitfield member? | Integers and floats only | Allowed on any type that resolves to an integer or a float, and inherited through an alias. Not on an enum |
| AMB-08 | Do `min` and `max` apply before or after transformation? | Not stated, but one example only makes sense after it | After transformation |
| AMB-09 | Can the display form be shortened to its bare name? | One example does so; the rules do not mention it | Accepted, and ignored like any display form |
| AMB-10 | Which byte order applies when none is given? | Nothing | Big endian, with a `WARNING` |
| AMB-11 | What are the operators and their priority? | Operators appear only in examples | Priorities of the C language; `**` binds tighter than multiplication |
| AMB-12 | Can an expression read one array element? | Not described | Accepted as `name[index]`, starting at 0 |
| AMB-13 | How do decoders and internal frames share data with the message? | One incomplete example | A field is read entirely from one source. Anything else is an error |
| AMB-14 | What happens to bytes left after the message is decoded? | The FAQ reports a packet that is too large as an error | A `WARNING`; the values already decoded are returned |
| AMB-15 | What happens when no case of a switch matches and there is no default? | Nothing | Nothing is read, and a `WARNING` is emitted |
| AMB-16 | What does an expression see when a field holds its no-statement value? | Nothing | The raw value |
| AMB-17 | Which charset do description files use? | Nothing | UTF-8 by default, and the caller can change it |
| AMB-18 | From which folder is an included file searched? | Nothing | From the root folder, whatever the including file |
