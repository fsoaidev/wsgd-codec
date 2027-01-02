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
import io.github.fsoaidev.wsgdcodec.api.option.Limit;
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
import java.util.Map;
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

    /** Position of the last element of the last array that ended, in its last dimension. */
    private long lastElement;

    /** True if, in this array, an element without any bit came before another one, in its last dimension. */
    private boolean hasIdleElement;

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

    /** Largest number of calculations, and of lengths, that are followed back from a size. */
    private static final int LARGEST_CHAIN = 64;

    /** Number of elements of {@code [*]}: as many as the message holds. */
    private static final long ANY = ContentSizes.ANY;

    /** Number of elements of {@code [+]}: the same, but one at least. */
    private static final long AT_LEAST_ONE = ContentSizes.AT_LEAST_ONE;

    /** Number of elements that only a message tells. */
    private static final long UNKNOWN = -4;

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

        /**
         * Tells whether only a message tells the number of elements.
         *
         * @return true if one dimension at least is unknown
         */
        boolean isUnknown() {
            return counts.contains(UNKNOWN);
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
     * Calculates an expression from the values met so far, of which nothing depends yet.
     *
     * @param expression the expression
     * @return the value, or a {@link Pending} one if a length can still change it
     */
    public Object calculateLater(Expression expression) {
        return FieldValue.raw(delayed(expression, Optional.empty()));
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
        if (loop.hasSize()) {
            sizedLoop(loop);
            return;
        }
        Optional<SourceLocation> place = location;
        boolean isFirst = true;
        boolean isLeft = false;
        keys.openLoop();
        while (!isLeft && (isFirst && loop.kind() == Statement.LoopKind.DO_WHILE
                || evaluator.holds(loop.control()))) {
            isLeft = iteration(loop);
            isFirst = false;
            location = place;
        }
        keys.closeLoop();
    }

    /**
     * Goes through a loop that ends with its size.
     *
     * @param loop the loop
     */
    private void sizedLoop(Statement.Loop loop) {
        Optional<SourceLocation> place = location;
        int unitBits = loop.kind() == Statement.LoopKind.SIZE_IN_BITS ? 1 : Byte.SIZE;
        Object stated = delayed(loop.control(), Optional.empty());
        OptionalLong iterations = OptionalLong.empty();
        if (handler.contentSizes().isPresent() && stated instanceof Pending pending) {
            iterations = handler.contentSizes().get().iterations(loop, pending, keys::loopPath);
        }
        long size = iterations.isPresent() ? 0 : size(settled(stated), loop.control().location(), unitBits);
        long start = handler.position();
        long lastStart = -1;
        boolean isLeft = false;
        keys.openLoop();
        for (long index = 0; !isLeft && (iterations.isPresent() ? index < iterations.getAsLong()
                : handler.position() - start < size); index++) {
            lastStart = handler.position() - start;
            isLeft = iteration(loop);
            location = place;
        }
        keys.closeLoop();
        long written = handler.position() - start;
        if (size < 0) {
            handler.negativeLoopSize();
        } else if (iterations.isEmpty() && !isLeft && written > size) {
            handler.loopSizeExceeded();
        } else if (handler.contentSizes().isPresent() && stated instanceof Pending pending) {
            handler.contentSizes().get().loop(pending,
                    new ContentSizes.LoopEnd(unitBits, written, lastStart, isLeft), loop.location());
        }
    }

    /**
     * Goes once through the content of a loop.
     *
     * @param loop the loop
     * @return true if {@code break} leaves the loop
     */
    private boolean iteration(Statement.Loop loop) {
        // Counted first: a loop without any field has no other limit.
        limits.countIterations(1);
        keys.enterIteration();
        return branch(loop.body()) == Flow.BREAK;
    }

    /**
     * Checks the size of a loop, calculated once for all its iterations.
     *
     * @param stated the size
     * @param place its place in the description
     * @param unitBits number of bits that it counts at once
     * @return the size in bits; if it is negative, there is no iteration (AMB-50)
     */
    private static long size(Object stated, SourceLocation place, int unitBits) {
        // A float is refused even if it is whole, as the other sizes (ADR 0033).
        if (!(FieldValue.raw(stated) instanceof Long size)) {
            throw Operations.noResult("the size of a loop must be an integer", place);
        }
        // No message is so large: the exact product does not matter beyond 64 bits.
        return size < 0 ? size : Math.min(size, Long.MAX_VALUE / unitBits) * unitBits;
    }

    /**
     * Calculates a value of which nothing depends yet.
     *
     * @param expression the expression
     * @param type type of the variable that receives it, if there is one
     * @return the value as the expressions see it, or a {@link Pending} one if a length can still change it
     */
    private Object delayed(Expression expression, Optional<ResolvedType> type) {
        Optional<Object> found = values.delayed(() -> type.isPresent()
                ? calculated(type.get(), expression).seen() : evaluator.copy(expression));
        if (found.isPresent()) {
            return found.get();
        }
        Calculation kept = new Calculation(description, expression, type, null, this::behind, limits);
        if (kept.lengths().size() > LARGEST_CHAIN || kept.depth() > LARGEST_CHAIN) {
            // Too long to be followed back to the lengths: the map must give them.
            return settled(kept);
        }
        handler.contentSizes().ifPresent(sizes -> sizes.calculated(kept));
        return kept;
    }

    /**
     * Finds what an expression sees behind a name.
     *
     * @param reference the name
     * @return the name with its indexes calculated, and the value; or {@code null} if an index has no value
     */
    private Map.Entry<String, Object> behind(Expression.Reference reference) {
        String name;
        try {
            name = evaluator.nameOf(reference);
        } catch (CodecFailure failure) {
            if (failure.code() == ErrorCode.LENGTH_REQUIRED) {
                throw failure;
            }
            // It matters only if the calculation uses this name: it fails then.
            return null;
        }
        try {
            return Map.entry(name, values.find(reference, name).seen().content());
        } catch (CodecFailure failure) {
            return Map.entry(name, new Unhandled(() -> failure));
        }
    }

    /**
     * Uses a value now: it must be right in the end.
     *
     * @param value the value
     * @return the same, certain
     */
    private static Object settled(Object value) {
        if (!(value instanceof Pending pending)) {
            return value;
        }
        // First, since this can calculate the value again.
        pending.rely();
        return pending.suppose();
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
        sizes(variable.type(), variableType(variable), false).ifPresent(sizes -> variable(variable, sizes));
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
            // A length may be unknown: this matters only if the content depends on the variable (ADR 0030).
            Optional<Object> found = values.delayed(() -> calculated(type, variable.value()));
            FieldValue value = (FieldValue) found.orElse(null);
            Object content = value == null ? delayed(variable.value(), Optional.of(type)) : value.seen();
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
                sizes(field.type(), type, false)
                        .ifPresent(sizes -> elements(sizes, () -> globalData(structure.body())));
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
        sizes(variable.type(), variableType(variable), false).ifPresent(sizes -> globalVariable(variable, sizes));
        keys.leave(mark);
    }

    /**
     * Gives its first value to a global variable whose sizes are known.
     *
     * @param variable the variable
     * @param sizes its sizes
     */
    private void globalVariable(Statement.Variable variable, Sizes sizes) {
        Object found;
        try {
            found = calculated(sizes.type(), variable.value()).seen();
        } catch (CodecFailure failure) {
            if (failure.code() != ErrorCode.UNSUPPORTED_CONSTRUCT) {
                throw failure;
            }
            // Such as nil: it stops only the message that reads it (FR-DSC-006).
            found = new Unhandled(() -> failure);
        }
        Object content = found;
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
        return transformed(type);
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
        slot.change(delayed(assignment.value(), Optional.empty()));
    }

    /**
     * Goes through a field.
     *
     * @param field the field
     */
    private void field(Statement.Field field) {
        ResolvedType type = description.types().resolve(field.type(), field.location());
        if (field.name().isEmpty()) {
            field(field.type(), type);
            return;
        }
        int mark = enter(field.name().get());
        field(field.type(), type);
        keys.leave(mark);
    }

    /**
     * Goes through all the elements of a field.
     *
     * @param written its type, as it is written
     * @param type the same type, once its aliases are followed
     */
    private void field(FieldType written, ResolvedType type) {
        // Before the first element: the expression does not see the elements of its own array, as in WSGD.
        Optional<Sizes> found = sizes(written, transformed(type), true);
        if (found.isEmpty()) {
            return;
        }
        Sizes sizes = found.get();
        Optional<ContentSizes> finder = handler.contentSizes();
        // Only the last dimension can be open: its elements follow each other in the message.
        Object last = written.dimensions().isEmpty() ? null : written.dimensions().getLast().kind();
        if (finder.isEmpty() || last == null || last == Extent.Kind.EXPRESSION) {
            elements(sizes, () -> element(sizes.type()));
            return;
        }
        long count = sizes.counts().getLast();
        elements(sizes, () -> element(sizes.type()));
        if (hasIdleElement) {
            // It is never the last one, so a reader meets it before the end, and stops there.
            throw CodecFailure.because(ErrorCode.LENGTH_INCONSISTENT, "a reader stops this content at an element that"
                    + " takes no space, before the last one").build();
        }
        finder.get().open(lastElement, count, last == Extent.Kind.AT_LEAST_ONE);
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
     * @param isInMessage true for a field of the message, false for a variable
     * @return the sizes, or empty to skip the field
     */
    private Optional<Sizes> sizes(FieldType written, ResolvedType type, boolean isInMessage) {
        // For another type, the argument is a value.
        Optional<Object> bytes = type.basic().isPresent()
                ? type.argument().flatMap(Extent::value).map(this::size) : Optional.empty();
        List<Object> counts = new ArrayList<>(written.dimensions().size());
        for (Extent dimension : written.dimensions()) {
            counts.add(dimension.value().isPresent() ? size(dimension.value().get()) : dimension.kind());
        }
        if (!handler.hasMessage()) {
            boolean isKnown = !bytes.equals(Optional.of(UNKNOWN));
            return Optional.of(new Sizes(isKnown ? fixed(type, bytes) : type,
                    counts.stream().map(one -> one instanceof Long count ? count : (Long) UNKNOWN).toList()));
        }
        if (isInMessage && handler.contentSizes().isPresent()
                && !(counts.stream().allMatch(Long.class::isInstance)
                && bytes.filter(Pending.class::isInstance).isEmpty())) {
            return handler.contentSizes().get().field(new ContentSizes.Request(
                    keys.path(), type, counts, bytes)).map(found -> found(type, found));
        }
        counts.replaceAll(one -> one instanceof Pending ? known(one) : one);
        bytes = bytes.map(ContentWalker::known);
        if (counts.contains(ContentSizes.INVALID) || bytes.equals(Optional.of(ContentSizes.INVALID))) {
            handler.invalidSize();
            return Optional.empty();
        }
        counts.replaceAll(one -> one == Extent.Kind.ANY ? (Object) ANY
                : one == Extent.Kind.AT_LEAST_ONE ? (Object) AT_LEAST_ONE : one);
        return Optional.of(new Sizes(fixed(type, bytes), counts.stream().map(Long.class::cast).toList()));
    }

    /**
     * Keeps the sizes that the content of the message gives.
     *
     * @param type type of an element
     * @param found the sizes
     * @return the same
     */
    private Sizes found(ResolvedType type, ContentSizes.Found found) {
        long product = 1;
        for (long count : found.counts()) {
            // Before anything is written: the elements are counted one by one only later.
            product = count > 0 && product > Integer.MAX_VALUE / count ? Integer.MAX_VALUE : product * count;
        }
        limits.requireIterations(product);
        return new Sizes(found.bytes().isPresent() ? withSize(type, found.bytes().getAsLong()) : type, found.counts());
    }

    /**
     * Gives its size to a text or to raw data, if there is one.
     *
     * @param type its type
     * @param bytes the size, or empty
     * @return the type with this size
     */
    private ResolvedType fixed(ResolvedType type, Optional<Object> bytes) {
        return bytes.isPresent() ? withSize(type, (Long) bytes.get()) : type;
    }

    /**
     * Calculates a size.
     *
     * @param size the size
     * @return a {@code Long}, which can be {@link ContentSizes#INVALID}, or a {@link Pending} value
     */
    private Object size(Expression size) {
        if (size instanceof Expression.IntegerValue number) {
            // The loader refuses a negative one.
            return number.value();
        }
        if (!handler.hasMessage()) {
            return UNKNOWN;
        }
        Object found = delayed(size, Optional.empty());
        return found instanceof Pending ? found : known(found);
    }

    /**
     * Uses a size now.
     *
     * @param size the size
     * @return the same, or {@link ContentSizes#INVALID} if it is negative, or is not an integer: a float is refused
     *     even if it is whole
     */
    private static Object known(Object size) {
        return FieldValue.raw(settled(size)) instanceof Long number && number >= 0
                ? number : (Object) ContentSizes.INVALID;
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
        } else if (sizes.isUnknown()) {
            // Without any message, the elements are like the content of a loop.
            handler.openBranches(location, true);
            element(new long[sizes.counts().size()], action);
            handler.closeBranches(true);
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
        boolean isFollowed = count < 0 || depth == 0 && handler.contentSizes().isPresent();
        boolean isIdle = false;
        long start = isFollowed ? handler.position() : 0;
        for (long index = 0; hasElement(count, index) && !handler.isDone(); index++) {
            long next = isFollowed ? handler.position() : 0;
            isIdle |= isFollowed && index > 0 && next == start;
            start = next;
            if (count < 0) {
                if (isIdle) {
                    throw CodecFailure.because(ErrorCode.LIMIT_EXCEEDED, "an array up to the end of the message has an"
                            + " element that reads nothing: it would never end").limit(Limit.LOOP_ITERATIONS).build();
                }
                limits.countIterations(1);
            }
            indexes[rank] = index;
            if (depth + 1 < indexes.length) {
                elements(counts, indexes, depth + 1, action);
            } else {
                element(indexes, action);
            }
        }
        // After the elements, which can hold arrays too.
        lastElement = start;
        hasIdleElement = isIdle;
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
            openValue(type);
        } else {
            keep(type, handler.value(type, order()));
        }
    }

    /**
     * Prepares the transformation of a field, with the values met so far.
     *
     * @param type type of the field
     * @return the type, ready to convert values
     */
    private ResolvedType transformed(ResolvedType type) {
        return handler.hasMessage() ? description.transformed(type, this::behind, limits) : type;
    }

    /**
     * Goes through a text or raw data that goes up to the end.
     *
     * @param type its type
     */
    private void openValue(ResolvedType type) {
        Optional<ContentSizes> sizes = handler.contentSizes();
        if (!handler.hasMessage()) {
            keep(type, handler.value(type, order()));
        } else if (sizes.isPresent()) {
            long size = sizes.get().openBytes(type, keys.path());
            long start = handler.position();
            keep(type, handler.value(withSize(type, size), order()));
            sizes.get().open(start, ContentSizes.ANY, false);
        } else {
            keep(type, handler.value(withSize(type, Math.max(0, bitsBeforeTrailer()) / Byte.SIZE), order()));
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
        ResolvedType type = transformed(
                description.types().resolve(member.type(), member.location()).asMember());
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
