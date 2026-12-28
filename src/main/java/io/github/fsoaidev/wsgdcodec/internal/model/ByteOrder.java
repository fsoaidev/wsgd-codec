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

/**
 * Order of the bytes of a value.
 */
public enum ByteOrder {

    /** The first byte is the most significant one. */
    BIG_ENDIAN,

    /** The first byte is the least significant one. */
    LITTLE_ENDIAN,

    /** The order of the machine that runs the library. */
    AS_HOST;

    /**
     * Gives the order as the JDK names it.
     *
     * @return the order
     */
    public java.nio.ByteOrder toJava() {
        return switch (this) {
            case BIG_ENDIAN -> java.nio.ByteOrder.BIG_ENDIAN;
            case LITTLE_ENDIAN -> java.nio.ByteOrder.LITTLE_ENDIAN;
            case AS_HOST -> java.nio.ByteOrder.nativeOrder();
        };
    }
}
