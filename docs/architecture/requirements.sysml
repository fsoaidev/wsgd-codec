/* Requirements by identifier and short name.
 * The reference text, priority and acceptance criterion are in
 * docs/requirements; they are not copied here, to keep a single source. */
package WsgdRequirements {
    requirement loading {
        doc /* Loading a description */
        requirement <'FR-DSC-001'> loadDescription;
        requirement <'FR-DSC-002'> parseEveryConstruct;
        requirement <'FR-DSC-003'> locateSyntaxErrors;
        requirement <'FR-DSC-004'> checkDefinitions;
        requirement <'FR-DSC-005'> reportSkippedConstructs;
        requirement <'FR-DSC-006'> deferUnsupportedConstructs;
        requirement <'FR-DSC-007'> refuseIncludeCycles;
        requirement <'FR-DSC-008'> ignoreHide;
        requirement <'FR-DSC-009'> exposeProtocolNames;
        requirement <'FR-DSC-010'> checkNoStatementValues;
    }
    requirement valueMap {
        doc /* Value map */
        requirement <'FR-MAP-001'> dottedKeys;
        requirement <'FR-MAP-002'> indexedKeys;
        requirement <'FR-MAP-003'> uniqueKeys;
        requirement <'FR-MAP-004'> nullForNoStatement;
        requirement <'FR-MAP-005'> noKeyOutsideMessage;
        requirement <'FR-MAP-006'> messageOrder;
        requirement <'FR-MAP-007'> variablesInMap;
        requirement <'FR-MAP-008'> documentedJavaTypes;
        requirement <'FR-MAP-009'> identifierKey;
    }
    requirement decoding {
        doc /* Decoding */
        requirement <'FR-DEC-001'> decodeMessage;
        requirement <'FR-DEC-002'> decodeBasicTypes;
        requirement <'FR-DEC-003'> applyByteOrder;
        requirement <'FR-DEC-004'> readHeaderFirst;
        requirement <'FR-DEC-005'> decodeByDirection;
        requirement <'FR-DEC-006'> findMessageEnd;
        requirement <'FR-DEC-007'> compareNoStatementRaw;
        requirement <'FR-DEC-008'> transformValues;
        requirement <'FR-DEC-009'> tolerateOutOfRange;
        requirement <'FR-DEC-010'> tolerateUnknownEnum;
        requirement <'FR-DEC-011'> decodeBitfields;
        requirement <'FR-DEC-012'> decodeArrays;
        requirement <'FR-DEC-013'> decodeSelectedContent;
        requirement <'FR-DEC-014'> decodeLoops;
        requirement <'FR-DEC-015'> evaluateExpressions;
        requirement <'FR-DEC-016'> keepGlobalDataPerMessage;
        requirement <'FR-DEC-017'> moveWithinMessage;
        requirement <'FR-DEC-018'> returnSubProtocolBytes;
        requirement <'FR-DEC-019'> readThroughDecoders;
        requirement <'FR-DEC-020'> reportTruncation;
        requirement <'FR-DEC-021'> reportRemainder;
        requirement <'FR-DEC-022'> updateDecodePosition;
        requirement <'FR-DEC-023'> reportDiscardedBits;
        requirement <'FR-DEC-024'> checkHeaderLength;
        requirement <'FR-DEC-025'> resolveAliases;
        requirement <'FR-DEC-026'> refuseImpossibleResults;
        requirement <'FR-DEC-027'> checkAssignedValues;
        requirement <'FR-DEC-028'> skipInvalidSizes;
    }
    requirement encoding {
        doc /* Encoding */
        requirement <'FR-ENC-001'> encodeMessage;
        requirement <'FR-ENC-002'> writeDefaults;
        requirement <'FR-ENC-003'> writeNoStatementRaw;
        requirement <'FR-ENC-004'> computeLengths;
        requirement <'FR-ENC-005'> keepConsistentLength;
        requirement <'FR-ENC-006'> refuseUnknownLength;
        requirement <'FR-ENC-007'> refuseNonInvertibleLength;
        requirement <'FR-ENC-008'> invertTransformations;
        requirement <'FR-ENC-009'> refuseOverflow;
        requirement <'FR-ENC-010'> refuseOutOfRange;
        requirement <'FR-ENC-011'> refuseWrongTypes;
        requirement <'FR-ENC-012'> reportUnusedKeys;
        requirement <'FR-ENC-013'> recomputeVariables;
        requirement <'FR-ENC-014'> selectWrittenBranches;
        requirement <'FR-ENC-015'> writeZeroPadding;
        requirement <'FR-ENC-016'> countElementsFromKeys;
        requirement <'FR-ENC-017'> refuseConflictingWrites;
        requirement <'FR-ENC-018'> refuseEncodingThroughDecoders;
        requirement <'FR-ENC-019'> restoreEncodePosition;
        requirement <'FR-ENC-020'> roundTrip;
        requirement <'FR-ENC-021'> reportInvalidDefaults;
        requirement <'FR-ENC-022'> requireMessageIdentifier;
        requirement <'FR-ENC-023'> encodeLoops;
        requirement <'FR-ENC-024'> padShortTexts;
        requirement <'FR-ENC-025'> checkOpenContent;
    }
    requirement reporting {
        doc /* Diagnostics and errors */
        requirement <'FR-DIA-001'> describeDiagnostics;
        requirement <'FR-DIA-002'> returnDiagnostics;
        requirement <'FR-DIA-003'> describeErrors;
        requirement <'FR-DIA-004'> keepDiagnosticsOnFailure;
    }
    requirement configuration {
        doc /* Configuration */
        requirement <'FR-CFG-001'> configureCharset;
        requirement <'FR-CFG-002'> configureLimits;
        requirement <'FR-CFG-003'> allowEnvironmentNames;
        requirement <'FR-CFG-004'> reportMachineDependency;
        requirement <'FR-CFG-005'> configureDescriptionCharset;
    }
    requirement functionalSuitability {
        doc /* ISO/IEC 25010: functional suitability */
        requirement <'QR-FUN-001'> testEveryConstruct;
    }
    requirement performanceEfficiency {
        doc /* ISO/IEC 25010: performance efficiency */
        requirement <'QR-PER-001'> linearTime;
        requirement <'QR-PER-002'> reuseDescription;
        requirement <'QR-PER-003'> noSlowdown;
    }
    requirement compatibility {
        doc /* ISO/IEC 25010: compatibility */
        requirement <'QR-COM-001'> matchWsgd;
    }
    requirement interactionCapability {
        doc /* ISO/IEC 25010: interaction capability */
        requirement <'QR-INT-001'> shortFirstUse;
        requirement <'QR-INT-002'> documentPublicApi;
    }
    requirement reliability {
        doc /* ISO/IEC 25010: reliability */
        requirement <'QR-REL-001'> onlyDocumentedErrors;
        requirement <'QR-REL-002'> threadSafeDescription;
        requirement <'QR-REL-003'> reproducibleResults;
    }
    requirement security {
        doc /* ISO/IEC 25010: security */
        requirement <'QR-SEC-001'> stayInBounds;
        requirement <'QR-SEC-002'> enforceLimits;
        requirement <'QR-SEC-003'> checkBeforeAllocation;
        requirement <'QR-SEC-004'> confineIncludes;
        requirement <'QR-SEC-005'> exactArithmetic;
        requirement <'QR-SEC-006'> noContentInTexts;
        requirement <'QR-SEC-007'> noOtherAccess;
        requirement <'QR-SEC-008'> escapeNamesInTexts;
        requirement <'QR-SEC-009'> restrictFormats;
        requirement <'QR-SEC-010'> boundDiagnostics;
        requirement <'QR-SEC-011'> checkDependencies;
        requirement <'QR-SEC-012'> proveOrigin;
    }
    requirement maintainability {
        doc /* ISO/IEC 25010: maintainability */
        requirement <'QR-MNT-001'> branchCoverage;
        requirement <'QR-MNT-002'> mutationScore;
        requirement <'QR-MNT-003'> propertyTests;
        requirement <'QR-MNT-004'> commentEverything;
        requirement <'QR-MNT-005'> noDependencyCycle;
    }
    requirement flexibility {
        doc /* ISO/IEC 25010: flexibility */
        requirement <'QR-FLX-001'> supportedSystems;
        requirement <'QR-FLX-002'> minimalDependencies;
        requirement <'QR-FLX-003'> semanticVersioning;
    }
    requirement safety {
        doc /* ISO/IEC 25010: safety */
        requirement <'QR-SAF-001'> stateLimitsOfUse;
    }
    requirement legal {
        doc /* Legal constraint */
        requirement <'QR-LEG-001'> noWsgdMaterial;
        requirement <'QR-LEG-002'> acceptedLicences;
    }
}
