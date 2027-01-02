# Traceability matrix

Status: accepted. Version: 0.5.0.

One row for each of the 114 requirements: the components that satisfy it, the
decisions and the threats behind it, and the planned tests. Components come from
[allocation.sysml](../architecture/allocation.sysml), decisions from
[docs/adr](../adr/README.md), and threats from the
[threat model](../security/threat-model.md).

## 1. Test types

| Code | Type | Use | Requirements |
|---|---|---|---|
| U | Unit | One rule, with chosen values | 89 |
| P | Property | A rule that must hold for generated values | 46 |
| F | Fuzzing | Behaviour on hostile or malformed input | 23 |
| E | End to end | A complete description and its messages, or a measurement on them | 16 |
| R | Automated check or review of the build | Requirements on the project or on the code itself, which no execution of the library can verify | 17 |

A requirement may have several types. Tests cite the identifier of the
requirement they verify, so that this matrix can be checked against the code.
A dash means that no specific decision or threat applies.

## 2. Loading a description

| Requirement | Name | Priority | Components | ADR | Threats | Tests |
|---|---|---|---|---|---|---|
| FR-DSC-001 | loadDescription | Must | `loader` | 0001, 0010, 0031 | - | U, E |
| FR-DSC-002 | parseEveryConstruct | Must | `loader.parser` | 0005, 0010 | - | U, F |
| FR-DSC-003 | locateSyntaxErrors | Must | `loader.parser` | 0010 | - | U, F |
| FR-DSC-004 | checkDefinitions | Must | `loader.checker` | 0010, 0011, 0028, 0031 | - | U |
| FR-DSC-005 | reportSkippedConstructs | Must | `loader.checker`, `diagnostics` | 0005 | TH-26 | U, E |
| FR-DSC-006 | deferUnsupportedConstructs | Must | `loader.checker`, `evaluator`, `decoder`, `encoder` | 0005 | - | U |
| FR-DSC-007 | refuseIncludeCycles | Must | `loader.reader` | - | TH-05 | U |
| FR-DSC-008 | ignoreHide | Must | `loader.checker` | 0005 | - | U |
| FR-DSC-009 | exposeProtocolNames | Could | `api` | - | - | U |
| FR-DSC-010 | checkNoStatementValues | Must | `loader.checker` | 0017, 0029, 0031 | - | U |

## 3. Value map

| Requirement | Name | Priority | Components | ADR | Threats | Tests |
|---|---|---|---|---|---|---|
| FR-MAP-001 | dottedKeys | Must | `keys` | 0002, 0015, 0032 | - | U, P |
| FR-MAP-002 | indexedKeys | Must | `keys` | 0002 | - | U, P |
| FR-MAP-003 | uniqueKeys | Must | `keys` | 0015 | - | U, P |
| FR-MAP-004 | nullForNoStatement | Must | `decoder` | 0004 | - | U, P |
| FR-MAP-005 | noKeyOutsideMessage | Must | `decoder` | 0004 | - | U, P |
| FR-MAP-006 | messageOrder | Should | `decoder` | 0002, 0032 | - | U |
| FR-MAP-007 | variablesInMap | Must | `decoder`, `evaluator` | 0015, 0031 | - | U |
| FR-MAP-008 | documentedJavaTypes | Must | `converter` | 0012, 0031 | - | U, P |
| FR-MAP-009 | identifierKey | Must | `decoder` | 0032 | - | U, P, F |

## 4. Decoding

