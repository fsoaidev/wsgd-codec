/* Items exchanged with the library, and the ports that carry them. The Java package of each public type is named. */
package WsgdInterfaces {
    private import ScalarValues::*;
    private import Base::Anything;

    /* Input and output data */
    item def DescriptionText {
        doc /* Text of one protocol file or format file. */
        attribute path : String;
        attribute content : String;
    }
    item def MessageBuffer {
        doc /* Bytes to read or to fill, between a position and a limit. */
        attribute position : Natural;
        attribute limit : Natural;
    }
    item def ValueMap {
        doc /* Flat map. A null value means "no statement"; a missing key means "not in the message". The reserved key @id gives the message identifier. */
        item entries : ValueEntry[0..*] ordered;
    }
    item def ValueEntry {
        attribute key : String;
        attribute value : Anything[0..1];
    }

    /* Configuration: package api.option, except the direction, in api */
    enum def Direction { enum fromSide; enum toSide; }
    item def CodecOptions {
        attribute stringCharset : String;
        attribute descriptionCharset : String;
        attribute allowedEnvironmentNames : String[0..*];
        item limits : LimitSet;
    }
    item def LimitSet {
        doc /* Default values are in docs/requirements/quality-requirements.md, section 11. */
        attribute descriptionFileSize : Positive;
        attribute includedFiles : Positive;
        attribute textNesting : Positive;
        attribute messageNesting : Positive;
        attribute iterations : Positive;
        attribute evaluationSteps : Positive;
        attribute mapEntries : Positive;
        attribute textLength : Positive;
        attribute internalFrameSize : Positive;
        attribute keptDiagnostics : Positive;
    }

    /* Reporting: package api.diagnostic, except the errors, in api */
    enum def DiagnosticLevel { enum info; enum warning; }
    item def Location {
        attribute file : String;
        attribute line : Positive;
        attribute column : Positive;
    }
    abstract item def Report {
        attribute code : String;
        attribute text : String;
        attribute key : String[0..1];
        attribute bitOffset : Natural[0..1];
        item location : Location[0..1];
    }
    item def Diagnostic :> Report {
        attribute level : DiagnosticLevel;
    }
    item def CodecError :> Report {
        doc /* Stops the operation. Carries the diagnostics emitted before it. */
        item earlierDiagnostics : Diagnostic[0..*] ordered;
    }

    /* Results: package api. The description is internal */
    item def LoadResult {
        ref item description : Description;
        item diagnostics : Diagnostic[0..*] ordered;
    }
    item def DecodeResult {
        item values : ValueMap;
        item diagnostics : Diagnostic[0..*] ordered;
    }
    item def EncodeResult {
        attribute writtenBytes : Natural;
        item diagnostics : Diagnostic[0..*] ordered;
    }
    item def Description {
        doc /* Checked, immutable form of a description. Shared by all operations. */
        attribute protocolName : String[0..1];
        attribute protocolShortName : String[0..1];
        attribute protocolAbbreviation : String[0..1];
    }

    /* Ports, seen from the library */
    port def LoadPort {
        in item options : CodecOptions;
        out item result : LoadResult[0..1];
        out item error : CodecError[0..1];
    }
    port def DecodePort {
        in ref item description : Description;
        in attribute direction : Direction[0..1];
        inout item buffer : MessageBuffer;
        out item result : DecodeResult[0..1];
        out item error : CodecError[0..1];
    }
    port def EncodePort {
        in ref item description : Description;
        in attribute direction : Direction[0..1];
        in item values : ValueMap;
        inout item buffer : MessageBuffer;
        out item result : EncodeResult[0..1];
        out item error : CodecError[0..1];
    }
    port def SourcePort {
        doc /* Served by the interface of the package spi, or by the folder source of the package api. */
        in item text : DescriptionText[0..*];
    }
    port def EnvironmentPort {
        doc /* Closed unless the caller allows a name. */
        in attribute value : String[0..1];
    }
}
