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
import io.github.fsoaidev.wsgdcodec.internal.model.BasicType;
import io.github.fsoaidev.wsgdcodec.internal.model.FieldType;
import io.github.fsoaidev.wsgdcodec.internal.model.TypeDefinition;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Finds the types behind their names. Built once for a description, then shared by threads.
 *
 * <p>The aliases are followed once, when it is built. Otherwise a long chain of aliases would slow down every field
 * (QR-SEC-002).
 */
public final class TypeResolver {

    /** Types of the description, by name. */
    private final Map<String, TypeDefinition> types;

    /** What each alias stands for, by its name. */
    private final Map<String, ResolvedType> aliases = new HashMap<>();

    /**
     * Follows the aliases of a description.
     *
     * @param types types of the description, in the order of the text: an alias only names a type that precedes it
     */
    TypeResolver(Map<String, TypeDefinition> types) {
        this.types = types;
        for (TypeDefinition type : types.values()) {
            if (type instanceof TypeDefinition.Alias alias) {
                aliases.put(alias.name(), resolve(alias.target(), alias.location()));
            }
        }
    }

    /**
     * Finds the type of a field.
     *
     * @param type the type as it is written
     * @param location place of the field
     * @return the type
     */
    public ResolvedType resolve(FieldType type, SourceLocation location) {
        return switch (type) {
            case FieldType.Named named -> find(named.name()).with(named.argument(), named.specifications());
            case FieldType.InlineStruct struct ->
                    inPlace(new TypeDefinition.Structure("", struct.body(), location));
            case FieldType.InlineBitfield bitfield ->
                    inPlace(new TypeDefinition.Bitfield("", bitfield.bits(), bitfield.members(), location));
        };
    }

    /**
     * Finds a type.
     *
     * @param name its name, checked at load
     * @return the type
     */
    public ResolvedType find(String name) {
        ResolvedType alias = aliases.get(name);
        return alias != null ? alias
                : ResolvedType.of(name, BasicType.of(name), Optional.ofNullable(types.get(name)));
    }

    /**
     * Gives the type of a content that is written in place.
     *
     * @param content the content
     * @return the type
     */
    private static ResolvedType inPlace(TypeDefinition content) {
        return ResolvedType.of(content.name(), Optional.empty(), Optional.of(content));
    }
}
