# Comparison with WSGD

Small descriptions that show how WSGD, running in Wireshark, handles the points that its
documentation leaves open: the `AMB-xx` rows of
[language ambiguities](../../../../docs/requirements/language-ambiguities.md). Others cover
the rows `W-xx` and `F-xx` of the
[construct matrix](../../../../docs/requirements/construct-matrix.md).

Every file here was written for this project, from the public documentation of WSGD only.
None comes from WSGD (see ADR 0007).

## Content

| Path | Content |
|---|---|
| `cases.csv` | One row per case: message, result wanted from the library, result observed in WSGD, and decision |
| `pending.csv` | One row per case that needs a construct of a later version, with the result observed in WSGD |
| `observed.csv` | One row per case that is not compared yet, with the result observed in WSGD. The tests only check its names |
| `calculations/` | Expressions (ADR 0028) |
| `language/` | The points that the documentation leaves open |
| `specifications/` | Specifications between braces, on each kind of type |
| `constructs/` | At least one case for nearly every construct of the language |
| `assemblies/` | Constructs put together, and everything left to observe up to version 1.0.0 |
| `common.wsgd` | Protocol file of the cases that have none of their own |
| `calculations.pcap` and the like, one per folder | Message of the cases that have none of their own |
| `run.cmd` | Runs the cases on Windows |

The files of a case share its name: `.fdesc`, and if needed `.wsgd`, `.pcap`, and a folder of
included files. The first lines of the `.fdesc` give the message in hexadecimal.

In `assemblies/`, the start of a name gives the construct, or the subject:

| Start | Subject |
|---|---|
| `W-`, `F-`, `AMB-` | A row of the construct matrix or of the language ambiguities |
| `P-` | Each type in each place: array, loop, function, case, alias, inside a byte |
| `S-` | Each statement in each place: bitfield, case, function, header |
| `E-` | What goes on after an error |
| `T-` | Text of the files: line ends, comments, punctuation |
| `Z-` | Small whole protocols |
| `L-` | Large sizes and depths |

## Decisions

The library follows WSGD. The `decision` column of `cases.csv` tells how the two compare:

| Value | Meaning |
|---|---|
| `same` | The first reading of the documentation was right |
| `follow` | The first reading was different: the library changes, and does as WSGD |
| `safer` | WSGD gives a wrong value, or stops: the library reports an error, or gives the right value |
| `wider` | WSGD refuses what the library accepts |
| `scope` | WSGD sees a whole packet, the library one message. Or WSGD formats a text for the screen, or calls another protocol |

Observed on 2026-12-29 and 2026-12-30, with Wireshark 5.0.1 and the WSGD plugin built for Wireshark 5.0.0, on
Windows.

For the folders `specifications`, `constructs` and `assemblies`, the results are lists of values, such as
`v_a 5, v_b 6`:

| Words | Meaning |
|---|---|
| `invalid`, after a value | WSGD shows it as wrong; the library gives a `WARNING` with its key |
| `no statement` | A value equal to `ns`: `null` in the library. WSGD shows the raw one after it |
| `error`, among values | WSGD shows an error, and goes on. The library column says `warning` |
| `error`, alone | The operation fails |
| `rest not read` | WSGD stops the message there |
| `refused at load` | WSGD does not accept the description |
| A number between parentheses, after a value | The raw value, when WSGD shows it |
| `and so on` | The list goes on in the same way |
| `tshark crashes`, `never ends`, `nothing shown` | What WSGD does instead of giving a result |
| `then another message` | Bytes remain after the message |
| `not observed` | The result is not known: the case must be run again |

### Words of the results

The texts that WSGD shows are not copied: a result is told with our own words (QR-LEG-001). The results of
`cases.csv`, `pending.csv` and `observed.csv` use the words below only, besides the names and the values of
the description and of the message. A test refuses any other. Add a word here only if it is ours.

    accepted acute after an and another applies are as at bits both byte bytes caller can
    characters charset checked counted crashes days decoded display dissector effect empty ends
    error false fatal field file fits for given header hexadecimal hold if in inf internal
    invalid is last length load loaded lost lowest member message messages more nan never next
    no nodes not nothing number observed of on one only order other part range read reads
    refused rest sets shown signed so starts statement still tells text than that the then three
    to true tshark two unless valid value values warning with without written year

## Run

Needs Windows, Wireshark, and the WSGD plugin made for that version of Wireshark.

    run.cmd                  every case of every folder
    run.cmd calculations     every case of calculations
    run.cmd language AMB-30  the cases whose name starts with AMB-30

`results.txt` gets the useful lines, `full.txt` everything, and `results.zip` holds both. Do
not commit them: they hold texts of WSGD and paths of your machine. Write the result in the `wsgd` column, in your
own words, and the versions of Wireshark and of WSGD above. A case of `observed.csv` or
`pending.csv` then moves to `cases.csv`, with the result wanted from the library and the decision.

Divisions by zero, and a few other cases of `assemblies/`, make tshark crash: this is expected, and the
script goes on. `F-19_of_itself` never ends in WSGD: press Ctrl+C, then answer `N` to go on with the next
one.

## Add a case

Copy a `.fdesc`, and name the values to look at `v_something`: the script looks for `v_`. To
make the message, write it as `0000 01 0a` in a text file, then run
`text2pcap -u 40000,47100 message.txt name.pcap`.
