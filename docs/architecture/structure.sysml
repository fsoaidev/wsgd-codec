/* Internal structure of the library, and its dependencies. */
package WsgdStructure {
    private import WsgdInterfaces::*;

    /* Shared model */
    part def DescriptionModel {
        doc /* Checked, immutable description. Built by the loader, read by the engine. Depends on nothing. */
    }

    /* Loading layer */
    part def SourceReader {
        doc /* Reads description files, only inside the root directory. */
    }
    part def DescriptionParser {
        doc /* Turns text into syntax trees, using ANTLR grammars. */
    }
    part def DescriptionChecker {
        doc /* Resolves names, checks rules, classifies ignored constructs, and builds the immutable description. */
    }
    part def DescriptionLoader {
        port source : SourcePort;
        part reader : SourceReader;
        part parser : DescriptionParser;
        part checker : DescriptionChecker;
    }

    /* Engine layer */
    part def MessageDecoder {
        doc /* Reads the buffer, for each field of the walk. */
    }
    part def MessageEncoder {
        doc /* Chooses the message from the map, then writes the buffer, for each field of the walk. */
    }
    part def ExpressionEvaluator {
        doc /* Walks a content, for decoding as for encoding. Evaluates expressions and functions; keeps variables for one operation. Calculates the constants once, after the loading. */
        port environment : EnvironmentPort;
    }
    part def LengthSolver {
        doc /* Reads the expressions that give a length, for loading, decoding and encoding. The encoder finds the values of their fields with it. */
    }

    /* Support layer */
    part def FailureSignal {
        doc /* Carries a failure to the entry point, which turns it into a public exception. Builds safe texts. */
    }
    part def ValueConverter {
        doc /* Converts between bits, raw values, decoded values and Java types, in both directions. */
    }
    part def KeyBuilder {
        doc /* Builds and reads the keys of the value map. */
    }
    part def BitAccess {
        doc /* Reads and writes bits, with a bounds check on each access. */
    }
    part def DiagnosticCollector {
        doc /* Keeps diagnostics in order, up to a limit. */
    }
    part def LimitGuard {
        doc /* Counts work and refuses to exceed a limit. */
    }

    /* API layer */
    part def DiagnosticTypes {
        doc /* Diagnostics and places in a description. Java package api.diagnostic, exported. */
    }
    part def OptionTypes {
        doc /* Options and limits. Java package api.option, exported. */
    }
    part def ProviderInterface {
        doc /* What applications implement: the source of the description files. Java package spi, exported. */
    }
    part def CodecApi {
        doc /* Entry points, results, exceptions and codes. Java package api, exported. */
        port loading : LoadPort;
        port decoding : DecodePort;
        port encoding : EncodePort;
        part diagnosticTypes : DiagnosticTypes;
        part optionTypes : OptionTypes;
    }

    part def WsgdCodec {
        doc /* The library. Holds no state between two operations. */
        port loading : LoadPort;
        port decoding : DecodePort;
        port encoding : EncodePort;
        port source : SourcePort;
        port environment : EnvironmentPort;

        part api : CodecApi;
        part spi : ProviderInterface;
        part model : DescriptionModel;
        part loader : DescriptionLoader;
        part decoder : MessageDecoder;
        part encoder : MessageEncoder;
        part evaluator : ExpressionEvaluator;
        part lengthSolver : LengthSolver;
        part converter : ValueConverter;
        part keys : KeyBuilder;
        part bits : BitAccess;
        part failure : FailureSignal;
        part diagnostics : DiagnosticCollector;
        part limits : LimitGuard;

        bind loading = api.loading;
        bind decoding = api.decoding;
        bind encoding = api.encoding;
        bind source = loader.source;
        bind environment = evaluator.environment;

        /* Allowed dependencies. Any other one is a design fault; there is no cycle.
           Every component may also use the data types of the API: those of api.diagnosticTypes and
           api.optionTypes, and three types of api that depend on nothing: the error codes, the direction
           and the protocol names. These parts and spi never use api nor an internal component.
           Only the API uses the public exceptions. */
        dependency from api to spi, model, loader, evaluator, decoder, encoder, failure, diagnostics;
        dependency from loader to spi, model, lengthSolver, failure, diagnostics, limits;
        dependency from decoder to model, evaluator, lengthSolver, converter, keys, bits, failure, diagnostics, limits;
        dependency from encoder to model, evaluator, lengthSolver, converter, keys, bits, failure, diagnostics, limits;
        dependency from evaluator to model, converter, keys, bits, failure, diagnostics, limits;
        dependency from lengthSolver to model, failure;
        dependency from converter to model, bits, failure;
        dependency from bits to limits, failure;
        dependency from keys to failure;
        dependency from diagnostics to failure;
        dependency from limits to failure;
    }

    /* Project elements that satisfy the requirements on the process */
    part def BuildPipeline { doc /* Build, continuous integration and release checks. */ }
    part def TestSuite { doc /* Unit, property, fuzzing and end-to-end tests. */ }
    part def Documentation { doc /* README, Javadoc and design documents. */ }
    part def Project {
        part codec : WsgdCodec;
        part build : BuildPipeline;
        part tests : TestSuite;
        part documentation : Documentation;
    }
    part project : Project;
}
