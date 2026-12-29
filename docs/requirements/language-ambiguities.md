# Language ambiguities

Status: accepted. Version: 0.3.0.

Points that the WSGD documentation leaves open, with the interpretation proposed
for the library. Each one should be compared with the behaviour of WSGD in
Wireshark when that becomes possible. The source code of WSGD is not consulted.

| ID | Question | What the documentation says | Proposed interpretation |
|---|---|---|---|
| AMB-01 | Which main type goes with which direction? | The choice follows the parent port values; "from" and "to" are not tied to a side | "From" is a message sent by the side that owns the parent value, often the server. The caller gives the direction |
| AMB-02 | Is a `char` a letter or a number? | Only the type names are given | Text of one character for `char`; numbers for `schar` and `uchar` |
| AMB-03 | What is a boolean that is neither 0 nor 1? | Nothing | True, with a `WARNING`, because encoding would write 1 |
| AMB-04 | How does little endian apply to a width that is not a whole number of bytes, or to a field not aligned on a byte? | Byte order is described for bytes only | Bits are read in order, highest first. The order has no effect on a field inside one byte. Little endian on a field that covers several bytes, not all whole, is an error at load, or when reached. Bytes and texts always start on a whole byte, otherwise it is an error when reached |
| AMB-05 | Which charset do strings use? What if no zero byte is found? | Nothing | The caller sets the charset, ISO-8859-1 by default because every byte is valid. The string stops at its size; without a size, a missing zero is an error. Bytes that do not suit the charset are replaced, with a `WARNING` |
| AMB-06 | Which line end is written for `string_nl`? | Both forms are accepted when reading | A single line feed. In a field of fixed size that the text fills, none is written |
| AMB-07 | Is `ns` allowed on an enum, an alias or a bitfield member? | Integers and floats only | Allowed on any type that resolves to an integer or a float, and inherited through an alias. Not on an enum |
| AMB-08 | Do `min` and `max` apply before or after transformation? | Not stated, but one example only makes sense after it | After transformation |
| AMB-09 | Can the display form be shortened to its bare name? | One example does so; the rules do not mention it | Accepted, and ignored like any display form |
| AMB-10 | Which byte order applies when none is given? | Nothing | Big endian, with a `WARNING` |
| AMB-11 | What are the operators and their priority? | Operators appear only in examples | Priorities of the C language; `**` binds tighter than multiplication. Their results are in [ADR 0028](../adr/0028-expressions.md) |
| AMB-12 | Can an expression read one array element? | Not described | Accepted as `name[index]`, starting at 0 |
| AMB-13 | How do decoders and internal frames share data with the message? | One incomplete example | A field is read entirely from one source. Anything else is an error |
| AMB-14 | What happens to bytes left after the message is decoded? | The FAQ reports a packet that is too large as an error | A `WARNING`; the values already decoded are returned |
| AMB-15 | What happens when no case of a switch matches and there is no default? | Nothing | Nothing is read, and a `WARNING` is emitted |
| AMB-16 | What does an expression see when a field holds its no-statement value? | Nothing | The raw value |
| AMB-17 | Which charset do description files use? | Nothing | UTF-8 by default, and the caller can change it |
| AMB-18 | From which folder is an included file searched? | Nothing | From the root folder, whatever the including file |
| AMB-19 | Is a semicolon allowed after the closing brace of a type, or of an inline switch, an `if` or a loop? | Never shown | Accepted, without effect. Still required after `do ... while (...)` |
| AMB-20 | Can an `if` or a loop govern one statement without braces? Can `else` be followed by `if`? | Braces are always shown; `else if` is not mentioned | Braces are required. `else if` is accepted |
| AMB-21 | Which numbers can an enum give? | Integers, and `-` | Decimal or hexadecimal, with an optional sign |
| AMB-22 | In which order do the specifications of a type come? | No-statement, transformation, display, then constraints | Any order is accepted, since their meaning does not depend on it |
| AMB-23 | Where does a free text, such as a display format, end? | Nothing | At the closing brace, or at a colon followed by the name of another specification and `=`. It holds no line end |
| AMB-24 | Which escapes does a text have? | Nothing; Windows paths are shown with single backslashes | None, as observed in WSGD on 2026-12-29 for `\t`, `\\` and a backslash before the last quote. A backslash is a plain character, and the first quote always ends the text, which cannot hold one. The same rule applies to `.wsgd` files, where it was not compared with WSGD |
| AMB-25 | Which words cannot name a field? | A list of examples: types, `struct`, `if`, and so on | The words that structure the text. Command words, such as `note` or `output`, stay usable, because their place tells them apart |
| AMB-26 | What does an unknown setting do in a protocol file? | Nothing | Syntax error, located at the setting |
| AMB-27 | How are several powers, or a sign before a power, grouped? | Nothing | A sign binds first: `-a ** b` is `(-a) ** b`. Several powers group from the right: `2 ** 3 ** 2` is `2 ** 9`. Confirmed with WSGD on 2026-12-29, as the priorities of the operators |
| AMB-28 | May several `case` share one content? | Nothing | No. An empty `case` is accepted, and reads nothing: it does not run the next one |
| AMB-29 | What happens when a file is included twice, without a cycle? | Nothing | It is read twice, so its types are defined twice, which is an error |
| AMB-30 | From where does a byte order apply, and until where? | A command sets the global byte order | The order in effect is a state of the processing, when decoding as when encoding. Each message starts, and its main type starts again from the first byte, with the order stated outside the types, or else the default one (AMB-10). A `byte_order` met inside a type applies from there on, even after the end of that type, until the next one: a header can be little endian and its body big endian. An order given to a field applies to this field only. Two different orders outside the types are an error at load, since no point of the message tells when to change |
| AMB-31 | Can a transformation or a range be given to a type that is neither an integer nor a float? | Shown for integers and floats only | Error at load |
| AMB-32 | Can `q`, `o`, `min`, `max` or `ns` use a field? | Their expressions have no variable | Error at load. `tei` and `tef` can |
| AMB-33 | Can a constant use one that is defined after it? | Nothing; types must be defined before use | Error at load, so that no constant depends on itself |
| AMB-34 | Can an alias name an array? | Never shown | Error at load |
| AMB-35 | Which types other than `raw` accept `(*)`? | Shown for `raw` only | `subproto` and `insproto`, handled as `raw`. Error for texts |
| AMB-36 | Can a repeated setting replace the first one? | Only the settings about the parent protocol are said to be repeatable | Error at load for a setting that has an effect |
| AMB-37 | Is a type known inside its own definition? | Forward declarations exist; this case is not mentioned | Yes, as if it had been declared first. Not for an alias |
| AMB-38 | How is an enum with a negative member read? | Members have an integer value; bitfields refuse enums "with signed values" | As a signed number if a member of the enum, or of its base, is negative. Otherwise as an unsigned number |
| AMB-39 | What if a field and its alias give the same specification? | A type and its alias both have specifications; nothing about conflicts | The one of the field replaces the one of the alias. All the ranges are replaced together |
| AMB-40 | What does a byte order given to a structure or an array field do? | Shown on single values only | It applies to all the content of the field, up to a `byte_order` met inside. After the field, the order is again the one in effect before it |
| AMB-41 | What if the value given to a switch and a `case` are not of the same kind, such as a number and a text? | Integers, enum members and texts are shown, never mixed | Error when no other `case` matches, rather than a choice made by accident. An integer and a float are compared by value |
| AMB-42 | What if the total length is shorter than the header, or longer than the data given? | Nothing | Error. The failure names the first field that the length uses |
| AMB-43 | How are integers calculated? | Examples only, such as `seconds / 60` | 64 bits with a sign. A division rounds toward 0, and a remainder takes the sign of the left operand. An overflow, a division by 0 and a shift outside 0 to 63 are errors, on purpose: WSGD gives a wrong value or stops ([ADR 0028](../adr/0028-expressions.md)) |
| AMB-44 | What is true? Can values of different kinds be mixed? | Conditions are comparisons in the examples | Any number other than 0 is true. An integer and a float can be mixed. A text is never true, nor compared with a number: this is an error |
| AMB-45 | Which operators accept texts? | `+` and `!=` are shown | `+` and the comparisons, by the codes of the characters |
| AMB-46 | Are both sides of `&&` and of the double bar always calculated? | Nothing | No, as in the C language: the second side is calculated only if needed |
| AMB-47 | What do the specifications of a variable do? | A variable is a field that takes its value from an expression, and an example has a quantum | The expression gives the raw value, and the specifications apply as for a field. `set` gives the final value, without transformation |
| AMB-48 | What does "must not already exist" cover for a variable? | A variable must not exist before its declaration; yet the same name can exist in several structures | The same sequence of statements. Elsewhere, each one has its own key |
| AMB-49 | What do `var` and `set` do in a bitfield? | They are allowed there | The same as in a structure. They take no bit |
| AMB-50 | What if the last iteration goes past the size of a `loop_size` loop? | The loop repeats until the size has been read | The iteration ends normally, with a `WARNING`. When encoding, this is an error |
| AMB-51 | How long do global data live? | One instance for each packet, which may hold several messages | One message: the library receives one message at a time |
| AMB-52 | Which element does `set` change when the name is an array? | Not described | `set` needs an index, except for a single value |