| Requirement | Name | Priority | Components | ADR | Threats | Tests |
|---|---|---|---|---|---|---|
| FR-DEC-001 | decodeMessage | Must | `decoder` | 0002, 0011 | - | U, E |
| FR-DEC-002 | decodeBasicTypes | Must | `converter`, `bits` | 0012, 0031 | - | U, P |
| FR-DEC-003 | applyByteOrder | Must | `bits` | 0006, 0031 | - | U, P |
| FR-DEC-004 | readHeaderFirst | Must | `decoder` | 0006, 0011 | - | U, E |
| FR-DEC-005 | decodeByDirection | Should | `decoder` | - | - | U, E |
| FR-DEC-006 | findMessageEnd | Must | `decoder` | 0033 | - | U, P |
| FR-DEC-007 | compareNoStatementRaw | Must | `converter` | 0004, 0017 | - | U, P |
| FR-DEC-008 | transformValues | Must | `converter` | 0012, 0034 | - | U, P |
| FR-DEC-009 | tolerateOutOfRange | Must | `converter`, `diagnostics` | 0013, 0031 | TH-16 | U, E |
| FR-DEC-010 | tolerateUnknownEnum | Must | `converter`, `diagnostics` | 0012 | TH-16 | U, E |
| FR-DEC-011 | decodeBitfields | Must | `decoder`, `bits` | 0006 | - | U, P |
| FR-DEC-012 | decodeArrays | Must | `decoder` | 0002, 0033 | TH-30 | U, P |
| FR-DEC-013 | decodeSelectedContent | Must | `decoder` | 0011 | - | U, P |
| FR-DEC-014 | decodeLoops | Should | `decoder` | 0011, 0015 | - | U, P |
| FR-DEC-015 | evaluateExpressions | Must | `evaluator` | 0010, 0011, 0028, 0031 | - | U, P, F |
| FR-DEC-016 | keepGlobalDataPerMessage | Should | `evaluator` | 0014, 0028 | - | U |
| FR-DEC-017 | moveWithinMessage | Should | `bits` | - | TH-12 | U, P, F |
| FR-DEC-018 | returnSubProtocolBytes | Should | `decoder` | 0005, 0012 | - | U |
| FR-DEC-019 | readThroughDecoders | Could | `decoder`, `bits` | 0011 | - | U, F |
| FR-DEC-020 | reportTruncation | Must | `bits` | - | TH-12 | U, P, F |
| FR-DEC-021 | reportRemainder | Must | `decoder` | - | - | U |
| FR-DEC-022 | updateDecodePosition | Must | `decoder` | - | - | U, P, E |
| FR-DEC-023 | reportDiscardedBits | Should | `decoder` | - | - | U, P |
| FR-DEC-024 | checkHeaderLength | Should | `decoder` | - | - | U |
| FR-DEC-025 | resolveAliases | Must | `loader.checker` | 0017, 0031 | - | U |
| FR-DEC-026 | refuseImpossibleResults | Must | `evaluator` | 0028, 0029 | TH-11 | U, P, F |
| FR-DEC-027 | checkAssignedValues | Must | `evaluator`, `converter` | 0028, 0031 | TH-11 | U, P |
| FR-DEC-028 | skipInvalidSizes | Must | `evaluator`, `decoder`, `diagnostics` | 0031, 0033 | TH-16 | U, P, F |

## 5. Encoding

