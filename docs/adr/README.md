# Architecture decision records

Format: [MADR](https://adr.github.io/madr/). A record is never deleted; a new one
replaces it.

| Number | Decision | Status | Owner decision |
|---|---|---|---|
| [0001](0001-pure-java-library.md) | Provide a pure Java library built on ANTLR | accepted | D1, D7 |
| [0002](0002-flat-value-map.md) | Exchange values through a flat map with path keys | accepted | D2, D9 |
| [0003](0003-computed-lengths.md) | Compute lengths when encoding | accepted | D3, D10, D15 |
| [0004](0004-no-statement-values.md) | Represent "no statement" by null | accepted | D4, D13, D14 |
| [0005](0005-constructs-without-purpose.md) | Accept constructs that have no purpose in the library | accepted | D5, D6, D11 |
| [0006](0006-byte-order.md) | Support big and little endian, without bit order | accepted | D8 |
| [0007](0007-independent-implementation.md) | Work from the public WSGD documentation alone | accepted | D12 |
| [0008](0008-no-critical-use.md) | Exclude critical use | accepted | D16 |
| [0009](0009-reinforced-testing.md) | Reinforce tests beyond coverage | accepted | D17 |
| [0010](0010-two-grammars.md) | Use two grammars with one expression language | accepted |  |
| [0011](0011-interpret-descriptions.md) | Interpret descriptions at run time | accepted |  |
| [0012](0012-java-types.md) | Use few Java types for decoded values | accepted |  |
| [0013](0013-errors-and-diagnostics.md) | Throw unchecked exceptions, return diagnostics | accepted |  |
| [0014](0014-thread-safety.md) | Share descriptions, never the state of an operation | accepted |  |
| [0015](0015-keys-of-unnamed-and-repeated-fields.md) | Give a unique key to unnamed and repeated fields | accepted |  |
| [0016](0016-default-value-zero.md) | Write raw zero for a missing value, and warn on conflict | accepted |  |
| [0017](0017-no-statement-scope.md) | Apply no-statement values to numbers and texts | accepted |  |
| [0018](0018-invertible-length-expressions.md) | Invert length expressions by finding candidates | accepted |  |
| [0019](0019-property-test-tool.md) | Write property tests with JUnit and seeded generators | accepted |  |
| [0020](0020-fuzzing-tool.md) | Fuzz with Jazzer, outside the ordinary build | accepted |  |
| [0021](0021-quality-gates.md) | Check quality with a small set of tools | accepted |  |
| [0022](0022-build-security.md) | Secure the build with CycloneDX, Grype and Betterleaks | accepted |  |
| [0023](0023-internal-failures.md) | Convert internal failures at the API boundary | accepted |  |
| [0024](0024-dependency-licences.md) | Check the licences of the dependencies in each build | accepted |  |
| [0025](0025-model-check.md) | Check the SysML model with the pilot implementation | accepted |  |
| [0026](0026-public-packages.md) | Split the public types into api and spi packages | accepted | D31 |
| [0027](0027-publication.md) | Publish signed versions on Maven Central by hand, from a checked tag | accepted | D27, D33, D35 |
| [0028](0028-expressions.md) | Calculate expressions exactly, and fail rather than guess | accepted | - |
| [0029](0029-constants-at-load.md) | Calculate constants once, right after reading the description | accepted | D29 |
| [0030](0030-content-chosen-by-written-values.md) | Choose the content to encode from the values written | accepted | - |
| [0031](0031-observed-behaviour.md) | Follow the observed behaviour of WSGD | accepted | D34, D39 |
| [0032](0032-reserved-identifier-key.md) | Give the message identifier a reserved key | accepted | D36 |
| [0033](0033-sizes-from-the-content.md) | Compute sizes from the content, in one walk | accepted | D3, D10, D15 |
| [0034](0034-transformations-by-expression.md) | Undo a transformation only if one raw value is possible | proposed | D34 |

`Dn` are the decisions of the project owner, cited as sources by the
[requirements](../requirements/functional-requirements.md).
