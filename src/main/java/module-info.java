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
/**
 * Decodes and encodes binary messages from Wireshark Generic Dissector descriptions.
 *
 * <p>Applications start with {@link io.github.fsoaidev.wsgdcodec.api}. The package
 * {@link io.github.fsoaidev.wsgdcodec.spi} holds what they can implement. The packages below {@code internal} are
 * not exported.
 *
 * <p>This library is neither designed nor qualified for critical use. Integrators carry out their own
 * safety analysis.
 */
module io.github.fsoaidev.wsgdcodec {
    exports io.github.fsoaidev.wsgdcodec.api;
    exports io.github.fsoaidev.wsgdcodec.api.diagnostic;
    exports io.github.fsoaidev.wsgdcodec.api.option;
    exports io.github.fsoaidev.wsgdcodec.spi;

    requires org.antlr.antlr4.runtime;
}