| Requirement | Name | Priority | Components | ADR | Threats | Tests |
|---|---|---|---|---|---|---|
| FR-ENC-001 | encodeMessage | Must | `encoder` | 0002, 0011 | - | U, E |
| FR-ENC-002 | writeDefaults | Must | `encoder` | 0004, 0016 | - | U, P |
| FR-ENC-003 | writeNoStatementRaw | Must | `converter` | 0004 | - | U, P |
| FR-ENC-004 | computeLengths | Must | `lengthSolver` | 0003, 0018, 0033 | TH-19 | U, P, E |
| FR-ENC-005 | keepConsistentLength | Must | `lengthSolver` | 0003, 0018, 0033 | TH-19 | U, P |
| FR-ENC-006 | refuseUnknownLength | Must | `lengthSolver` | 0003, 0018, 0033 | TH-19 | U, P |
| FR-ENC-007 | refuseNonInvertibleLength | Must | `lengthSolver` | 0003, 0018, 0033 | - | U, P |
| FR-ENC-008 | invertTransformations | Must | `converter` | 0012, 0018, 0034 | - | U, P |
| FR-ENC-009 | refuseOverflow | Must | `converter` | 0012 | TH-18 | U, P |
| FR-ENC-010 | refuseOutOfRange | Must | `converter` | 0016 | - | U, P |
| FR-ENC-011 | refuseWrongTypes | Must | `converter` | 0012 | TH-18 | U, P, F |
| FR-ENC-012 | reportUnusedKeys | Must | `encoder`, `diagnostics` | - | - | U |
| FR-ENC-013 | recomputeVariables | Must | `encoder`, `evaluator` | 0002, 0030 | - | U, P |
| FR-ENC-014 | selectWrittenBranches | Must | `encoder` | 0003, 0018, 0030, 0033 | TH-32 | U, P |
| FR-ENC-015 | writeZeroPadding | Must | `bits` | - | TH-23 | U, P |
| FR-ENC-016 | countElementsFromKeys | Must | `keys`, `encoder` | 0002, 0033 | - | U, P |
| FR-ENC-017 | refuseConflictingWrites | Should | `bits` | - | - | U |
| FR-ENC-018 | refuseEncodingThroughDecoders | Must | `encoder` | 0005 | - | U |
| FR-ENC-019 | restoreEncodePosition | Must | `encoder` | - | TH-20 | U, P, F |
| FR-ENC-020 | roundTrip | Must | `encoder`, `decoder` | 0004, 0009 | - | P, E |
| FR-ENC-021 | reportInvalidDefaults | Must | `encoder`, `diagnostics` | 0016 | - | U |
| FR-ENC-022 | requireMessageIdentifier | Must | `encoder` | 0016, 0030, 0032 | - | U, P, F |
| FR-ENC-023 | encodeLoops | Should | `encoder`, `evaluator` | 0030, 0033 | TH-06 | U, P, F |
| FR-ENC-024 | padShortTexts | Must | `lengthSolver`, `converter` | 0003, 0033 | TH-19 | U, P |
| FR-ENC-025 | checkOpenContent | Must | `encoder` | 0033 | TH-32 | U, P, F |

## 6. Diagnostics and errors

| Requirement | Name | Priority | Components | ADR | Threats | Tests |
|---|---|---|---|---|---|---|
| FR-DIA-001 | describeDiagnostics | Must | `diagnostics` | 0013 | - | U |
| FR-DIA-002 | returnDiagnostics | Must | `api`, `diagnostics` | 0013 | TH-16 | U, E |
| FR-DIA-003 | describeErrors | Must | `api`, `failure` | 0013, 0023 | - | U |
| FR-DIA-004 | keepDiagnosticsOnFailure | Must | `api`, `diagnostics` | 0013, 0023 | - | U |

## 7. Configuration

| Requirement | Name | Priority | Components | ADR | Threats | Tests |
|---|---|---|---|---|---|---|
| FR-CFG-001 | configureCharset | Must | `api`, `converter` | - | - | U |
| FR-CFG-002 | configureLimits | Must | `api`, `limits` | - | - | U |
| FR-CFG-003 | allowEnvironmentNames | Must | `api`, `evaluator` | 0005 | TH-10 | U |
| FR-CFG-004 | reportMachineDependency | Could | `loader.checker` | - | - | U |
| FR-CFG-005 | configureDescriptionCharset | Should | `api`, `loader.reader` | 0031 | - | U, F |

## 8. Quality requirements

