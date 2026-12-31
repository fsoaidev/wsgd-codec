/* Behaviour of the three operations. */
package WsgdBehavior {
    private import WsgdInterfaces::*;

    action def LoadDescription {
        in item options : CodecOptions;
        out item result : LoadResult[0..1];
        out item error : CodecError[0..1];

        first start;
        then action readFiles { doc /* Read the protocol file and its includes. Refuse paths outside the root, cycles, and files over the limits. */ }
        then action parseText { doc /* Build the syntax trees. Stop at the first syntax error, with its location. */ }
        then action resolveNames { doc /* Link types, fields, functions and header members. */ }
        then action classifyConstructs { doc /* Emit INFO or WARNING for the constructs marked Skip or Fail in the construct matrix. */ }
        then action analyseLengths { doc /* Find the length fields, what they measure, and whether their expression can be inverted. */ }
        then action freezeDescription { doc /* Build the immutable description. */ }
        then action calculateConstants { doc /* Evaluate the constants and the specifications once. Put the results in the place of the expressions. Refuse a value that is wrong. */ }
        then done;
    }

    action def DecodeMessage {
        in ref item description : Description;
        in attribute direction : Direction[0..1];
        inout item buffer : MessageBuffer;
        out item result : DecodeResult[0..1];
        out item error : CodecError[0..1];

        first start;
        then action openOperation { doc /* Note the initial position. Create variables, global data, counters and collector for this call. */ }
        then action peekHeader { doc /* Read the header without filling the map, to obtain the identifier and the length. */ }
        then action findMessageEnd { doc /* Use the total length, or else the buffer limit. Refuse an end after the limit. */ }
        then action selectMainType { doc /* Use the main type, or the one of the given direction. If one field of the header chooses its content, put its value first in the map, under the key @id. */ }
        then action decodeContent {
            doc /* From the start of the message, header included, repeat for each field met. Start with the same byte order as peekHeader; each byte_order applies from its place. */
            first start;
            then action selectField { doc /* Evaluate conditions, switches and loops. */ }
            then action readRawValue { doc /* Read the bits, in the byte order of the field. */ }
            then action compareNoStatement { doc /* Raw value equal to ns: the entry is null, and the next two steps are skipped. */ }
            then action transformValue { doc /* Apply quantum, offset or expression. */ }
            then action checkValue { doc /* Outside the ranges or the enum: keep the value and emit a WARNING. */ }
            then action storeEntry { doc /* Add the key and the value to the map, and make the value known to expressions. */ }
            then done;
        }
        then action checkRemainder { doc /* Emit a WARNING if bytes remain before the message end. */ }
        then action commitPosition { doc /* Set the position to the message end. */ }
        then done;

        action restorePosition { doc /* On any error: set the position to its initial value and return the error. */ }
    }

    action def EncodeMessage {
        in ref item description : Description;
        in attribute direction : Direction[0..1];
        in item values : ValueMap;
        inout item buffer : MessageBuffer;
        out item result : EncodeResult[0..1];
        out item error : CodecError[0..1];

        first start;
        then action openOperation { doc /* Note the initial position. Create the state of this call. */ }
        then action indexMap { doc /* Read the keys, check the indexes against the limits, and count the elements of each array. */ }
        then action computeKnownLengths { doc /* Note which fields give a size, and what the map gives for them. A condition sees the fields already written. It takes the value of the map for a length that no content written so far measures. */ }
        then action selectMainType { doc /* Use the main type, or the one of the given direction. If one field of the header chooses its content, the key @id of the map gives the case. Missing key, or no case: error. */ }
        then action writeContent {
            doc /* From the start of the message, repeat for each field met. */
            first start;
            then action selectField { doc /* Evaluate conditions, switches and loops on the values already written. */ }
            then action chooseValue { doc /* Identifier: value of @id; another value given for its field is an error. Other fields: value of the map; or else ns, written raw; or else 0. Never applies to a length. */ }
            then action checkValue { doc /* Wrong type, range or enum member: error. */ }
            then action invertTransformation { doc /* Find the raw value: the nearest one for a linear transformation, or else the only one that gives the value. */ }
            then action writeBits { doc /* Write the bits. For a length not yet known, reserve its place. For a content with a size, note the condition that it puts on its length. */ }
            then done;
        }
        then action solvePendingLengths { doc /* Keep the value of the map if it meets every condition. Otherwise use the only value possible, or fail. */ }
        then action patchLengths { doc /* Write the lengths in their reserved places. */ }
        then action checkConsistency { doc /* Check that each length already used by a condition has the value then used, and that a reader stops at the same place in each content that goes up to the end. Otherwise fail. */ }
        then action checkHeader { doc /* Read the header again. A reader must find the value of @id and choose the same content. Otherwise fail. */ }
        then action reportUnusedKeys { doc /* Emit a WARNING for each key that matches no field. */ }
        then action commitPosition { doc /* Set the position after the message. */ }
        then done;

        action restorePosition { doc /* On any error: set the position to its initial value and return the error. */ }
    }
}
