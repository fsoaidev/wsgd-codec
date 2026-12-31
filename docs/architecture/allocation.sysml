/* Allocation of requirements and of behaviour to the structure. */
package WsgdAllocation {
    private import WsgdStructure::*;
    private import WsgdBehavior::*;
    private import WsgdRequirements::*;

    /* Requirements satisfied by each element */

    /* Loading a description */
    satisfy loading.loadDescription by project.codec.loader;
    satisfy loading.parseEveryConstruct by project.codec.loader.parser;
    satisfy loading.locateSyntaxErrors by project.codec.loader.parser;
    satisfy loading.checkDefinitions by project.codec.loader.checker;
    satisfy loading.reportSkippedConstructs by project.codec.loader.checker;
    satisfy loading.reportSkippedConstructs by project.codec.diagnostics;
    satisfy loading.deferUnsupportedConstructs by project.codec.loader.checker;
    satisfy loading.deferUnsupportedConstructs by project.codec.evaluator;
    satisfy loading.deferUnsupportedConstructs by project.codec.decoder;
    satisfy loading.deferUnsupportedConstructs by project.codec.encoder;
    satisfy loading.refuseIncludeCycles by project.codec.loader.reader;
    satisfy loading.ignoreHide by project.codec.loader.checker;
    satisfy loading.exposeProtocolNames by project.codec.api;
    satisfy loading.checkNoStatementValues by project.codec.loader.checker;

    /* Value map */
    satisfy valueMap.dottedKeys by project.codec.keys;
    satisfy valueMap.indexedKeys by project.codec.keys;
    satisfy valueMap.uniqueKeys by project.codec.keys;
    satisfy valueMap.nullForNoStatement by project.codec.decoder;
    satisfy valueMap.noKeyOutsideMessage by project.codec.decoder;
    satisfy valueMap.messageOrder by project.codec.decoder;
    satisfy valueMap.variablesInMap by project.codec.decoder;
    satisfy valueMap.variablesInMap by project.codec.evaluator;
    satisfy valueMap.documentedJavaTypes by project.codec.converter;
    satisfy valueMap.identifierKey by project.codec.decoder;

    /* Decoding */
    satisfy decoding.decodeMessage by project.codec.decoder;
    satisfy decoding.decodeBasicTypes by project.codec.converter;
    satisfy decoding.decodeBasicTypes by project.codec.bits;
    satisfy decoding.applyByteOrder by project.codec.bits;
    satisfy decoding.readHeaderFirst by project.codec.decoder;
    satisfy decoding.decodeByDirection by project.codec.decoder;
    satisfy decoding.findMessageEnd by project.codec.decoder;
    satisfy decoding.compareNoStatementRaw by project.codec.converter;
    satisfy decoding.transformValues by project.codec.converter;
    satisfy decoding.tolerateOutOfRange by project.codec.converter;
    satisfy decoding.tolerateOutOfRange by project.codec.diagnostics;
    satisfy decoding.tolerateUnknownEnum by project.codec.converter;
    satisfy decoding.tolerateUnknownEnum by project.codec.diagnostics;
    satisfy decoding.decodeBitfields by project.codec.decoder;
    satisfy decoding.decodeBitfields by project.codec.bits;
    satisfy decoding.decodeArrays by project.codec.decoder;
    satisfy decoding.decodeSelectedContent by project.codec.decoder;
    satisfy decoding.decodeLoops by project.codec.decoder;
    satisfy decoding.evaluateExpressions by project.codec.evaluator;
    satisfy decoding.keepGlobalDataPerMessage by project.codec.evaluator;
    satisfy decoding.moveWithinMessage by project.codec.bits;
    satisfy decoding.returnSubProtocolBytes by project.codec.decoder;
    satisfy decoding.readThroughDecoders by project.codec.decoder;
    satisfy decoding.readThroughDecoders by project.codec.bits;
    satisfy decoding.reportTruncation by project.codec.bits;
    satisfy decoding.reportRemainder by project.codec.decoder;
    satisfy decoding.updateDecodePosition by project.codec.decoder;
    satisfy decoding.reportDiscardedBits by project.codec.decoder;
    satisfy decoding.checkHeaderLength by project.codec.decoder;
    satisfy decoding.resolveAliases by project.codec.loader.checker;
    satisfy decoding.refuseImpossibleResults by project.codec.evaluator;
    satisfy decoding.checkAssignedValues by project.codec.evaluator;
    satisfy decoding.checkAssignedValues by project.codec.converter;
    satisfy decoding.skipInvalidSizes by project.codec.evaluator;
    satisfy decoding.skipInvalidSizes by project.codec.decoder;
    satisfy decoding.skipInvalidSizes by project.codec.diagnostics;

    /* Encoding */
    satisfy encoding.encodeMessage by project.codec.encoder;
    satisfy encoding.writeDefaults by project.codec.encoder;
    satisfy encoding.writeNoStatementRaw by project.codec.converter;
    satisfy encoding.computeLengths by project.codec.lengthSolver;
    satisfy encoding.keepConsistentLength by project.codec.lengthSolver;
    satisfy encoding.refuseUnknownLength by project.codec.lengthSolver;
    satisfy encoding.refuseNonInvertibleLength by project.codec.lengthSolver;
    satisfy encoding.invertTransformations by project.codec.converter;
    satisfy encoding.refuseOverflow by project.codec.converter;
    satisfy encoding.refuseOutOfRange by project.codec.converter;
    satisfy encoding.refuseWrongTypes by project.codec.converter;
    satisfy encoding.reportUnusedKeys by project.codec.encoder;
    satisfy encoding.reportUnusedKeys by project.codec.diagnostics;
    satisfy encoding.recomputeVariables by project.codec.encoder;
    satisfy encoding.recomputeVariables by project.codec.evaluator;
    satisfy encoding.selectWrittenBranches by project.codec.encoder;
    satisfy encoding.writeZeroPadding by project.codec.bits;
    satisfy encoding.countElementsFromKeys by project.codec.keys;
    satisfy encoding.countElementsFromKeys by project.codec.encoder;
    satisfy encoding.refuseConflictingWrites by project.codec.bits;
    satisfy encoding.refuseEncodingThroughDecoders by project.codec.encoder;
    satisfy encoding.restoreEncodePosition by project.codec.encoder;
    satisfy encoding.roundTrip by project.codec.encoder;
    satisfy encoding.roundTrip by project.codec.decoder;
    satisfy encoding.reportInvalidDefaults by project.codec.encoder;
    satisfy encoding.reportInvalidDefaults by project.codec.diagnostics;
    satisfy encoding.requireMessageIdentifier by project.codec.encoder;
    satisfy encoding.encodeLoops by project.codec.encoder;
    satisfy encoding.encodeLoops by project.codec.evaluator;
    satisfy encoding.padShortTexts by project.codec.lengthSolver;
    satisfy encoding.padShortTexts by project.codec.converter;
    satisfy encoding.checkOpenContent by project.codec.encoder;

    /* Diagnostics and errors */
    satisfy reporting.describeDiagnostics by project.codec.diagnostics;
    satisfy reporting.returnDiagnostics by project.codec.api;
    satisfy reporting.returnDiagnostics by project.codec.diagnostics;
    satisfy reporting.describeErrors by project.codec.failure;
    satisfy reporting.describeErrors by project.codec.api;
    satisfy reporting.keepDiagnosticsOnFailure by project.codec.api;
    satisfy reporting.keepDiagnosticsOnFailure by project.codec.diagnostics;

    /* Configuration */
    satisfy configuration.configureCharset by project.codec.api;
    satisfy configuration.configureCharset by project.codec.converter;
    satisfy configuration.configureLimits by project.codec.api;
    satisfy configuration.configureLimits by project.codec.limits;
    satisfy configuration.allowEnvironmentNames by project.codec.api;
    satisfy configuration.allowEnvironmentNames by project.codec.evaluator;
    satisfy configuration.reportMachineDependency by project.codec.loader.checker;
    satisfy configuration.configureDescriptionCharset by project.codec.api;
    satisfy configuration.configureDescriptionCharset by project.codec.loader.reader;

    /* ISO/IEC 25010: functional suitability */
    satisfy functionalSuitability.testEveryConstruct by project.tests;

    /* ISO/IEC 25010: performance efficiency */
    satisfy performanceEfficiency.linearTime by project.codec.decoder;
    satisfy performanceEfficiency.linearTime by project.codec.encoder;
    satisfy performanceEfficiency.linearTime by project.tests;
    satisfy performanceEfficiency.reuseDescription by project.codec.loader;
    satisfy performanceEfficiency.noSlowdown by project.build;

    /* ISO/IEC 25010: compatibility */
    satisfy compatibility.matchWsgd by project.tests;

    /* ISO/IEC 25010: interaction capability */
    satisfy interactionCapability.shortFirstUse by project.codec.api;
    satisfy interactionCapability.documentPublicApi by project.codec.api;
    satisfy interactionCapability.documentPublicApi by project.documentation;

    /* ISO/IEC 25010: reliability */
    satisfy reliability.onlyDocumentedErrors by project.codec.api;
    satisfy reliability.onlyDocumentedErrors by project.tests;
    satisfy reliability.threadSafeDescription by project.codec.model;
    satisfy reliability.threadSafeDescription by project.codec.loader.checker;
    satisfy reliability.threadSafeDescription by project.codec.api;
    satisfy reliability.reproducibleResults by project.codec.evaluator;

    /* ISO/IEC 25010: security */
    satisfy security.stayInBounds by project.codec.bits;
    satisfy security.enforceLimits by project.codec.limits;
    satisfy security.checkBeforeAllocation by project.codec.limits;
    satisfy security.checkBeforeAllocation by project.codec.bits;
    satisfy security.confineIncludes by project.codec.loader.reader;
    satisfy security.exactArithmetic by project.codec.evaluator;
    satisfy security.noContentInTexts by project.codec.diagnostics;
    satisfy security.noOtherAccess by project.build;
    satisfy security.escapeNamesInTexts by project.codec.failure;
    satisfy security.escapeNamesInTexts by project.codec.diagnostics;
    satisfy security.restrictFormats by project.codec.evaluator;
    satisfy security.boundDiagnostics by project.codec.diagnostics;
    satisfy security.checkDependencies by project.build;
    satisfy security.proveOrigin by project.build;

    /* ISO/IEC 25010: maintainability */
    satisfy maintainability.branchCoverage by project.build;
    satisfy maintainability.branchCoverage by project.tests;
    satisfy maintainability.mutationScore by project.build;
    satisfy maintainability.mutationScore by project.tests;
    satisfy maintainability.propertyTests by project.tests;
    satisfy maintainability.commentEverything by project.build;
    satisfy maintainability.noDependencyCycle by project.codec;
    satisfy maintainability.noDependencyCycle by project.build;

    /* ISO/IEC 25010: flexibility */
    satisfy flexibility.supportedSystems by project.build;
    satisfy flexibility.minimalDependencies by project.build;
    satisfy flexibility.semanticVersioning by project.build;

    /* ISO/IEC 25010: safety */
    satisfy safety.stateLimitsOfUse by project.documentation;

    /* Legal constraint */
    satisfy legal.noWsgdMaterial by project.build;
    satisfy legal.noWsgdMaterial by project.documentation;
    satisfy legal.acceptedLicences by project.build;

    /* Actions performed by each component */
    action runLoadDescription : LoadDescription;
    allocate runLoadDescription.readFiles to project.codec.loader.reader;
    allocate runLoadDescription.parseText to project.codec.loader.parser;
    allocate runLoadDescription.resolveNames to project.codec.loader.checker;
    allocate runLoadDescription.classifyConstructs to project.codec.loader.checker;
    allocate runLoadDescription.analyseLengths to project.codec.lengthSolver;
    allocate runLoadDescription.freezeDescription to project.codec.loader.checker;
    action runDecodeMessage : DecodeMessage;
    allocate runDecodeMessage.openOperation to project.codec.decoder;
    allocate runDecodeMessage.peekHeader to project.codec.decoder;
    allocate runDecodeMessage.findMessageEnd to project.codec.decoder;
    allocate runDecodeMessage.selectMainType to project.codec.decoder;
    allocate runDecodeMessage.decodeContent.selectField to project.codec.evaluator;
    allocate runDecodeMessage.decodeContent.readRawValue to project.codec.bits;
    allocate runDecodeMessage.decodeContent.compareNoStatement to project.codec.converter;
    allocate runDecodeMessage.decodeContent.transformValue to project.codec.converter;
    allocate runDecodeMessage.decodeContent.checkValue to project.codec.converter;
    allocate runDecodeMessage.decodeContent.storeEntry to project.codec.keys;
    allocate runDecodeMessage.checkRemainder to project.codec.decoder;
    allocate runDecodeMessage.commitPosition to project.codec.decoder;
    allocate runDecodeMessage.restorePosition to project.codec.decoder;
    action runEncodeMessage : EncodeMessage;
    allocate runEncodeMessage.openOperation to project.codec.encoder;
    allocate runEncodeMessage.indexMap to project.codec.keys;
    allocate runEncodeMessage.computeKnownLengths to project.codec.lengthSolver;
    allocate runEncodeMessage.selectMainType to project.codec.encoder;
    allocate runEncodeMessage.writeContent.selectField to project.codec.evaluator;
    allocate runEncodeMessage.writeContent.chooseValue to project.codec.encoder;
    allocate runEncodeMessage.writeContent.checkValue to project.codec.converter;
    allocate runEncodeMessage.writeContent.invertTransformation to project.codec.converter;
    allocate runEncodeMessage.writeContent.writeBits to project.codec.bits;
    allocate runEncodeMessage.solvePendingLengths to project.codec.lengthSolver;
    allocate runEncodeMessage.patchLengths to project.codec.bits;
    allocate runEncodeMessage.checkConsistency to project.codec.evaluator;
    allocate runEncodeMessage.checkHeader to project.codec.encoder;
    allocate runEncodeMessage.reportUnusedKeys to project.codec.encoder;
    allocate runEncodeMessage.commitPosition to project.codec.encoder;
    allocate runEncodeMessage.restorePosition to project.codec.encoder;
}
