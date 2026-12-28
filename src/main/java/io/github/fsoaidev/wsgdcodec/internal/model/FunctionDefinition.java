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
package io.github.fsoaidev.wsgdcodec.internal.model;

import io.github.fsoaidev.wsgdcodec.api.diagnostic.SourceLocation;
import java.util.List;
import java.util.Optional;

/**
 * Function defined by the description.
 *
 * @param name the name
 * @param returnType name of the type given back, or {@code void}
 * @param parameters the parameters
 * @param body the content
 * @param location place of the definition
 */
public record FunctionDefinition(
        String name, String returnType, List<Parameter> parameters, List<Statement> body, SourceLocation location) {

    /** Copies the lists. */
    public FunctionDefinition {
        parameters = List.copyOf(parameters);
        body = List.copyOf(body);
    }

    /**
     * Direction of a parameter.
     */
    public enum Direction {

        /** Given by the caller. */
        IN,

        /** Given back to the caller. */
        OUT,

        /** Both. */
        IN_OUT
    }

    /**
     * Parameter of a function.
     *
     * @param direction the direction
     * @param type the type
     * @param name the name
     * @param defaultValue value used if the caller gives none
     */
    public record Parameter(
            Direction direction, FieldType.Named type, String name, Optional<Expression> defaultValue) {
    }
}
