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
| `pending.csv` | One row per case observed in WSGD, but not compared with the library yet. No test reads it |
| `calculations/` | Expressions (ADR 0028) |
| `language/` | The points that the documentation leaves open |
| `specifications/` | Specifications between braces, on each kind of type |
| `constructs/` | At least one case for nearly every construct of the language |
| `common.wsgd` | Protocol file of the cases that have none of their own |
| `calculations.pcap` and the like, one per folder | Message of the cases that have none of their own |
| `run.cmd` | Runs the cases on Windows |

The files of a case share its name: `.fdesc`, and if needed `.wsgd`, `.pcap`, and a folder of
included files. The first lines of the `.fdesc` give the message in hexadecimal.

## Decisions

The library follows WSGD. The `decision` column of `cases.csv` tells how the two compare:

| Value | Meaning |
|---|---|
| `same` | The first reading of the documentation was right |
| `follow` | The first reading was different: the library changes, and does as WSGD |
| `safer` | WSGD gives a wrong value, or stops: the library reports an error, or gives the right value |
| `wider` | WSGD refuses what the library accepts |
| `scope` | WSGD sees a whole packet, the library one message |

Observed on 2026-12-29 and 2026-12-30 with Wireshark 5.0.1 and the WSGD plugin built for Wireshark 5.0.0, on
Windows. A `follow` row states the aim: the library may not do it yet.

In the `wsgd` column of `pending.csv`, `invalid` follows a value that WSGD shows as wrong, and
`no statement` stands for a value equal to `ns`, followed by the raw one.

## Run

Needs Windows, Wireshark, and the WSGD plugin made for that version of Wireshark.

    run.cmd                  every case of every folder
    run.cmd calculations     every case of calculations
    run.cmd language AMB-30  the cases whose name starts with AMB-30

`results.txt` gets the useful lines, `full.txt` everything, and `results.zip` holds both. Do
not commit them: they hold texts of WSGD and paths of your machine. Write the result in the `wsgd` column, in your
own words, and the versions of Wireshark and of WSGD above. A case of `pending.csv` then moves
to `cases.csv`, with the result wanted from the library and the decision.

Divisions by zero make tshark crash: this is expected, and the script goes on. If a case never
ends, press Ctrl+C, then answer `N` to go on with the next one.

## Add a case

Copy a `.fdesc`, and name the values to look at `v_something`: the script looks for `v_`. To
make the message, write it as `0000 01 0a` in a text file, then run
`text2pcap -u 40000,47100 message.txt name.pcap`.