| Requirement | Name | Priority | Components | ADR | Threats | Tests |
|---|---|---|---|---|---|---|
| QR-FUN-001 | testEveryConstruct | Must | `tests` | 0005, 0009 | - | R |
| QR-PER-001 | linearTime | Should | `decoder`, `encoder`, `tests` | 0011, 0033 | TH-31 | E |
| QR-PER-002 | reuseDescription | Must | `loader` | 0011 | - | U |
| QR-PER-003 | noSlowdown | Could | `build` | - | - | R |
| QR-COM-001 | matchWsgd | Should | `tests` | 0007, 0031 | TH-26 | E |
| QR-INT-001 | shortFirstUse | Should | `api` | 0002 | - | E |
| QR-INT-002 | documentPublicApi | Must | `api`, `documentation` | 0013 | - | R |
| QR-REL-001 | onlyDocumentedErrors | Must | `api`, `tests` | 0009, 0013, 0020, 0023 | TH-01, TH-03, TH-11, TH-15 | U, P, F |
| QR-REL-002 | threadSafeDescription | Must | `model`, `loader.checker`, `api` | 0014 | TH-24 | U, P |
| QR-REL-003 | reproducibleResults | Must | `evaluator` | 0014 | - | P, E |
| QR-SEC-001 | stayInBounds | Must | `bits` | - | TH-12, TH-20 | U, P, F |
| QR-SEC-002 | enforceLimits | Must | `limits` | 0011 | TH-01, TH-02, TH-03, TH-06, TH-07, TH-08, TH-14, TH-17, TH-30, TH-31 | U, F |
| QR-SEC-003 | checkBeforeAllocation | Must | `limits`, `bits` | 0033 | TH-13, TH-17 | U, F |
| QR-SEC-004 | confineIncludes | Must | `loader.reader` | - | TH-04 | U, F |
| QR-SEC-005 | exactArithmetic | Must | `evaluator` | 0012, 0028 | TH-11 | U, P, F |
| QR-SEC-006 | noContentInTexts | Must | `diagnostics` | 0013 | TH-21 | U, F |
| QR-SEC-007 | noOtherAccess | Must | `build` | 0001, 0021 | TH-25 | R |
| QR-SEC-008 | escapeNamesInTexts | Must | `failure`, `diagnostics` | 0023 | TH-22 | U, F |
| QR-SEC-009 | restrictFormats | Must | `evaluator` | - | TH-09 | U, F |
| QR-SEC-010 | boundDiagnostics | Must | `diagnostics` | 0013 | TH-14 | U, F |
| QR-SEC-011 | checkDependencies | Must | `build` | 0001, 0022 | TH-25 | R |
| QR-SEC-012 | proveOrigin | Must | `build` | 0027 | TH-27, TH-28, TH-29 | R |
| QR-MNT-001 | branchCoverage | Must | `build`, `tests` | 0009, 0021 | - | R |
| QR-MNT-002 | mutationScore | Must | `build`, `tests` | 0009, 0021 | - | R |
| QR-MNT-003 | propertyTests | Must | `tests` | 0009, 0019 | - | R |
| QR-MNT-004 | commentEverything | Must | `build` | 0021 | - | R |
| QR-MNT-005 | noDependencyCycle | Must | whole library, `build` | 0011, 0021, 0025, 0026 | - | R |
| QR-FLX-001 | supportedSystems | Must | `build` | 0001 | - | R |
| QR-FLX-002 | minimalDependencies | Must | `build` | 0001 | TH-25 | R |
| QR-FLX-003 | semanticVersioning | Must | `build` | - | - | R |
| QR-SAF-001 | stateLimitsOfUse | Must | `documentation` | 0008 | - | R |
| QR-LEG-001 | noWsgdMaterial | Must | `build`, `documentation` | 0007 | - | U, R |
| QR-LEG-002 | acceptedLicences | Must | `build` | 0024 | - | R |

## 9. Coverage

| Check | Result |
|---|---|
| Requirements with at least one component | 114 of 114 |
| Requirements with at least one planned test | 114 of 114 |
| Requirements with an acceptance criterion | 114 of 114 |
| Decisions linked to at least one requirement | 34 of 34 |
| Threats linked to at least one requirement | 32 of 32 |
| Constructs cited by at least one requirement | 85 of 85 |

## 10. Codes tested after version 0.5.0

These codes can arise when loading or decoding, but need parts that come later.

| Code | Waits for | Planned version |
|---|---|---|
| `INVALID_FORMAT` | The function `print` | 0.7.0 |

## 11. State of the requirements

State of the 108 requirements met so far, against their acceptance criterion, kept up
to date with the code: 97 are verified in full, and 11 in part.

A test checks the first table against the code: it lists every test class that
cites a requirement.

