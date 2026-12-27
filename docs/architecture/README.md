# Architecture

Status: accepted. Version: 0.1.0.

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

Tools must load the files in this order. The model of version 0.0.1 was checked
with the SysML v2 pilot implementation, kernel 0.64.0, without error or warning.
Later changes have not been checked yet.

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
  api --> loader & decoder & encoder
  loader --> solver & model
  decoder & encoder & evaluator & solver & converter --> model
  decoder --> evaluator
  encoder --> evaluator & solver
  decoder & encoder --> converter & keys & bits
  evaluator & converter --> bits
  bits --> limits
```

Three groups of links are left out of the diagram: those from loading and the
engine to `DiagnosticCollector` and `LimitGuard`; those from every component,
except `DescriptionModel`, to `FailureSignal`; and those from `CodecApi` to
`DescriptionModel` and `DiagnosticCollector`. Only `CodecApi` is visible to
applications.

Dependencies form no cycle. The data types of the API, such as `Limit` and
`ErrorCode`, are an exception: internal packages may use them. In return, only
`WsgdCodec` and `DescriptionSource` may call internal packages. No internal
package calls `WsgdCodec` or uses the public exceptions: see
[ADR 0023](../adr/0023-internal-failures.md).

Each component is one Java package below `io.github.fsoaidev.wsgdcodec.internal`,
named after its part in the model. `lengthSolver` is the package `length`. The
build checks these rules.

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
length, then as part of the main type. Only the second reading fills the map.

## 5. Encoding

```mermaid
flowchart LR
  A["Index the map"] --> B["Compute lengths<br/>known from counts"] --> C["Select main type"] --> D["Write content,<br/>reserve unknown lengths"] --> E["Solve and patch<br/>lengths"] --> F["Check<br/>consistency"] --> G["Move position"]
```

A length often comes before the data that it measures, and may also be used by a
condition. The encoder therefore works in this order:

1. Element counts come from the keys, so the lengths that depend on them are
   known before writing.
2. A length in bytes is known only once the data is written. Its place is
   reserved, then filled.
3. At the end, each condition that used a length is evaluated again. If the
   result changes, encoding fails, because the message would not decode the same
   way.

## 6. Decisions behind the model

| Point | Decision |
|---|---|
| Grammars, inside `DescriptionParser` | [ADR 0010](../adr/0010-two-grammars.md) |
| The decoder and the encoder walk the description at run time | [ADR 0011](../adr/0011-interpret-descriptions.md) |
| Keys, inside `KeyBuilder` | [ADR 0015](../adr/0015-keys-of-unnamed-and-repeated-fields.md) |
| Default value, step `chooseValue` | [ADR 0016](../adr/0016-default-value-zero.md) |
| Inversion of expressions, inside `LengthSolver` | [ADR 0018](../adr/0018-invertible-length-expressions.md) |
