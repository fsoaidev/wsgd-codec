# Language ambiguities

Status: accepted. Version: 0.5.0.

Points that the WSGD documentation leaves open, with the interpretation chosen for the
library. The project owner compared each one with WSGD running in Wireshark on 2026-12-29 and 2026-12-30
([ADR 0031](../adr/0031-observed-behaviour.md)). The source code of WSGD is not consulted.
The files of the comparison are in
[wsgd-comparison](../../src/test/resources/wsgd-comparison/README.md).

The last column tells the result:

| Word | Meaning |
|---|---|
| Same | WSGD does what the library had chosen |
| Followed | WSGD does something else: the library was changed, and does as WSGD |
| Safer | On some cases, WSGD gives a wrong value or stops: the library does not follow it |
| Wider | The library also accepts what WSGD refuses |
| Scope | WSGD sees a packet, the library one message |
| Not yet | Not compared |

| ID | Question | What the documentation says | Interpretation | Compared with WSGD |
|---|---|---|---|---|
| AMB-01 | Which main type goes with which direction? | The choice follows the parent port values; "from" and "to" are not tied to a side | "From" is a message sent by the side that owns the parent value, often the server. The caller gives the direction | Same |
| AMB-02 | Is a `char` a letter or a number? | Only the type names are given | A number: 8 bits with a sign, like `schar`. `uchar` has no sign | Followed |
| AMB-03 | What is a boolean that is neither 0 nor 1? | Nothing | In the map, true, with a `WARNING`, because encoding would write 1. In an expression, its raw value: 2 stays 2 | Followed |
| AMB-04 | How does little endian apply to a width that is not a whole number of bytes, or to a field not aligned on a byte? | Byte order is described for bytes only | Bits are read in order, highest first. The order has no effect on a field inside one byte. A little endian field of several whole bytes can start inside a byte: its bits are read in order, then its bytes are reversed. Little endian on a field that covers several bytes, not all whole, is an error at load, or when reached. A text can start inside a byte; `raw` starts on a whole byte, otherwise it is an error when reached | Followed, safer |
| AMB-05 | Which charset do strings use? What if no zero byte is found? | Nothing | The caller sets the charset, ISO-8859-1 by default because every byte is valid. The string stops at its size. Without a size, a missing zero ends it with the message, with a `WARNING`. Bytes that do not suit the charset are replaced, with a `WARNING` | Followed |
| AMB-06 | Which line end is written for `string_nl`? | Both forms are accepted when reading | A single line feed. In a field of fixed size that the text fills, none is written | Same, safer |
| AMB-07 | On which types is `ns` allowed, and with which values? | Integers and floats only | On integers, floats and texts, directly or through an alias. A text is compared as it is given, and `ns=""` has no effect. On an enum, a boolean, a structure, a bitfield and raw data, `ns` has no effect. So does a value that the field cannot hold, such as 300 on a `uint8`, or 0.1 on a `float32`: nothing is rounded. Both give a `WARNING` | Followed |
| AMB-08 | Do `min` and `max` apply before or after transformation? | Not stated, but one example only makes sense after it | After transformation | Same |
| AMB-09 | Can the display form be shortened to its bare name? | One example does so; the rules do not mention it | Accepted, and ignored like any display form | Wider |
| AMB-10 | Which byte order applies when none is given? | Nothing | Little endian, with a `WARNING` | Followed |
| AMB-11 | What are the operators and their priority? | Operators appear only in examples | Each operator has its own rank, which is not that of the C language. The ranks and the results are in [ADR 0028](../adr/0028-expressions.md) | Followed, wider |
| AMB-12 | Can an expression read one array element? | Not described | Accepted as `name[index]`, starting at 0 | Same, wider |
| AMB-13 | How do decoders and internal frames share data with the message? | One incomplete example | A field is read entirely from one source. Anything else is an error | Same |
| AMB-14 | What happens to bytes left after the message is decoded? | The FAQ reports a packet that is too large as an error | A `WARNING`; the values already decoded are returned | Same |
| AMB-15 | What happens when no case of a switch matches and there is no default? | Nothing | Nothing is read, and a `WARNING` is emitted | Same |
| AMB-16 | What does an expression see when a field holds its no-statement value? | Nothing | The raw value. A variable that only copies the field, through parentheses, a `? :` or `set` too, is itself without value: `null` in the map. A calculation such as `v + 1` gives an ordinary value. A text also keeps the value received, so that comparisons and lengths stay right | Followed, safer |
| AMB-17 | Which charset do description files use? | Nothing | ISO-8859-1 by default, and the caller can change it. A text of the description is then compared byte by byte with a text of the message | Followed |
| AMB-18 | From which folder is an included file searched? | Nothing | From the folder of the file that includes it, and nowhere else. A backslash separates folders, as `/` does. The result must stay inside the root folder | Followed |
| AMB-19 | Is a semicolon allowed after the closing brace of a type, or of an inline switch, an `if` or a loop? | Never shown | Accepted, without effect. Still required after `do ... while (...)` | Wider |
| AMB-20 | Can an `if` or a loop govern one statement without braces? Can `else` be followed by `if`? | Braces are always shown; `else if` is not mentioned | Braces are required. `else if` is accepted | Same, wider |
| AMB-21 | Which numbers can an enum give? | Integers, and `-` | Decimal, hexadecimal or octal (AMB-55), with an optional sign | Followed |
| AMB-22 | In which order do the specifications of a type come? | No-statement, transformation, display, then constraints | Any order is accepted, since their meaning does not depend on it | Same |
| AMB-23 | Where does a free text, such as a display format, end? | Nothing | At the closing brace: `{d=at %d:max=5}` has no `max`. It holds no line end | Followed |
| AMB-24 | Which escapes does a text have? | Nothing; Windows paths are shown with single backslashes | None. A backslash is a plain character, and the first quote always ends the text, which cannot hold one. A text can stand on several lines: it keeps the ends of lines, and the blanks that follow them. The same rule applies to `.wsgd` files | Followed |
| AMB-25 | Which words cannot name a field? | A list of examples: types, `struct`, `if`, and so on | `struct`, `switch`, and `include`, which was not compared. Any other word is accepted. Those that the documentation forbids give a `WARNING` | Followed |
| AMB-26 | What does an unknown setting do in a protocol file? | Nothing | Syntax error, located at the setting | Same |
| AMB-27 | How are several powers, or a sign before a power, grouped? | Nothing | A sign binds first: `-a ** b` is `(-a) ** b`. Several powers group from the right: `2 ** 3 ** 2` is `2 ** 9` | Followed, safer |
| AMB-28 | May several `case` share one content? | Nothing | No. An empty `case` is accepted, and reads nothing: it does not run the next one | Same |
| AMB-29 | What happens when a file is included twice, without a cycle? | Nothing | It is read twice, so its types are defined twice, which is an error | Same |
| AMB-30 | From where does a byte order apply, and until where? | A command sets the global byte order | The order in effect is a state of the processing, when decoding as when encoding. Each message starts with the order stated outside the types, or else the default one (AMB-10). Its main type starts again from the first byte, with the same order, and the commands of the header apply again from their place, even if the content does not hold the header ([ADR 0006](../adr/0006-byte-order.md)). A `byte_order` met inside a type applies from there on, even after the end of that type, until the next one: a header can be little endian and its body big endian. An order given to a field applies to this field only. Two different orders outside the types are an error at load, since no point of the message tells when to change. WSGD applies the last command of the header to the fields that precede it too, and shows a wrong value for them: not followed (D38) | Followed, safer, wider |
| AMB-31 | Can a transformation or a range be given to a type that is neither an integer nor a float? | Shown for integers and floats only | `min` and `max` are accepted on an enum and on a boolean, and checked. `min`, `max` and `q` have no effect on a structure, a bitfield, raw data and `spare` (AMB-59). Otherwise, error at load | Followed |
| AMB-32 | Can `q`, `o`, `min`, `max` or `ns` use a field? | Their expressions have no variable | Error at load. `tei` and `tef` can | Same |
| AMB-33 | Can a constant use one that is defined after it? | Nothing; types must be defined before use | Error at load, so that no constant depends on itself | Same |
| AMB-34 | Can an alias name an array? | Never shown | Yes. A field of this type is an array. If the field is an array too, the dimensions of the alias come first in the key and change the fastest: its array is read whole for each element. With `alias Pair uint8[2]`, a field `Pair[3]` gives `[0][0]`, `[1][0]`, `[0][1]`, and so on | Followed |
| AMB-35 | Which types other than `raw` accept `(*)`? | Shown for `raw` only | `subproto` and `insproto`, handled as `raw`. Error for texts | Same |
| AMB-36 | Can a repeated setting replace the first one? | Only the settings about the parent protocol are said to be repeatable | Error at load for a setting that has an effect | Same |
| AMB-37 | Is a type known inside its own definition? | Forward declarations exist; this case is not mentioned | Yes, as if it had been declared first. Not for an alias | Same |
| AMB-38 | How is an enum with a negative member read? | Members have an integer value; bitfields refuse enums "with signed values" | As a signed number if a member of the enum, or of its base, is negative. Otherwise, and always in a bitfield, as an unsigned number: four bits at 1 are 15 there, and never the member -1 | Followed |
| AMB-39 | What if a field and its alias give the same specification? | A type and its alias both have specifications; nothing about conflicts | The one of the field replaces the one of the alias. `min` and `max` add up in one list: those of the alias, then those of the field, in the order of the text. Between the same braces, `min` comes first. Each bound is tried in turn. A value below a `min` is refused at once; otherwise, this `min` forgives what precedes it. A value that a `max` accepts ends the search; a higher one is refused, unless a later bound forgives it. A NaN is never refused | Followed, wider |
| AMB-40 | What does a byte order given to a structure or an array field do? | Shown on single values only | It applies to all the content of the field, up to a `byte_order` met inside. After the field, the order is again the one in effect before it | Same |
| AMB-41 | What if the value given to a switch and a `case` are not of the same kind, such as a number and a text? | Integers, enum members and texts are shown, never mixed | Error when no other `case` matches, rather than a choice made by accident. An integer and a float are compared by value | Same, wider |
| AMB-42 | What if the total length is shorter than the header, or longer than the data given? | Nothing | Error. The failure names the first field that the length uses | Same, safer |
| AMB-43 | How are integers calculated? | Examples only, such as `seconds / 60` | 64 bits with a sign. A division rounds toward 0, and a remainder takes the sign of the left operand. An overflow, a division by 0 and a shift outside 0 to 63 are errors ([ADR 0028](../adr/0028-expressions.md)) | Same, safer |
| AMB-44 | What is true? Can values of different kinds be mixed? | Conditions are comparisons in the examples | Any number other than 0 is true. An integer and a float can be mixed. A text is never true, nor compared with a number: this is an error | Same, wider |
| AMB-45 | Which operators accept texts? | `+` and `!=` are shown | `+` and the comparisons, by the codes of the characters | Same |
| AMB-46 | Are both sides of `&&` and of the double bar always calculated? | Nothing | No, as in the C language: the second side is calculated only if needed | Same |
| AMB-47 | What do the specifications of a variable do? | A variable is a field that takes its value from an expression, and an example has a quantum | The expression gives the raw value, and the specifications apply as for a field. A `float32` keeps all the digits of the expression. `set` gives the final value, without transformation nor check, and only to the expressions that follow: the map keeps the first value | Followed |
| AMB-48 | What does "must not already exist" cover for a variable? | A variable must not exist before its declaration; yet the same name can exist in several structures | Nothing: a variable can take a name already used, with a `WARNING`. The last value is seen, and each one has its own key | Followed |
| AMB-49 | What do `var` and `set` do in a bitfield? | They are allowed there | The same as in a structure. They take no bit | Followed |
| AMB-50 | What if the last iteration goes past the size of a `loop_size` loop, or if this size is negative? | The loop repeats until the size has been read | The iteration ends normally, with a `WARNING`. When encoding, this is an error. A loop of negative size is skipped, with a `WARNING` in both directions | Followed |
| AMB-51 | How long do global data live? | One instance for each packet, which may hold several messages | One message: the library receives one message at a time | Same, scope |
| AMB-52 | Which element does `set` change when the name is an array? | Not described | `set` needs an index, except for a single value | Same |
| AMB-53 | What do `break` and `continue` do outside a loop, or in a structure that a loop holds? | Shown only directly in loops | They stop the operation that reaches them, with `UNSUPPORTED_CONSTRUCT`, and give a `WARNING` at load. In an `if` or in a switch of the loop, they concern the innermost loop | Same |
| AMB-54 | What can choose the main type? | One example, with a field of the header | Any expression on the fields of the header when decoding. When encoding, the choice must depend on one field ([ADR 0032](../adr/0032-reserved-identifier-key.md)) | Same, wider |
| AMB-55 | In which base is a number that starts with 0? | Decimal and hexadecimal numbers are shown | In base 8, everywhere: `010` is 8. `09` and `010.5` are errors at load | Followed |
| AMB-56 | Which case wins if `default` is not the last one? | `default` is always shown last | The cases are tried in the order of the text, and `default` suits any value: those that follow it are never chosen, a second `default` included. They give a `WARNING` | Followed |
| AMB-57 | From which value do the members added by `expand` start, with `-`? | Nothing | From 0, even if the base has members. The first member that has a value gives its name | Followed |
| AMB-58 | Can two members of an enum have the same name? | Nothing | Yes, with a `WARNING`. Both values have this name. Alone, it stands for the first one, when encoding too | Followed |
| AMB-59 | What does a specification do on a type that has no value of its own? | Nothing | `ns`, `min`, `max` and `q` are accepted without effect, with a `WARNING`. The others are errors at load | Followed |
| AMB-60 | In which order are the elements of an array of several dimensions? | Nothing | The first index changes the fastest: `[0][0]`, `[1][0]`, `[0][1]`, and so on | Followed |
| AMB-61 | Can a text stand between apostrophes? | Quotes are shown | Yes: `'A'` is the same as `"A"`. It can hold quotes | Followed |
| AMB-62 | What does the second name of a `switch` do? | It is deprecated | If it is an enum, a case can give the name of a member alone. A full name and a number are still accepted | Followed |
| AMB-63 | Can the name of an enum member start with a digit? | Names are shown with a letter first | Yes, if it also holds a letter or an underscore: `1st`. A plain number, hexadecimal ones included, is never a name | Followed |
| AMB-64 | Can an alias come before the type that it names? | Forward declarations exist for `struct` and `switch` | Yes, for a type defined later in the description. An alias that leads back to itself is an error at load | Followed, safer |
| AMB-65 | What does `K::a` mean if both a member of the enum `K` and a constant have this name? | Nothing | The member | Followed |
| AMB-66 | Which booleans can a bitfield hold? | Unsigned integers, `bool1` and enums | `bool1` and `bool8` | Followed |
| AMB-67 | What can the type of the global data hold? | Variables | Variables, and fields whose type is a structure of variables, at any depth. Their names have the path: `global.part.count` | Followed |
| AMB-68 | Which dimension can be open? | Shown with one dimension | The last one only: `[2][*]`. `[*][2]` is an error at load | Followed |
| AMB-69 | How do `[*]` and `[+]` share the data with the trailer, and with a loop that has a size? | The trailer length is described, without these cases | An element is read as long as it starts before the trailer, even if it ends in it. `[+]` reads a first element even in the trailer. The size of a loop does not bound them | Followed |
| AMB-70 | What is a valid size? What happens with another one? | Fields and expressions are shown | An integer that is not negative. Otherwise the field is skipped, with a `WARNING`, and the reading goes on. A float is refused even if it is whole. The size is calculated once | Followed |
| AMB-71 | Does the result of `tei` have to fit the type of the field? | It must be an integer | No: it has 64 bits and a sign | Followed |
