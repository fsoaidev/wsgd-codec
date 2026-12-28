/*
 * Copyright 2026 fsoaidev
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.fsoaidev.wsgdcodec.internal.evaluator;

import io.github.fsoaidev.wsgdcodec.api.ErrorCode;
import io.github.fsoaidev.wsgdcodec.api.MessageDirection;
import io.github.fsoaidev.wsgdcodec.api.option.CodecOptions;
import io.github.fsoaidev.wsgdcodec.internal.converter.Converted;
import io.github.fsoaidev.wsgdcodec.internal.converter.EnumConverter;
import io.github.fsoaidev.wsgdcodec.internal.converter.NumberConverter;
import io.github.fsoaidev.wsgdcodec.internal.converter.TextConverter;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.ByteOrder;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.List;
import java.util.Optional;

/**
 * Description with all that its messages share, ready to be used. Threads can share it: nothing in it changes.
 */
public final class PreparedDescription {

    /** How to find the content of a message. */
    private final MessageLayout layout;

    /** Finds the types. */
    private final TypeResolver types;

    /** Finds the names of the values of the enums. */
    private final EnumConverter enums;

    /** Converts the texts. */
    private final TextConverter texts;

    /** Options of the application. */
    private final CodecOptions options;

    /** Byte order at the start of each message. */
    private final ByteOrder firstOrder;

    /** Gives the values that need no calculation. */
    private final PlainValues plainValues;

    /** Type of the header. */
    private final ResolvedType header;

    /** Main type of a message sent by the side "from", or of any message. */
    private final MainType fromSide;

    /** Main type of a message sent by the side "to", or of any message. */
    private final MainType toSide;

    /**
     * Main type, ready to be used.
     *
     * @param type the type
     * @param selector value given to the switch, if it is one
     * @param table cases of the switch, if it compares a value
     */
    public record MainType(ResolvedType type, Optional<Expression> selector, Optional<SwitchTable> table) {
    }

    /**
     * Prepares a description.
     *
     * @param description the description
     * @param options options of the application
     */
    public PreparedDescription(Description description, CodecOptions options) {
        this.layout = description.message();
        this.options = options;
        types = new TypeResolver(description.types());
        enums = new EnumConverter(description.types().values());
        texts = new TextConverter(options.stringCharset());
        firstOrder = description.byteOrder().orElse(ByteOrder.BIG_ENDIAN);
        plainValues = new PlainValues(types, enums);
        header = types.find(layout.headerType());
        fromSide = mainType(layout.fromSide());
        toSide = mainType(layout.toSide());
    }

    /**
     * Prepares a main type.
     *
     * @param main the main type
     * @return the same, ready to be used
     */
    private MainType mainType(MessageLayout.MainType main) {
        ResolvedType type = types.find(main.name());
        Optional<SwitchTable> table = type.definition().orElseThrow() instanceof TypeDefinition.Switch one
                && one.onValue() ? Optional.of(new SwitchTable(one.cases(), plainValues)) : Optional.empty();
        return new MainType(type, main.argument().or(() -> type.argument().flatMap(Extent::value)), table);
    }

    /**
     * Finds the main type of a message.
     *
     * @param direction side that sends the message, if the caller gives it
     * @return the main type
     */
    public MainType mainType(Optional<MessageDirection> direction) {
        if (layout.needsDirection() && direction.isEmpty()) {
            throw CodecFailure.because(ErrorCode.DIRECTION_REQUIRED,
                    "the description has one main type for each direction: the direction must be given").build();
        }
        return direction.equals(Optional.of(MessageDirection.TO)) ? toSide : fromSide;
    }

    /**
     * Gives the value of a field made of bits.
     *
     * @param type its type
     * @param bits its bits, as an unsigned number
     * @return the value
     */
    public FieldValue value(ResolvedType type, long bits) {
        if (type.definition().orElse(null) instanceof TypeDefinition.Enumeration enumeration) {
            long raw = enums.rawValue(enumeration, bits);
            return new FieldValue(enums.name(enumeration, raw), raw);
        }
        BasicType basic = type.basic().orElseThrow();
        if (basic.kind() == BasicType.Kind.BOOLEAN) {
            return new FieldValue(NumberConverter.booleanValue(bits), bits == 0 ? 0L : 1L);
        }
        Number raw = NumberConverter.rawValue(basic, bits);
        Specifications specifications = type.specifications();
        if (specifications.noStatement().isPresent() && NumberConverter.isNoStatement(
                basic, raw, PlainValues.number(specifications.noStatement().get()))) {
            return new FieldValue(new Converted(null, List.of()), raw);
        }
        Number value = NumberConverter.transform(raw, PlainValues.number(specifications.quantum(), 1L),
                PlainValues.number(specifications.offset(), 0L));
        return new FieldValue(new Converted(value, List.of()), value);
    }

    /**
     * How to find the content of a message.
     *
     * @return the settings of the protocol file
     */
    public MessageLayout layout() {
        return layout;
    }

    /**
     * Finds the types.
     *
     * @return the resolver
     */
    public TypeResolver types() {
        return types;
    }

    /**
     * Converts the enums.
     *
     * @return the converter
     */
    public EnumConverter enums() {
        return enums;
    }

    /**
     * Converts the texts.
     *
     * @return the converter
     */
    public TextConverter texts() {
        return texts;
    }

    /**
     * Options of the application.
     *
     * @return the options
     */
    public CodecOptions options() {
        return options;
    }

    /**
     * Byte order at the start of each message.
     *
     * @return the order
     */
    public ByteOrder firstOrder() {
        return firstOrder;
    }

    /**
     * Gives the values that need no calculation.
     *
     * @return the finder
     */
    public PlainValues plainValues() {
        return plainValues;
    }

    /**
     * Type of the header.
     *
     * @return the type
     */
    public ResolvedType header() {
        return header;
    }
}