| Requirement | Test classes | State | Remains |
|---|---|---|---|
| FR-DSC-001 | `IncludeTest`, `ModelContentTest`, `ReadmeExampleTest`, `WsgdCodecTest` | Full | - |
| FR-DSC-002 | `ConstructSyntaxTest`, `MatrixLoadingTest`, `ModelContentTest`, `ObservedRulesTest` | Full | - |
| FR-DSC-003 | `DescriptionFaultsTest`, `SyntaxErrorTest` | Full | - |
| FR-DSC-004 | `ConditionTest`, `DescriptionFaultsTest` | Full | - |
| FR-DSC-005 | `IgnoredConstructTest`, `MatrixLoadingTest` | Full | - |
| FR-DSC-006 | `ConstantTest`, `EncodingContractTest`, `MainTypeDecodingTest`, `MainTypeEncodingTest`, `MatrixLoadingTest`, `RefusedMessageTest` | Full | - |
| FR-DSC-007 | `IncludeTest` | Full | - |
| FR-DSC-008 | `IgnoredConstructTest`, `MatrixLoadingTest`, `ValueEncodingTest` | Full | - |
| FR-DSC-009 | `DiagnosticTest`, `WsgdCodecTest` | Full | - |
| FR-DSC-010 | `ConstantTest`, `DescriptionFaultsTest`, `MainTypeDecodingTest`, `ModelContentTest`, `NumberConverterTest`, `ObservedSpecificationsTest`, `ObservedValuesTest` | Full | - |
| FR-MAP-001 | `IdentifierKeyTest`, `KeyBuilderTest`, `StructureDecodingTest` | Full | - |
| FR-MAP-002 | `KeyBuilderTest`, `StructureDecodingTest` | Full | - |
| FR-MAP-003 | `KeyBuilderTest`, `LoopTest`, `StructureDecodingTest` | Full | - |
| FR-MAP-004 | `BasicTypeDecodingTest` | Full | - |
| FR-MAP-005 | `ConditionTest`, `MainTypeDecodingTest` | Full | - |
| FR-MAP-006 | `IdentifierKeyTest`, `StructureDecodingTest` | Full | - |
| FR-MAP-007 | `ConditionTest` | Partial | Functions, whose variables stay out of the map |
| FR-MAP-008 | `BasicTypeDecodingTest`, `EnumConverterTest`, `ExpressionTransformationTest`, `NumberConverterTest`, `TransformationTest` | Full | - |
| FR-MAP-009 | `ByteOrderScopeTest`, `IdentifierKeyTest`, `RefusedMessageTest`, `RoundTripPropertyTest`, `WsgdComparisonTest` | Full | - |
| FR-DEC-001 | `DecodingContractTest`, `ReadmeExampleTest`, `StructureDecodingTest` | Full | - |
| FR-DEC-002 | `BasicTypeDecodingTest`, `BitReaderTest`, `NumberConverterTest`, `ObservedValuesTest`, `RefusedMessageTest`, `TextConverterTest` | Full | - |
| FR-DEC-003 | `BasicTypeDecodingTest`, `BitReaderTest`, `ByteOrderScopeTest`, `MainTypeDecodingTest`, `ObservedValuesTest`, `StructureDecodingTest` | Full | - |
| FR-DEC-004 | `ByteOrderScopeTest`, `IdentifierKeyTest`, `MainTypeDecodingTest`, `ReadmeExampleTest` | Full | - |
| FR-DEC-005 | `DecodingContractTest`, `MainTypeDecodingTest` | Full | - |
| FR-DEC-006 | `ComputedSizeTest`, `DecodingContractTest`, `MainTypeDecodingTest` | Full | - |
| FR-DEC-007 | `BasicTypeDecodingTest`, `NumberConverterTest`, `ObservedSpecificationsTest`, `TransformationTest` | Full | - |
| FR-DEC-008 | `ExpressionTransformationTest`, `NumberConverterTest`, `TransformationTest` | Full | - |
| FR-DEC-009 | `ConstantTest`, `NumberConverterTest`, `ObservedSpecificationsTest`, `ObservedValuesTest`, `TransformationTest` | Full | - |
| FR-DEC-010 | `EnumConverterTest`, `StructureDecodingTest` | Full | - |
| FR-DEC-011 | `StructureDecodingTest` | Full | - |
| FR-DEC-012 | `ComputedSizeTest`, `ObservedSpecificationsTest`, `StructureDecodingTest` | Full | - |
| FR-DEC-013 | `ConditionTest`, `MainTypeDecodingTest`, `ObservedSpecificationsTest` | Full | - |
| FR-DEC-014 | `LoopTest` | Full | - |
| FR-DEC-015 | `ConditionTest`, `ExpressionEvaluatorTest`, `ExpressionPropertyTest` | Partial | Functions |
| FR-DEC-016 | `ConditionTest` | Full | - |
| FR-DEC-018 | `BasicTypeDecodingTest` | Full | - |
| FR-DEC-020 | `BitReaderTest`, `DecodingContractTest` | Full | - |
| FR-DEC-021 | `DecodingContractTest`, `MainTypeDecodingTest` | Full | - |
| FR-DEC-022 | `DecodingContractTest`, `DecodingFuzz`, `MainTypeDecodingTest` | Full | - |
| FR-DEC-023 | `BasicTypeDecodingTest`, `StructureDecodingTest`, `TextConverterTest` | Full | - |
| FR-DEC-024 | `MainTypeDecodingTest` | Full | - |
| FR-DEC-025 | `ObservedValuesTest`, `StructureDecodingTest`, `TransformationTest` | Full | - |
| FR-DEC-026 | `ConditionTest`, `ConstantTest`, `ExpressionEvaluatorTest`, `ExpressionPropertyTest` | Full | - |
| FR-DEC-027 | `ConditionTest`, `ConstantTest` | Full | - |
| FR-DEC-028 | `ComputedSizeTest` | Full | - |
| FR-ENC-001 | `BitWriterTest`, `ByteOrderScopeTest`, `EncodingContractTest`, `ObservedValuesTest`, `ReadmeExampleTest`, `TextConverterTest`, `ValueEncodingTest` | Full | - |
| FR-ENC-002 | `ReadmeExampleTest`, `ValueEncodingTest` | Full | - |
| FR-ENC-003 | `NumberEncoderTest`, `ObservedSpecificationsTest`, `ValueEncodingTest` | Full | - |
| FR-ENC-004 | `ComputedLengthTest`, `RoundTripPropertyTest`, `TotalLengthEncodingTest` | Full | - |
| FR-ENC-005 | `ComputedLengthPropertyTest`, `ComputedLengthTest`, `LoopTest`, `TotalLengthEncodingTest` | Full | - |
| FR-ENC-006 | `ComputedLengthTest`, `TotalLengthEncodingTest` | Full | - |
| FR-ENC-007 | `ComputedLengthTest`, `TotalLengthEncodingTest` | Full | - |
| FR-ENC-008 | `ExpressionTransformationTest`, `NumberEncoderTest`, `ValueEncodingTest` | Full | - |
| FR-ENC-009 | `EnumConverterTest`, `MapValueTest`, `NumberEncoderTest`, `TextConverterTest`, `ValueEncodingTest` | Full | - |
| FR-ENC-010 | `ConstantTest`, `ObservedValuesTest`, `ValueEncodingTest` | Full | - |
| FR-ENC-011 | `EncodingContractTest`, `EncodingFuzz`, `EnumConverterTest`, `MapValueTest`, `NumberEncoderTest`, `TextConverterTest`, `ValueEncodingTest` | Full | - |
| FR-ENC-012 | `EncodingContractTest`, `ReadmeExampleTest` | Full | - |
| FR-ENC-013 | `ConditionTest` | Full | - |
| FR-ENC-014 | `ByteOrderScopeTest`, `ComputedLengthTest`, `ConditionTest`, `EncodingFuzz`, `MainTypeEncodingTest`, `RoundTripFuzz` | Full | - |
| FR-ENC-015 | `BitWriterTest`, `ValueEncodingTest` | Full | - |
| FR-ENC-016 | `ComputedLengthPropertyTest`, `ComputedLengthTest` | Full | - |
| FR-ENC-018 | `EncodingContractTest` | Partial | Internal frames, reading functions, and the code `NOT_ENCODABLE` |
| FR-ENC-019 | `BitWriterTest`, `EncodingContractTest`, `EncodingFuzz`, `TotalLengthEncodingTest` | Full | - |
| FR-ENC-020 | `IdentifierKeyTest`, `ReadmeExampleTest`, `RoundTripFuzz`, `RoundTripPropertyTest`, `RoundTripTest` | Partial | Constructs of the later versions |
| FR-ENC-021 | `ValueEncodingTest` | Full | - |
| FR-ENC-022 | `ByteOrderScopeTest`, `IdentifierKeyTest`, `MainTypeEncodingTest`, `ReadmeExampleTest` | Full | - |
| FR-ENC-023 | `ComputedLengthPropertyTest`, `ComputedLengthTest`, `LoopTest` | Full | - |
| FR-ENC-024 | `ComputedLengthPropertyTest`, `ComputedLengthTest`, `LoopTest` | Full | - |
| FR-ENC-025 | `ComputedLengthTest` | Full | - |
| FR-DIA-001 | `DiagnosticTest`, `DocumentedCodesTest`, `TotalLengthEncodingTest` | Full | - |
| FR-DIA-002 | `DecodingContractTest`, `DiagnosticCollectorTest`, `DiagnosticTest`, `EncodingContractTest`, `ReadmeExampleTest`, `WsgdCodecTest` | Full | - |
| FR-DIA-003 | `CodecFailureTest`, `DecodingContractTest`, `DescriptionFaultsTest`, `DocumentedCodesTest`, `EncodingContractTest`, `WsgdExceptionTest` | Partial | Codes of the later constructs |
| FR-DIA-004 | `DecodingContractTest`, `EncodingContractTest`, `MainTypeDecodingTest`, `WsgdCodecTest`, `WsgdExceptionTest` | Full | - |
| FR-CFG-001 | `BasicTypeDecodingTest`, `CodecOptionsTest`, `TextConverterTest` | Full | - |
| FR-CFG-002 | `CodecOptionsTest`, `LimitGuardTest`, `RefusedMessageTest` | Partial | Effect of the limit on internal frames |
| FR-CFG-003 | `CodecOptionsTest`, `IncludeTest`, `MatrixLoadingTest` | Partial | Error for a refused name, and value of an allowed one |
| FR-CFG-004 | `MatrixLoadingTest` | Full | - |
| FR-CFG-005 | `CodecOptionsTest`, `ObservedValuesTest`, `SourceReaderTest` | Full | - |
| QR-PER-001 | `LargeMessageTest` | Full | - |
| QR-PER-002 | `WsgdCodecTest` | Full | - |
| QR-COM-001 | `WsgdComparisonTest` | Partial | Constructs of the later versions |
| QR-INT-001 | `ReadmeExampleTest` | Full | - |
| QR-REL-001 | `AcceptedFormsTest`, `DecodingFuzz`, `EncodingContractTest`, `EncodingFuzz`, `LoadingFuzz`, `SyntaxErrorTest` | Full | - |
| QR-REL-002 | `DecodingContractTest`, `EncodingContractTest`, `ModelContentTest`, `WsgdCodecTest` | Full | - |
| QR-REL-003 | `DecodingContractTest`, `EncodingContractTest`, `WsgdCodecTest` | Full | - |
| QR-SEC-001 | `BitReaderTest`, `BitWriterTest`, `DecodingContractTest`, `DecodingFuzz`, `EncodingContractTest`, `EncodingFuzz` | Full | - |
| QR-SEC-002 | `AcceptedFormsTest`, `ComputedLengthTest`, `ComputedSizeTest`, `ConditionTest`, `ConstantTest`, `DecodingFuzz`, `DocumentedCodesTest`, `EncodingContractTest`, `ExpressionEvaluatorTest`, `IncludeTest`, `LargeMessageTest`, `LimitGuardTest`, `LoopTest`, `MapValueTest`, `ObservedRulesTest`, `ParserLimitsTest`, `RefusedMessageTest`, `SourceReaderTest` | Partial | Functions and internal frames |
| QR-SEC-003 | `BitReaderTest`, `BitWriterTest`, `ComputedLengthTest`, `ComputedSizeTest`, `DecodingFuzz`, `EncodingFuzz`, `RefusedMessageTest`, `TextConverterTest` | Full | - |
| QR-SEC-004 | `AcceptedFormsTest`, `DirectorySourceTest`, `WsgdCodecTest` | Full | - |
| QR-SEC-005 | `DescriptionFaultsTest`, `ExpressionEvaluatorTest`, `ExpressionPropertyTest`, `TransformationTest` | Full | - |
| QR-SEC-006 | `ConditionTest`, `DecodingContractTest`, `ExpressionEvaluatorTest`, `NumberEncoderTest`, `TransformationTest` | Partial | Texts of the later constructs |
| QR-SEC-007 | `ArchitectureTest` | Full | - |
| QR-SEC-008 | `DiagnosticTest`, `EncodingContractTest`, `EnumConverterTest`, `LoadingFuzz`, `SafeTextTest`, `SyntaxErrorTest` | Full | - |
| QR-SEC-010 | `DecodingContractTest`, `DiagnosticCollectorTest` | Full | - |
| QR-MNT-003 | `PropertyRunnerTest` | Full | - |
| QR-MNT-005 | `ArchitectureTest` | Full | - |

