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
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.failure.CodecFailure;
import io.github.fsoaidev.wsgdcodec.internal.keys.KeyBuilder;
import io.github.fsoaidev.wsgdcodec.internal.limits.LimitGuard;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.Expression;
import io.github.fsoaidev.wsgdcodec.internal.model.Extent;
import io.github.fsoaidev.wsgdcodec.internal.model.FieldType;
import io.github.fsoaidev.wsgdcodec.internal.model.Specifications;
import io.github.fsoaidev.wsgdcodec.internal.model.Statement;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

/**
 * Goes through the content of one message, in order. Used once, by one thread.
 *
 * <p>Decoding and encoding use the same walk. So they meet the same fields, with the same keys and the same byte
 * order, they take the same branches, and they stop at the same limits (FR-ENC-014, FR-ENC-020).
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

    /** Values met so far. */
    private final MessageValues values;

    /** Calculates the expressions, from these values. */
    private final ExpressionEvaluator evaluator;

    /** Byte order of the message at this point: the last command met decides (ADR 0006). */
    private ByteOrder order;

    /** Byte order given to the current type, which wins over the one of the message, or {@code null}. */
    private ByteOrder typeOrder;

    /** True for the header read alone, false for the main type. */
    private final boolean isHeader;

    /** Commands of the header: those met by this walk, or those that the main type repeats. */
    private final List<OrderChange> headerOrders;

    /** Number of these commands that the main type has repeated. */
    private int repeated;

    /** True once the main type has met a command of its own: those of the header have no effect any more. */
    private boolean hasOwnOrder;

    /** Place of the last value that the commands of the header could reach, or -1. */
    private long lastReached = -1;

    /** Place of the statement being processed. */
    private Optional<SourceLocation> location = Optional.empty();

    /** What follows a statement. */
    private enum Flow {

        /** The next statement. */
        NEXT,

        /** The next iteration of the loop. */
        CONTINUE,

        /** What follows the loop. */
        BREAK
    }

    /** Number of elements of {@code [*]}: as many as the message holds. */
    private static final long ANY = -1;

    /** Number of elements of {@code [+]}: the same, but one at least. */
    private static final long AT_LEAST_ONE = -2;

    /**
     * Sizes of a field, calculated before its first element: an element changes none of them (ADR 0033).
     *
     * @param type type of an element. The size of a text or of raw data is a plain number, or goes up to the end
     * @param counts number of elements of each dimension, in the order of the text
     */
    private record Sizes(ResolvedType type, List<Long> counts) {

        /** Copies the list. */
        Sizes {
            counts = List.copyOf(counts);
        }
    }

    /**
     * Prepares a walk through the header alone.
     *
     * @param description what the messages of the description share
     * @param handler does something with each field
     */
    public ContentWalker(PreparedDescription description, FieldHandler handler) {
        this(description, handler, true, new ArrayList<>());
    }

    /**
     * Prepares a walk through the main type.
     *
     * @param description what the messages of the description share
     * @param handler does something with each field
     * @param headerOrders commands of the header, as {@link #headerOrders()} gives them after the header
     */
    public ContentWalker(PreparedDescription description, FieldHandler handler, List<OrderChange> headerOrders) {
        this(description, handler, false, List.copyOf(headerOrders));
    }

    /**
     * Prepares a walk.
     *
     * @param description what the messages of the description share
     * @param handler does something with each field
     * @param isHeader true for the header alone
     * @param headerOrders receives the commands of the header, or gives them
     */
    private ContentWalker(
            PreparedDescription description, FieldHandler handler, boolean isHeader, List<OrderChange> headerOrders) {
        this.description = description;
        this.handler = handler;
        this.isHeader = isHeader;
        this.headerOrders = headerOrders;
        this.limits = new LimitGuard(description.options());
        this.values = new MessageValues(description.usedNames(), limits);
        this.evaluator = description.evaluator(values::value, limits);
        // Both readings of the header start with the same order.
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
        typeOrder = mainType.specifications().byteOrder().map(one -> one.toJava()).orElse(null);
        // Never left: this content is the whole message.
        limits.enterStructure();
        refuseJump(statements(content));
    }

    /**
     * Notes the type applied from the first byte, and gives the global data their first values. The other methods do
     * it too.
     *
     * @param type the type
     */
    public void start(ResolvedType type) {
        if (handler.hasMessage() && !description.globals().isEmpty()) {
            int mark = keys.enterField(FieldNames.GLOBAL);
            globalData(description.globals());
            keys.leave(mark);
            keys.forgetNames();
        }
        location = type.definition().map(TypeDefinition::location);
    }

    /**
     * Commands of the header that change the byte order, in the order in which they were met. Those inside a type that
     * has its own order are left out: they change nothing after it.
     *
     * @return the commands, with their places
     */
    public List<OrderChange> headerOrders() {
        return List.copyOf(headerOrders);
    }

    /**
     * Tells whether other commands of the header would give the same order to every value of this main type.
     *
     * @param others the commands, in a message
     * @return true if they would
     */
    public boolean isSameWith(List<OrderChange> others) {
        return reaching(headerOrders).equals(reaching(others));
    }

    /**
     * Leaves out the commands that come after the last value that they could reach.
     *
     * @param orders commands of the header
     * @return the others
     */
    private List<OrderChange> reaching(List<OrderChange> orders) {
        return orders.stream().filter(one -> one.position() <= lastReached).toList();
    }

    /**
     * Gives the byte order of the next value.
     *
     * @return the order
     */
    private ByteOrder order() {
        if (typeOrder != null) {
            return typeOrder;
        }
        repeatOrders();
        return order;
    }

    /** Applies the commands of the header that come before this place (ADR 0006). */
    private void repeatOrders() {
        if (isHeader || hasOwnOrder) {
            return;
        }
        lastReached = handler.position();
        while (repeated < headerOrders.size()) {
            String texts = handler.texts();
            limits.countStep(texts.length());
            if (!headerOrders.get(repeated).isBefore(texts, lastReached)) {
                return;
            }
            order = headerOrders.get(repeated).order();
            repeated++;
        }
    }

    /**
     * Changes the byte order from here on (AMB-30). Inside a type that has its own order, the change ends with it.
     *
     * @param changed the new order
     */
    private void changeOrder(ByteOrder changed) {
        repeatOrders();
        hasOwnOrder = true;
        if (typeOrder != null) {
            typeOrder = changed;
            return;
        }
        if (isHeader && changed != order) {
            headerOrders.add(new OrderChange(handler.texts(), handler.position(), changed));
        }
        order = changed;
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
     * Finds a value met so far, for a setting of the protocol file.
     *
     * @param reference the name, whose indexes are plain numbers
     * @return the value
     */
    public Seen find(Expression.Reference reference) {
        return values.find(reference).seen();
    }

    /**
     * Gives a value to a name, before anything is met.
     *
     * @param reference the name, whose indexes are plain numbers
     * @param content the value, as the expressions see it
     */
    public void suppose(Expression.Reference reference, Object content) {
        values.addGlobal(FieldNames.nameOf(reference), new Seen("", content, 0));
    }

    /**
     * Calculates an expression from the values met so far, for a setting of the protocol file.
     *
     * @param expression the expression
     * @return a {@code Long}, a {@code Double} or a {@code String}
     */
    public Object calculate(Expression expression) {
        return evaluator.evaluate(expression);
    }

    /**
     * Calculates expressions from the values met so far.
     *
     * @return the calculator
     */
    public ExpressionEvaluator evaluator() {
        return evaluator;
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
     * Counts a key that is not the one of a field.
     *
     * @param key the key
     */
    public void countEntry(String key) {
        limits.countEntry(key);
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
     * Processes a content.
     *
     * @param body the content
     * @return what follows it: a jump leaves the rest of the content
     */
    private Flow statements(List<Statement> body) {
        for (Statement statement : body) {
            if (handler.isDone()) {
                return Flow.NEXT;
            }
            begin(statement);
            Flow flow = Flow.NEXT;
            switch (statement) {
                case Statement.Field field -> field(field);
                case Statement.ByteOrderChange change -> changeOrder(change.order().toJava());
                case Statement.ReportedProblem _ -> handler.reportedProblem();
                case Statement.Variable variable -> variable(variable);
                case Statement.Assignment assignment -> assignment(assignment);
                case Statement.If choice -> flow = choice(choice);
                case Statement.ValueSwitch one ->
                        flow = chosen(description.selection(one.selector(), one.cases(), one.location()));
                case Statement.ConditionSwitch one -> flow = chosen(new Selection.ByCondition(one.cases()));
                case Statement.Loop loop -> loop(loop);
                case Statement.Jump jump -> flow = jump(jump);
                default -> throw Unsupported.construct(nameOf(statement));
            }
            if (flow != Flow.NEXT) {
                return flow;
            }
        }
        return Flow.NEXT;
    }

    /**
     * Leaves an iteration, or a loop. Without any message, goes on: a condition may precede the jump.
     *
     * @param jump the command
     * @return what follows it
     */
    private Flow jump(Statement.Jump jump) {
        if (!handler.hasMessage()) {
            return Flow.NEXT;
        }
        return jump.leaves() ? Flow.BREAK : Flow.CONTINUE;
    }

    /**
     * Refuses a jump that no loop of the same type receives (AMB-53).
     *
     * @param flow what follows a type
     */
    private static void refuseJump(Flow flow) {
        if (flow != Flow.NEXT) {
            throw Unsupported.construct("a 'break' or a 'continue' outside the loops of its structure");
        }
    }

    /**
     * Goes through a loop (FR-DEC-014, FR-ENC-023). Without any message, goes once through its content.
     *
     * @param loop the loop
     */
    private void loop(Statement.Loop loop) {
        if (!handler.hasMessage()) {
            handler.openBranches(location, true);
            branch(loop.body());
            handler.closeBranches(true);
            return;
        }
        Optional<SourceLocation> place = location;
        boolean isSized = loop.kind() == Statement.LoopKind.SIZE_IN_BYTES
                || loop.kind() == Statement.LoopKind.SIZE_IN_BITS;
        long size = isSized ? size(loop) : 0;
        long start = handler.position();
        boolean isFirst = true;
        boolean isLeft = false;
        keys.openLoop();
        while (!isLeft && (isSized ? handler.position() - start < size
                : isFirst && loop.kind() == Statement.LoopKind.DO_WHILE || evaluator.holds(loop.control()))) {
            // Counted first: a loop without any field has no other limit.
            limits.countIterations(1);
            keys.enterIteration();
            isLeft = branch(loop.body()) == Flow.BREAK;
            isFirst = false;
            location = place;
        }
        keys.closeLoop();
        if (size < 0) {
            handler.negativeLoopSize();
        } else if (isSized && !isLeft && handler.position() - start > size) {
            handler.loopSizeExceeded();
        }
    }

    /**
     * Calculates the size of a loop, once for all its iterations.
     *
     * @param loop the loop
     * @return its size in bits; if it is negative, there is no iteration (AMB-50)
     */
    private long size(Statement.Loop loop) {
        Expression control = loop.control();
        // A float is refused even if it is whole, as the other sizes (ADR 0033).
        if (!(values.size(() -> evaluator.evaluate(control)) instanceof Long size)) {
            throw Operations.noResult("the size of a loop must be an integer", control.location());
        }
        if (size < 0) {
            return size;
        }
        // No message is so large: the exact product does not matter beyond 64 bits.
        return loop.kind() == Statement.LoopKind.SIZE_IN_BITS ? size
                : Math.min(size, Long.MAX_VALUE / Byte.SIZE) * Byte.SIZE;
    }

    /**
     * Names a statement that is not handled yet (FR-DSC-006).
     *
     * @param statement the statement
     * @return its name, as the start of a sentence
     */
    private static String nameOf(Statement statement) {
        return switch (statement) {
            case Statement.Invocation _ -> "'call'";
            case Statement.DecoderChange _ -> "'decoder'";
            // A command that ends a function is never reached before it.
            default -> "a position command";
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
     * Goes through the first content whose condition holds. Without any message, goes through all of them.
     *
     * @param choice the contents
     * @return what follows them
     */
    private Flow choice(Statement.If choice) {
        if (!handler.hasMessage()) {
            handler.openBranches(location, false);
            for (Statement.Branch branch : choice.branches()) {
                branch(branch.body());
            }
            branch(choice.otherwise());
            handler.closeBranches(false);
            return Flow.NEXT;
        }
        for (Statement.Branch branch : choice.branches()) {
            if (evaluator.holds(branch.condition())) {
                return branch(branch.body());
            }
        }
        return branch(choice.otherwise());
    }

    /**
     * Goes through the content that a switch chooses. Without any message, goes through all of them.
     *
     * @param selection the switch
     * @return what follows it
     */
    private Flow chosen(Selection selection) {
        if (!handler.hasMessage()) {
            handler.openBranches(location, false);
            for (SwitchTable.Choice one : selection.choices()) {
                branch(one.content());
            }
            handler.closeBranches(false);
            return Flow.NEXT;
        }
        Optional<SwitchTable.Choice> chosen = selection.choose(evaluator);
        if (chosen.isPresent()) {
            return branch(chosen.get().content());
        }
        handler.noMatchingCase();
        return Flow.NEXT;
    }

    /**
     * Goes through a branch. Branches can be nested, and use the stack as structures do.
     *
     * @param body its content
     * @return what follows it
     */
    private Flow branch(List<Statement> body) {
        limits.enterStructure();
        Flow flow = statements(body);
        limits.leaveStructure();
        return flow;
    }

    /**
     * Gives its value to a variable (FR-MAP-007, FR-ENC-013).
     *
     * @param variable the variable
     */
    private void variable(Statement.Variable variable) {
        int mark = enter(variable.name());
        sizes(variable.type(), variableType(variable)).ifPresent(sizes -> variable(variable, sizes));
        keys.leave(mark);
    }

    /**
     * Gives its value to a variable whose sizes are known.
     *
     * @param variable the variable
     * @param sizes its sizes
     */
    private void variable(Statement.Variable variable, Sizes sizes) {
        ResolvedType type = sizes.type();
        if (!handler.hasMessage()) {
            elements(sizes, () -> handler.variable(type, null));
        } else {
            // The total length may be unknown: this matters only if the content depends on the variable (ADR 0030).
            MessageValues.Supposition<FieldValue> found =
                    values.suppose(() -> calculated(type, variable.value()), ErrorCode.LENGTH_REQUIRED);
            FieldValue value = found.value();
            Object content = found.content(value == null ? null : value.seen());
            elements(sizes, () -> {
                Seen seen = handler.variable(type, value);
                values.add(keys.name(), new Seen(seen.key(), content, seen.bitOffset()));
            });
        }
    }

    /**
     * Gives their first values to the variables of a structure of the global data, at any depth (AMB-67).
     *
     * @param statements its content: variables, and fields whose type is such a structure
     */
    private void globalData(List<Statement> statements) {
        // A structure can hold itself, which the limits stop.
        limits.enterStructure();
        for (Statement one : statements) {
            begin(one);
            if (one instanceof Statement.Variable variable) {
                globalVariable(variable);
            } else {
                Statement.Field field = (Statement.Field) one;
                ResolvedType type = description.types().resolve(field.type(), field.location());
                TypeDefinition.Structure structure = (TypeDefinition.Structure) type.definition().orElseThrow();
                int mark = enter(field.name().orElseThrow());
                sizes(field.type(), type).ifPresent(sizes -> elements(sizes, () -> globalData(structure.body())));
                keys.leave(mark);
            }
        }
        limits.leaveStructure();
    }

    /**
     * Gives its first value to a global variable. It is not in the map.
     *
     * @param variable the variable
     */
    private void globalVariable(Statement.Variable variable) {
        int mark = enter(variable.name());
        sizes(variable.type(), variableType(variable)).ifPresent(sizes -> globalVariable(variable, sizes));
        keys.leave(mark);
    }

    /**
     * Gives its first value to a global variable whose sizes are known.
     *
     * @param variable the variable
     * @param sizes its sizes
     */
    private void globalVariable(Statement.Variable variable, Sizes sizes) {
        // A value that the library does not handle, such as nil, stops only the message that reads it (FR-DSC-006).
        MessageValues.Supposition<FieldValue> found =
                values.suppose(() -> calculated(sizes.type(), variable.value()), ErrorCode.UNSUPPORTED_CONSTRUCT);
        Object content = found.content(found.value() == null ? null : found.value().seen());
        elements(sizes, () -> values.addGlobal(keys.name(), new Seen("", content, 0)));
    }

    /**
     * Finds the type of a variable.
     *
     * @param variable the variable
     * @return its type
     */
    private ResolvedType variableType(Statement.Variable variable) {
        ResolvedType type = description.types().resolve(variable.type(), variable.location());
        refuseLater(type.specifications());
        return type;
    }

    /**
     * Calculates the value of a variable.
     *
     * @param type its type
     * @param expression the expression
     * @return the value
     */
    private FieldValue calculated(ResolvedType type, Expression expression) {
        return description.assigned(type, evaluator.copy(expression), expression.location());
    }

    /**
     * Changes a value for the expressions that follow, and for them only (FR-DEC-015, AMB-47).
     *
     * @param assignment the command
     */
    private void assignment(Statement.Assignment assignment) {
        if (!handler.hasMessage()) {
            handler.loseValue(assignment.target());
            return;
        }
        MessageValues.Slot slot = values.find(assignment.target(), evaluator.nameOf(assignment.target()));
        Expression expression = assignment.value();
        MessageValues.Supposition<Object> found =
                values.suppose(() -> evaluator.copy(expression), ErrorCode.LENGTH_REQUIRED);
        slot.change(found.content(found.value()));
    }

    /**
     * Goes through a field.
     *
     * @param field the field
     */
    private void field(Statement.Field field) {
        ResolvedType type = description.types().resolve(field.type(), field.location());
        if (field.name().isEmpty()) {
            sizes(field.type(), type).ifPresent(sizes -> elements(sizes, () -> element(sizes.type())));
            return;
        }
        int mark = enter(field.name().get());
        sizes(field.type(), type).ifPresent(sizes -> elements(sizes, () -> element(sizes.type())));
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
     * Calculates the sizes of a field, once for all its elements (ADR 0033). If one of them is not a size, the field is
     * skipped (FR-DEC-028).
     *
     * @param written type of the field, as it is written
     * @param type the same type, once its aliases are followed
     * @return the sizes, or empty to skip the field
     */
    private Optional<Sizes> sizes(FieldType written, ResolvedType type) {
        boolean isValid = true;
        ResolvedType element = type;
        // For another type, the argument is a value.
        if (type.basic().isPresent() && type.argument().flatMap(Extent::value).isPresent()) {
            OptionalLong size = size(type.argument().get().value().get());
            isValid = size.isPresent();
            element = isValid ? withSize(type, size.getAsLong()) : type;
        }
        List<Long> counts = new ArrayList<>(written.dimensions().size());
        for (Extent dimension : written.dimensions()) {
            if (dimension.value().isPresent()) {
                OptionalLong size = size(dimension.value().get());
                isValid &= size.isPresent();
                counts.add(size.orElse(0));
            } else {
                refuseOpenSize();
                counts.add(dimension.kind() == Extent.Kind.ANY ? ANY : AT_LEAST_ONE);
            }
        }
        if (!isValid) {
            handler.invalidSize();
            return Optional.empty();
        }
        return Optional.of(new Sizes(element, counts));
    }

    /**
     * Calculates a size.
     *
     * @param size the size
     * @return its value, or empty if it is negative, or is not an integer: a float is refused even if it is whole
     */
    private OptionalLong size(Expression size) {
        if (size instanceof Expression.IntegerValue number) {
            // The loader refuses a negative one.
            return OptionalLong.of(number.value());
        }
        if (!handler.readsSizes()) {
            throw Unsupported.construct("a size that is not a plain number");
        }
        return values.size(() -> evaluator.evaluate(size)) instanceof Long number && number >= 0
                ? OptionalLong.of(number) : OptionalLong.empty();
    }

    /** Refuses a content that goes up to the end, if the handler does not know where this is. */
    private void refuseOpenSize() {
        if (!handler.readsSizes()) {
            throw Unsupported.construct("a size up to the end of the message");
        }
    }

    /**
     * Gives a size to a text or to raw data.
     *
     * @param type its type
     * @param size the size in bytes
     * @return the type with this size
     */
    private ResolvedType withSize(ResolvedType type, long size) {
        Expression value = new Expression.IntegerValue(size, location.orElseThrow());
        return type.with(Optional.of(new Extent(Extent.Kind.EXPRESSION, Optional.of(value))), ResolvedType.NONE);
    }

    /**
     * Tells how much a content that goes up to the end can take: the trailer is left out, even inside a structure
     * (FR-DEC-006).
     *
     * @return the number of bits before the trailer; negative inside it
     */
    private long bitsBeforeTrailer() {
        long trailer = description.layout().trailerLength().orElse(0);
        // No message is so large: the exact product does not matter beyond 64 bits.
        return handler.remaining() - Math.min(trailer, Integer.MAX_VALUE) * Byte.SIZE;
    }

    /**
     * Goes through the elements of an array, or a single value (FR-DEC-012).
     *
     * @param sizes sizes of the field
     * @param action what to do with each element
     */
    private void elements(Sizes sizes, Runnable action) {
        if (sizes.counts().isEmpty()) {
            action.run();
        } else {
            elements(sizes.counts(), new long[sizes.counts().size()], 0, action);
        }
    }

    /**
     * Goes through the elements of an array, in their order in the message (AMB-60).
     *
     * @param counts number of elements of each dimension
     * @param indexes receives the indexes of the current element, in the order of the text
     * @param depth number of indexes already chosen
     * @param action what to do with each element
     */
    private void elements(List<Long> counts, long[] indexes, int depth, Runnable action) {
        int rank = indexes.length - 1 - depth;
        long count = counts.get(rank);
        if (count >= 0) {
            limits.countIterations(count);
        }
        // A type can have any number of dimensions: they use the stack, as structures do.
        limits.enterStructure();
        for (long index = 0; hasElement(count, index) && !handler.isDone(); index++) {
            if (count < 0) {
                // Elements can read nothing: only the limit stops them then.
                limits.countIterations(1);
            }
            indexes[rank] = index;
            if (depth + 1 < indexes.length) {
                elements(counts, indexes, depth + 1, action);
            } else {
                element(indexes, action);
            }
        }
        limits.leaveStructure();
    }

    /**
     * Tells whether an array has another element.
     *
     * @param count its number of elements, {@link #ANY} or {@link #AT_LEAST_ONE}
     * @param index number of elements already met
     * @return true if it has
     */
    private boolean hasElement(long count, long index) {
        if (count >= 0) {
            return index < count;
        }
        if (count == AT_LEAST_ONE && index == 0) {
            if (handler.remaining() == 0) {
                throw CodecFailure.because(ErrorCode.EMPTY_ARRAY,
                        "the message ends before the first element of an array that needs one").build();
            }
            // Read even in the trailer, as WSGD does.
            return true;
        }
        return bitsBeforeTrailer() > 0;
    }

    /**
     * Goes through one element of an array.
     *
     * @param indexes its indexes
     * @param action what to do with it
     */
    private void element(long[] indexes, Runnable action) {
        // Every index is written again for each element.
        limits.countSteps(indexes.length - 1);
        int mark = keys.enterElement(indexes[0]);
        for (int depth = 1; depth < indexes.length; depth++) {
            keys.enterElement(indexes[depth]);
        }
        action.run();
        keys.leave(mark);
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
        ByteOrder outside = typeOrder;
        typeOrder = specifications.byteOrder().map(one -> one.toJava()).orElse(typeOrder);
        if (type.basic().isPresent()) {
            basic(type, type.basic().get());
        } else {
            defined(type, type.definition().orElseThrow());
        }
        if (specifications.byteOrder().isPresent()) {
            typeOrder = outside;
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
        } else if (type.argument().filter(one -> one.kind() == Extent.Kind.ANY).isPresent()) {
            refuseOpenSize();
            keep(type, handler.value(withSize(type, Math.max(0, bitsBeforeTrailer()) / Byte.SIZE), order()));
        } else {
            keep(type, handler.value(type, order()));
        }
    }

    /**
     * Keeps a value for the expressions.
     *
     * @param type its type
     * @param seen the value, or {@code null} without any message
     */
    private void keep(ResolvedType type, Seen seen) {
        if (seen != null) {
            values.add(keys.name(), seen);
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
            case TypeDefinition.Enumeration _ -> keep(type, handler.value(type, order()));
            case TypeDefinition.Bitfield bitfield -> bitfield(bitfield);
            case TypeDefinition.Structure structure -> refuseJump(branch(structure.body()));
            case TypeDefinition.Switch one -> refuseJump(chosen(description.selection(type, one)));
            case TypeDefinition.Alias _ -> throw new IllegalStateException("the resolver follows the aliases");
        }
    }

    /**
     * Goes through the members of a bitfield. Variables take no bit there (AMB-49).
     *
     * @param bitfield the bitfield
     */
    private void bitfield(TypeDefinition.Bitfield bitfield) {
        Optional<SourceLocation> place = location;
        handler.openBitfield(bitfield.bits(), order());
        for (Statement statement : bitfield.members()) {
            begin(statement);
            // The loader accepts nothing else.
            switch (statement) {
                case Statement.Variable variable -> variable(variable);
                case Statement.Assignment assignment -> assignment(assignment);
                default -> member((Statement.Field) statement);
            }
        }
        location = place;
        handler.closeBitfield();
    }

    /**
     * Goes through a member of a bitfield.
     *
     * @param member the member: a number, a boolean of one bit or an enum
     */
    private void member(Statement.Field member) {
        ResolvedType type = description.types().resolve(member.type(), member.location()).asMember();
        refuseLater(type.specifications());
        if (member.name().isEmpty()) {
            keep(type, handler.member(type));
        } else {
            int mark = enter(member.name().get());
            keep(type, handler.member(type));
            keys.leave(mark);
        }
    }
}
