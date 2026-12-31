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
package io.github.fsoaidev.wsgdcodec.internal.loader.checker;

import io.github.fsoaidev.wsgdcodec.api.ProtocolInfo;
import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.ByteOrder;
import io.github.fsoaidev.wsgdcodec.internal.model.ConstantDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.Description;
import io.github.fsoaidev.wsgdcodec.internal.model.FunctionDefinition;
import io.github.fsoaidev.wsgdcodec.internal.model.MessageLayout;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Names of one description: those it defines, and those it uses (FR-DSC-004). Used by one thread.
 *
 * <p>A type must be declared before it is used, except by an alias (AMB-64). Other names may be defined later: their
 * uses are checked by {@link #checkUses}, once every file is read.
 */
final class Registry {

    /** Types known so far, with those that are only declared. */
    private final Map<String, TypeShape> shapes = new HashMap<>();

    /** Names of the types that are defined, or being defined. */
    private final Set<String> definedTypes = new HashSet<>();

    /** Aliases that wait for their types, by name. */
    private final Map<String, WaitingAlias> waiting = new LinkedHashMap<>();

    /** Names of the aliases that wait for each type. */
    private final Map<String, List<String>> waitingFor = new HashMap<>();

    /** Aliases whose types are now defined. */
    private final Deque<Runnable> ready = new ArrayDeque<>();

    /** True while these aliases are being defined. */
    private boolean isDefiningAliases;

    /** Types, by name. */
    private final Map<String, TypeDefinition> types = new LinkedHashMap<>();

    /** Members of each enum, by the name of the enum. Those of its base are not repeated. */
    private final Map<String, Set<String>> members = new HashMap<>();

    /** Functions, by name. */
    private final Map<String, FunctionDefinition> functions = new LinkedHashMap<>();

    /** Constants, by name. */
    private final Map<String, ConstantDefinition> constants = new LinkedHashMap<>();

    /** Names of the fields, variables and parameters. */
    private final Set<String> fields = new HashSet<>();

    /** Names of those that are not arrays, at one place at least. */
    private final Set<String> singleFields = new HashSet<>();

    /** Names that {@code set} changes without an index. */
    private final Map<String, SourceLocation> changedNames = new LinkedHashMap<>();

    /** Names of the saved positions. */
    private final Set<String> positions = new HashSet<>();

    /** Names of the global variables. */
    private final Set<String> globals = new HashSet<>();

    /** First use of each name. */
    private final Map<Use, Map<String, SourceLocation>> uses = new EnumMap<>(Use.class);

    /** Names used by the expressions: the last part of each one, with the largest number of parts. */
    private final Map<String, Integer> usedNames = new LinkedHashMap<>();

    /** Byte order stated outside the types, or {@code null}. */
    private ByteOrder byteOrder;

    /**
     * Alias that comes before its type (AMB-64).
     *
     * @param target name of the type
     * @param location place of this name
     * @param definition defines the alias
     */
    private record WaitingAlias(String target, SourceLocation location, Runnable definition) {
    }

    /**
     * What a name is used for. The order is that of the checks.
     */
    enum Use {

        /** Type. */
        TYPE("type"),

        /** Switch that receives a value. */
        SWITCH_WITH_VALUE("switch"),

        /** Switch that receives nothing. */
        SWITCH_WITHOUT_VALUE("switch"),

        /** Constant, or member of an enum. */
        CONSTANT("constant"),

        /** Function. */
        FUNCTION("function"),

        /** Variable of the global data. */
        GLOBAL("global variable"),

        /** Field, variable or parameter. */
        FIELD("field"),

        /** Saved position. */
        POSITION("position");

        /** Word shown in the texts. */
        private final String label;

        /**
         * Creates a constant.
         *
         * @param label word shown in the texts
         */
        Use(String label) {
            this.label = label;
        }
    }

    /**
     * Declares a type without its content.
     *
     * @param shape the type
     * @param location place of the declaration
     */
    void declareType(TypeShape shape, SourceLocation location) {
        refuseBuiltInType(shape.root(), location);
        checkSameShape(shapes.putIfAbsent(shape.root(), shape), shape, location);
    }

    /**
     * Starts the definition of a type. From now on the type is known, so that it can hold itself.
     *
     * @param name its name
     * @param shape the type, or the type behind it for an alias
     * @param location place of the definition
     */
    void startType(String name, TypeShape shape, SourceLocation location) {
        refuseBuiltInType(name, location);
        if (!definedTypes.add(name) || waiting.containsKey(name)) {
            throw Problems.duplicate("type", name, location);
        }
        checkSameShape(shapes.put(name, shape), shape, location);
    }

    /**
     * Ends the definition of a type.
     *
     * @param type the type
     */
    void defineType(TypeDefinition type) {
        types.put(type.name(), type);
        List<String> aliases = waitingFor.remove(type.name());
        if (aliases == null) {
            return;
        }
        for (String alias : aliases) {
            ready.add(waiting.remove(alias).definition());
        }
        // A loop, since aliases of aliases can form a very long chain.
        if (!isDefiningAliases) {
            isDefiningAliases = true;
            while (!ready.isEmpty()) {
                ready.remove().run();
            }
            isDefiningAliases = false;
        }
    }

    /**
     * Defines an alias at once if its type is known, or else when this type is defined (AMB-64).
     *
     * @param name name of the alias
     * @param target name of the type
     * @param location place of the alias
     * @param targetLocation place of the name of the type
     * @param definition defines the alias
     */
    void whenDefined(
            String name, String target, SourceLocation location, SourceLocation targetLocation,
            Runnable definition) {
        if (BasicType.of(target).isPresent() || shapes.containsKey(target)) {
            definition.run();
            return;
        }
        refuseBuiltInType(name, location);
        if (definedTypes.contains(name)
                || waiting.putIfAbsent(name, new WaitingAlias(target, targetLocation, definition)) != null) {
            throw Problems.duplicate("type", name, location);
        }
        waitingFor.computeIfAbsent(target, _ -> new ArrayList<>()).add(name);
    }

    /**
     * Refuses the aliases that still wait. Called once every file is read, before the names are used.
     */
    void checkAliases() {
        if (waiting.isEmpty()) {
            return;
        }
        WaitingAlias alias = waiting.values().iterator().next();
        Set<String> met = new HashSet<>();
        while (met.add(alias.target())) {
            WaitingAlias next = waiting.get(alias.target());
            if (next == null) {
                throw Problems.undefined("type", alias.target(), alias.location());
            }
            alias = next;
        }
        throw Problems.invalid("the alias " + Problems.quoted(alias.target()) + " leads back to itself",
                alias.location());
    }

    /**
     * Records the members that an enum adds to its base.
     *
     * @param name name of the enum
     * @param added names of the members
     */
    void defineMembers(String name, Set<String> added) {
        members.put(name, new HashSet<>(added));
    }

    /**
     * Finds a type, and records its use.
     *
     * @param name its name
     * @param location place of the use
     * @return what is known about it
     */
    TypeShape useType(String name, SourceLocation location) {
        Optional<BasicType> basic = BasicType.of(name);
        if (basic.isPresent()) {
            return TypeShape.of(name, basic.get());
        }
        TypeShape shape = shapes.get(name);
        if (shape == null) {
            throw Problems.undefined("type", name, location);
        }
        use(Use.TYPE, name, location);
        return shape;
    }

    /**
     * Finds the definition of a type.
     *
     * @param name its name
     * @return the definition, or empty if it is not complete yet
     */
    Optional<TypeDefinition> findType(String name) {
        return Optional.ofNullable(types.get(name));
    }

    /**
     * Defines a function.
     *
     * @param function the function
     */
    void defineFunction(FunctionDefinition function) {
        if (BuiltIns.FUNCTIONS.contains(function.name()) || BuiltIns.DECODERS.contains(function.name())
                || functions.putIfAbsent(function.name(), function) != null) {
            throw Problems.duplicate("function", function.name(), function.location());
        }
    }

    /**
     * Defines a constant.
     *
     * @param constant the constant
     */
    void defineConstant(ConstantDefinition constant) {
        if (BuiltIns.isConstant(constant.name()) || constants.putIfAbsent(constant.name(), constant) != null) {
            throw Problems.duplicate("constant", constant.name(), constant.location());
        }
    }

    /**
     * Records the name of a field, of a variable or of a parameter. Several may share a name (AMB-12).
     *
     * @param name the name
     * @param isArray true if it names an array
     */
    void declareField(String name, boolean isArray) {
        fields.add(name);
        if (!isArray) {
            singleFields.add(name);
        }
    }

    /**
     * Records a name that {@code set} changes without an index: it cannot be the one of an array (AMB-52).
     *
     * @param name the name
     * @param location its place
     */
    void useWithoutIndex(String name, SourceLocation location) {
        changedNames.putIfAbsent(name, location);
    }

    /**
     * Records the name of a field that an expression uses.
     *
     * @param last last part of the name
     * @param parts number of parts
     */
    void useName(String last, int parts) {
        usedNames.merge(last, parts, Math::max);
    }

    /**
     * Records the name of a saved position.
     *
     * @param name the name
     */
    void declarePosition(String name) {
        positions.add(name);
    }

    /**
     * Records the name of a global variable.
     *
     * @param name the name
     */
    void declareGlobal(String name) {
        globals.add(name);
    }

    /**
     * Sets the byte order at the start of a message (AMB-30).
     *
     * <p>A command outside the types is never met while a message is processed, so it cannot change the order on
     * the way. Two different orders would leave a doubt, and a wrong guess would give wrong values silently.
     *
     * @param order the order
     * @param location its place
     */
    void setByteOrder(ByteOrder order, SourceLocation location) {
        if (byteOrder != null && byteOrder != order) {
            throw Problems.invalid("another byte order is already stated outside the types: to change it within a"
                    + " message, state it inside a type", location);
        }
        byteOrder = order;
    }

    /**
     * Tells whether a byte order is stated outside the types.
     *
     * @return true if there is one
     */
    boolean hasByteOrder() {
        return byteOrder != null;
    }

    /**
     * Records a use, to be checked once every file is read.
     *
     * @param kind what the name is used for
     * @param name the name
     * @param location place of the use
     */
    void use(Use kind, String name, SourceLocation location) {
        uses.computeIfAbsent(kind, one -> new LinkedHashMap<>()).putIfAbsent(name, location);
    }

    /**
     * Tells whether a constant or a member of an enum is defined.
     *
     * @param name full name
     * @return true if it is
     */
    boolean hasConstant(String name) {
        int end = name.lastIndexOf("::");
        return constants.containsKey(name) || BuiltIns.isConstant(name)
                || hasMember(name.substring(0, end), name.substring(end + 2));
    }

    /**
     * Tells whether an enum has a member, itself or through its base.
     *
     * @param type name of an enum, or of an alias of an enum
     * @param member name of the member
     * @return true if it has
     */
    boolean hasMember(String type, String member) {
        TypeShape shape = shapes.get(type);
        TypeDefinition definition = shape == null ? null : types.get(shape.root());
        while (definition instanceof TypeDefinition.Enumeration one) {
            if (members.get(one.name()).contains(member)) {
                return true;
            }
            definition = one.base().orElse(null);
        }
        return false;
    }

    /**
     * Checks that every name used is defined. Called once every file is read.
     */
    void checkUses() {
        uses.forEach((kind, names) -> names.forEach((name, location) -> check(kind, name, location)));
        changedNames.forEach((name, location) -> {
            if (!singleFields.contains(name) && fields.contains(name)) {
                throw Problems.invalid(Problems.quoted(name) + " is an array: 'set' needs an index", location);
            }
        });
    }

    /**
     * Checks one use.
     *
     * @param kind what the name is used for
     * @param name the name
     * @param location place of the use
     */
    private void check(Use kind, String name, SourceLocation location) {
        boolean known = switch (kind) {
            case TYPE, SWITCH_WITH_VALUE, SWITCH_WITHOUT_VALUE -> types.containsKey(name);
            case CONSTANT -> hasConstant(name);
            case FUNCTION -> functions.containsKey(name);
            case GLOBAL -> globals.contains(name);
            case FIELD -> fields.contains(name);
            case POSITION -> positions.contains(name);
        };
        if (!known) {
            throw Problems.undefined(kind.label, name, location);
        }
        if (types.get(name) instanceof TypeDefinition.Switch one) {
            if (kind == Use.SWITCH_WITH_VALUE && !one.onValue()) {
                throw Problems.invalid("switch " + Problems.quoted(name) + " takes no value", location);
            }
            if (kind == Use.SWITCH_WITHOUT_VALUE && one.onValue()) {
                throw Problems.invalid("switch " + Problems.quoted(name) + " needs a value", location);
            }
        }
    }

    /**
     * Refuses a name that the language keeps for its own types.
     *
     * @param name the name
     * @param location its place
     */
    private static void refuseBuiltInType(String name, SourceLocation location) {
        if (BasicType.of(name).isPresent() || BuiltIns.PARAMETER_TYPES.contains(name)
                || name.equals(BuiltIns.NO_TYPE)) {
            throw Problems.duplicate("type", name, location);
        }
    }

    /**
     * Refuses a type that differs from its declaration.
     *
     * @param declared the declaration, or {@code null}
     * @param shape the type
     * @param location its place
     */
    private static void checkSameShape(TypeShape declared, TypeShape shape, SourceLocation location) {
        if (declared != null && !declared.equals(shape)) {
            throw Problems.invalid(
                    "type " + Problems.quoted(shape.root()) + " differs from its declaration", location);
        }
    }

    /**
     * Gives the checked description.
     *
     * @param protocol names of the protocol
     * @param message layout of the messages
     * @return the description, which later changes of this registry do not affect
     */
    Description toDescription(ProtocolInfo protocol, MessageLayout message) {
        return new Description(protocol, message, Optional.ofNullable(byteOrder), types, functions, constants,
                usedNames);
    }
}