Requirements verified by the build or by a review, without a test class:

| Requirement | Verified by | State | Remains |
|---|---|---|---|
| QR-INT-002 | Javadoc check and review | Full | - |
| QR-SEC-011 | Search for vulnerabilities in each pull request, and workflow `release` | Full | - |
| QR-MNT-001 | JaCoCo, each build | Full | - |
| QR-MNT-002 | PIT, before each release | Full | - |
| QR-MNT-004 | Checkstyle, each build | Full | - |
| QR-FLX-001 | Continuous integration on Linux and Windows | Full | - |
| QR-FLX-002 | Maven Enforcer, each build | Full | - |
| QR-SEC-012 | `config/release/try-tags.sh` and `config/release/try-publication.sh`, in the workflow `release-check`; and the workflow `publish`, which checked version 0.3.0 with the public key of the project. For GitHub, the workflow `release`, and the attestation of the files of version 0.4.0, verified once downloaded | Full | - |
| QR-FLX-003 | Review | Partial | Comparison of the API, from 1.0.0 |
| QR-SAF-001 | Review of the README and of the Javadoc | Full | - |
| QR-LEG-001 | `WsgdTablesTest` | Full | - |
| QR-LEG-002 | Licence check, each build | Full | - |

**QR-PER-001.** Measured on 2027-01-02, on Linux with JDK 25 and two ARM processors (Cortex-A78). The time of
the library is divided by the time to fill a `LinkedHashMap` with the same keys, already
created. Each time is the median of 60 to 2,000 measures, after a warm-up. When encoding, the map
holds no length.

