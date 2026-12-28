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

import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.keys.KeyBuilder;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.ByteOrder;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Goes through the content of one message, in order. Used once, by one thread.
 *
 * <p>Decoding and encoding use the same walk. So they meet the same fields, with the same keys and the same byte
 * order, and they stop at the same limits (FR-ENC-020).
 */
public final class ContentWalker {

    /** What the messages of the description share. */
    private final PreparedDescription description;

    /** Does the work. */
    private final FieldHandler handler;

    /** Counts the work. */
    private final LimitGuard limits;

    /** Gives the keys. */
    private final KeyBuilder keys = new KeyBuilder();

    /** Byte order in effect at this point of the message (AMB-30). */
    private ByteOrder order;

    /** Place of the statement being processed. */
    private Optional<SourceLocation> location = Optional.empty();

    /**
     * Prepares a walk.
     *
     * @param description what the messages of the description share
     * @param handler does something with each field
     */
    public ContentWalker(PreparedDescription description, FieldHandler handler) {
        this.description = description;
        this.handler = handler;
        this.limits = new LimitGuard(description.options());
        this.order = description.firstOrder();
    }

    /**
     * Goes through a value, or a structure.
     *
     * @param type its type
     */
    public void walk(ResolvedType type) {
        start(type);
        element(type);
    }

    /**
     * Goes through the content that a switch has chosen (FR-DEC-013).
     *
     * @param mainType the switch
     * @param content the content
     */
    public void walk(ResolvedType mainType, List<Statement> content) {
        start(mainType);
        order = mainType.specifications().byteOrder().orElse(order);
        // Never left: this content is the whole message.
        limits.enterStructure();
        statements(content);
    }

    /**
     * Notes the type applied from the first byte. The other methods do it too.
     *
     * @param type the type
     */
    public void start(ResolvedType type) {
        location = type.definition().map(TypeDefinition::location);
    }

    /** Notes that what follows does not come from a statement. */
    public void finish() {
        location = Optional.empty();
    }

    /**
     * Place of the statement being processed.
     *
     * @return the place, or empty
     */
    public Optional<SourceLocation> location() {
        return location;
    }

    /**
     * Path of the current field, whether the map holds it or not.
     *
     * @return the path, empty outside any named field
     */
    public String path() {
        return keys.path();
    }

    /**
     * Gives the key of the current value, and counts it.
     *
     * @param taken keys already given
     * @return the key
     */
    public String newKey(Set<String> taken) {
        String key = keys.newKey(taken);
        limits.countEntry(key);
        return key;
    }

    /**
     * Counts work that the handler does, together with the work of this walk.
     *
     * @param steps number of steps, not negative
     */
    public void countSteps(long steps) {
        limits.countSteps(steps);
    }

    /**
     * Counts the copy of a text, together with the work of this walk.
     *
     * @param characters its length
     */
    public void countCopy(int characters) {
        limits.countStep(characters);
    }

    /**
     * Total of the work counted until now.
     *
     * @return the number of steps and of iterations
     */
    public long work() {
        return limits.work();
    }

    /**
     * Processes the content of a structure.
     *
     * @param body the content
     */
    private void statements(List<Statement> body) {
        for (Statement statement : body) {
            if (handler.isDone()) {
                return;
            }
            begin(statement);
            switch (statement) {
                case Statement.Field field -> field(field);
                case Statement.ByteOrderChange change -> order = change.order();
                case Statement.ReportedProblem _ -> handler.reportedProblem();
                default -> throw Unsupported.construct(nameOf(statement));
            }
        }
    }

    /**
     * Names a statement that is not handled yet (FR-DSC-006).
     *
     * @param statement the statement
     * @return its name, as the start of a sentence
     */
    private static String nameOf(Statement statement) {
        return switch (statement) {
            case Statement.Variable _ -> "'var'";
            case Statement.Assignment _ -> "'set'";
            case Statement.If _ -> "'if'";
            case Statement.Loop _ -> "a loop";
            case Statement.Invocation _ -> "'call'";
            case Statement.DecoderChange _ -> "'decoder'";
            case Statement.PositionMark _, Statement.PositionMove _ -> "a position command";
            // The others are switches: the commands that end a loop or a function are never reached before it.
            default -> "a switch inside another type";
        };
    }

    /**
     * Notes that a statement starts.
     *
     * @param statement the statement
     */
    private void begin(Statement statement) {
        location = Optional.of(statement.location());
        limits.countStep(0);
    }

