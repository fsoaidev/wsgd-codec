# Architecture

Status: accepted. Version: 0.4.0.

The model is written in the textual notation of SysML v2. The `.sysml` files are
the reference; this page helps to read them. In case of a difference, the model
is right.

## 1. Files

| File | Content |
|---|---|
| [interfaces.sysml](interfaces.sysml) | Data exchanged with the library, and ports |
| [structure.sysml](structure.sysml) | Components and allowed dependencies |
| [context.sysml](context.sysml) | Actors and systems around the library |
| [use-cases.sysml](use-cases.sysml) | Five use cases |
| [behavior.sysml](behavior.sysml) | Steps of loading, decoding and encoding |
| [requirements.sysml](requirements.sysml) | Identifiers and short names of all requirements |
| [allocation.sysml](allocation.sysml) | Which component satisfies each requirement and performs each step |

Tools must load the files in this order. Continuous integration checks the model
at each change, with the SysML v2 pilot implementation: see
[ADR 0025](../adr/0025-model-check.md).

The text of the requirements stays in [docs/requirements](../requirements/functional-requirements.md).
The model holds only their identifiers and names, to avoid two versions of the
same text.

## 2. Components

```mermaid
flowchart TB
  api["CodecApi"]
  model["DescriptionModel"]
  subgraph loading["Loading"]
    loader["DescriptionLoader<br/>reader, parser, checker"]
  end
  subgraph engine["Engine"]
    decoder["MessageDecoder"]
    encoder["MessageEncoder"]
    evaluator["ExpressionEvaluator"]
    solver["LengthSolver"]
  end
  subgraph support["Support"]
    converter["ValueConverter"]
    keys["KeyBuilder"]
    bits["BitAccess"]
    diagnostics["DiagnosticCollector"]
    failure["FailureSignal"]
    limits["LimitGuard"]
  end
  api --> loader & evaluator & decoder & encoder
  loader --> solver & model
  decoder & encoder & evaluator & solver & converter --> model
  decoder --> evaluator & solver
  encoder --> evaluator & solver
  decoder & encoder & evaluator --> converter & keys & bits
  converter --> bits
  bits --> limits
```

Four groups of links are left out of the diagram: those from `CodecApi` and
`DescriptionLoader` to `ProviderInterface`, the package `spi`; those from loading and the
engine to `DiagnosticCollector` and `LimitGuard`; those from every component,
except `DescriptionModel`, to `FailureSignal`; and those from `CodecApi` to
`DescriptionModel` and `DiagnosticCollector`. Only `CodecApi` and
`ProviderInterface` are visible to applications.

Dependencies form no cycle, with one exception: internal packages may use the data
types of the API. In return, only `WsgdCodec` and `DescriptionSources` may call
internal packages. No internal package calls `WsgdCodec` or uses the public
exceptions: see [ADR 0023](../adr/0023-internal-failures.md).

The public types are in four exported packages, below `io.github.fsoaidev.wsgdcodec`
([ADR 0026](../adr/0026-public-packages.md)):

| Package | Content | May use |
|---|---|---|
| `api` | Entry points, results, exceptions, codes | The three others, and internal packages from the two entry points |
| `api.diagnostic` | Diagnostics, places in a description | Nothing |
| `api.option` | Options and limits | Nothing |
| `spi` | Interface that applications implement | Nothing |

Of the package `api`, internal packages use only `ErrorCode`, `MessageDirection`
and `ProtocolInfo`, which depend on nothing.

Each internal component is one Java package below `io.github.fsoaidev.wsgdcodec.internal`,
named after its part in the model. `lengthSolver` is the package `length` when
loading. When encoding, it is the class `LengthTable` of the package `encoder`,
with `Inverse` of the package `evaluator`. The build checks these rules.

## 3. Principles

- **One description, many operations.** Loading gives an immutable description.
  Each operation creates its own state and drops it at the end.
- **One place for bounds.** Every bit is read or written through `BitAccess`.
- **One place for work limits.** Loops, calls, map entries and texts are counted
  by `LimitGuard`.
- **Position on failure.** An operation that fails puts the buffer back to its
  initial position.

## 4. Decoding

```mermaid
flowchart LR
  A["Peek header"] --> B["Find message end"] --> C["Select main type"] --> D["Decode content<br/>from the start"] --> E["Check remainder"] --> F["Move position<br/>to message end"]
```

The header is read twice: first alone, to obtain the message identifier and the
length, then as part of the main type. The first reading gives only the key `@id`;
the second one gives all the others.

## 5. Encoding

```mermaid
flowchart LR
  A["Index the map"] --> B["Compute lengths<br/>known from counts"] --> C["Select main type"] --> D["Write content,<br/>reserve unknown lengths"] --> E["Solve and patch<br/>lengths"] --> F["Check<br/>consistency"] --> G["Move position"]
```

A length often comes before the data that it measures, and may also be used by a
condition. The encoder therefore works in this order:

Today, only the total length is computed: its fields are reserved, then filled.

1. Element counts come from the keys, so the lengths that depend on them are
   known before writing.
2. A length in bytes is known only once the data is written. Its place is
   reserved, then filled.
3. A condition that uses the total length uses the value of the map. At the end, if
   the content has another length, encoding fails, because the message would not decode
   the same way ([ADR 0030](../adr/0030-content-chosen-by-written-values.md)).

## 6. Decisions behind the model

| Point | Decision |
|---|---|
| Grammars, inside `DescriptionParser` | [ADR 0010](../adr/0010-two-grammars.md) |
| The decoder and the encoder walk the description at run time | [ADR 0011](../adr/0011-interpret-descriptions.md) |
| Keys, inside `KeyBuilder` | [ADR 0015](../adr/0015-keys-of-unnamed-and-repeated-fields.md) |
| Message identifier, steps `selectMainType` and `checkHeader` | [ADR 0032](../adr/0032-reserved-identifier-key.md) |
| Default value, step `chooseValue` | [ADR 0016](../adr/0016-default-value-zero.md) |
| Expressions, inside `ExpressionEvaluator` | [ADR 0028](../adr/0028-expressions.md) |
| Constants, between the loader and the engine | [ADR 0029](../adr/0029-constants-at-load.md) |
| Conditions and loops when encoding | [ADR 0030](../adr/0030-content-chosen-by-written-values.md) |
| Inversion of expressions, inside `LengthSolver` | [ADR 0018](../adr/0018-invertible-length-expressions.md) |