| Content | Decoding: 1,000, 10,000, 100,000 fields | Encoding: 1,000, 10,000, 100,000 fields |
|---|---|---|
| Array | 11.1, 6.9, 6.1 | 17.5, 11.1, 10.0 |
| Loop | 31.9, 23.3, 19.0 | 39.2, 29.3, 25.0 |
| Structures | 29.4, 22.8, 17.8 | 36.8, 29.2, 25.8 |
| Condition in a loop | 40.3, 29.9, 31.5 | 47.2, 35.6, 28.2 |
| Array whose size is a field | 9.2, 7.0, 5.7 | 24.4, 17.0, 19.4 |
| Array up to the end | 9.7, 7.3, 6.8 | 20.9, 15.9, 18.7 |
| One length for each two fields | 29.1, 25.5, 24.6 | 241.6, 207.8, 127.0 |

No ratio is larger than the one of 1,000 fields, where the requirement lets it double. The values of version 0.4.0
came from another machine: they cannot be compared. 100,000 fields took 36 to 193 ms to decode and 58 to 165 ms to
encode; the map alone took 6 to 8 ms. With 50,000 lengths to find, encoding took 1 s: each one costs about
20 microseconds. `LinearTimeMeasure` makes these measures, outside the ordinary build. In each build,
`LargeMessageTest` checks that the number of steps grows in proportion.

**Compatibility.** An application compiled with version 0.4.0, which loads, decodes and encodes, runs
with version 0.5.0 without being compiled again, on the class path as on the module path. Its
results change where the changelog says so. The public API has two more diagnostic codes, and nothing less.