    /**
     * Goes through a field.
     *
     * @param field the field
     */
    private void field(Statement.Field field) {
        ResolvedType type = description.types().resolve(field.type(), field.location());
        if (field.name().isEmpty()) {
            elements(type, field.type().dimensions(), 0);
            return;
        }
        int mark = enter(field.name().get());
        elements(type, field.type().dimensions(), 0);
        keys.leave(mark);
    }

    /**
     * Goes to a named field.
     *
     * @param name its name
     * @return the mark of the current place
     */
    private int enter(String name) {
        // The name is copied each time that the field is met, so a very long one is work too.
        limits.countStep(name.length());
        return keys.enterField(name);
    }

    /**
     * Goes through the elements of an array, or a single value (FR-DEC-012).
     *
     * @param type type of each element
     * @param dimensions dimensions of the array, none for a single value
     * @param depth number of dimensions already entered
     */
    private void elements(ResolvedType type, List<Extent> dimensions, int depth) {
        if (depth == dimensions.size()) {
            element(type);
            return;
        }
        long count = PlainValues.size(dimensions.get(depth));
        limits.countIterations(count);
        // A type can have any number of dimensions: they use the stack, as structures do.
        limits.enterStructure();
        for (long index = 0; index < count && !handler.isDone(); index++) {
            int mark = keys.enterElement(index);
            elements(type, dimensions, depth + 1);
            keys.leave(mark);
        }
        limits.leaveStructure();
    }

    /**
     * Goes through one value, or one structure. An order given to the field applies to all of it, and to nothing
     * else.
     *
     * @param type its type
     */
    private void element(ResolvedType type) {
        Specifications specifications = type.specifications();
        refuseLater(specifications);
        ByteOrder outside = order;
        order = specifications.byteOrder().orElse(order);
        if (type.basic().isPresent()) {
            basic(type, type.basic().get());
        } else {
            defined(type, type.definition().orElseThrow());
        }
        if (specifications.byteOrder().isPresent()) {
            order = outside;
        }
    }

    /**
     * Refuses the specifications that a later version handles.
     *
     * @param specifications specifications of a field
     */
    private static void refuseLater(Specifications specifications) {
        if (specifications.integerExpression().isPresent() || specifications.floatExpression().isPresent()) {
            throw Unsupported.construct("a transformation that must be calculated");
        }
        if (specifications.decoder().isPresent()) {
            throw Unsupported.construct("a decoder");
        }
    }

    /**
     * Goes through a value of a basic type.
     *
     * @param type its type
     * @param basic the basic type
     */
    private void basic(ResolvedType type, BasicType basic) {
        if (basic.kind() == BasicType.Kind.SKIPPED) {
            // Only the padding has no size of its own: it ends with the byte.
            handler.skip(basic.bits());
        } else {
            handler.value(type, order.toJava());
        }
    }

    /**
     * Goes through a value whose type is defined by the description.
     *
     * @param type its type
     * @param definition definition of the type
     */
    private void defined(ResolvedType type, TypeDefinition definition) {
        switch (definition) {
            case TypeDefinition.Enumeration _ -> handler.value(type, order.toJava());
            case TypeDefinition.Bitfield bitfield -> bitfield(bitfield);
            case TypeDefinition.Structure structure -> {
                limits.enterStructure();
                statements(structure.body());
                limits.leaveStructure();
            }
            // An alias is never found here: the resolver follows them.
            case TypeDefinition.Switch _, TypeDefinition.Alias _ ->
                    throw Unsupported.construct("a switch inside another type");
        }
    }

    /**
     * Goes through the members of a bitfield.
     *
     * @param bitfield the bitfield
     */
    private void bitfield(TypeDefinition.Bitfield bitfield) {
        Optional<SourceLocation> place = location;
        handler.openBitfield(bitfield.bits(), order.toJava());
        for (Statement statement : bitfield.members()) {
            begin(statement);
            if (!(statement instanceof Statement.Field member)) {
                throw Unsupported.construct(nameOf(statement));
            }
            // The loader accepts only numbers, booleans of one bit and enums.
            ResolvedType type = description.types().resolve(member.type(), member.location());
            refuseLater(type.specifications());
            if (member.name().isEmpty()) {
                handler.member(type);
            } else {
                int mark = enter(member.name().get());
                handler.member(type);
                keys.leave(mark);
            }
        }
        location = place;
        handler.closeBitfield();
    }
}
