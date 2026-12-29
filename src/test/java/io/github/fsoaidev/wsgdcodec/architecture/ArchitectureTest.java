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
package io.github.fsoaidev.wsgdcodec.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.AccessTarget.CodeUnitCallTarget;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.dependencies.SliceAssignment;
import com.tngtech.archunit.library.dependencies.SliceIdentifier;
import java.io.IOException;
import java.io.InputStream;
import java.lang.module.ModuleDescriptor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks the compiled library against {@code docs/architecture/structure.sysml} (QR-MNT-005, QR-SEC-007).
 *
 * <p>Rules accept an empty library, so that a version without code still builds.
 */
class ArchitectureTest {

    /** Parent of every package. It holds no type itself (ADR 0026). */
    private static final String ROOT = "io.github.fsoaidev.wsgdcodec";

    /** Package of the entry points. */
    private static final String API = ROOT + ".api";

    /** Package of what applications implement. */
    private static final String SPI = ROOT + ".spi";

    /** Packages that applications can see. */
    private static final Set<String> PUBLIC = Set.of(API, API + ".diagnostic", API + ".option", SPI);

    /** Parent of the packages that applications cannot see. */
    private static final String INTERNAL = ROOT + ".internal";

    /** Folder of the compiled library. */
    private static final Path CLASSES = Path.of("target", "classes");

    /** Types of the API that may call the internal packages. The others only carry data. */
    private static final Set<String> ENTRY_POINTS = Set.of(API + ".WsgdCodec", API + ".DescriptionSources");

    /** Types of the package {@code api} that the internal packages may use. They depend on nothing. */
    private static final Set<String> SHARED_DATA = Set.of(
            API + ".ErrorCode", API + ".MessageDirection", API + ".ProtocolInfo");

    /** Internal packages, each with the internal packages that it may use. */
    private static final Map<String, Set<String>> ALLOWED = new TreeMap<>(Map.ofEntries(
            Map.entry("loader", Set.of("model", "length", "failure", "diagnostics", "limits")),
            Map.entry("decoder", Set.of(
                    "model", "evaluator", "length", "converter", "keys", "bits", "failure", "diagnostics", "limits")),
            Map.entry("encoder", Set.of(
                    "model", "evaluator", "length", "converter", "keys", "bits", "failure", "diagnostics", "limits")),
            Map.entry("evaluator", Set.of(
                    "model", "converter", "keys", "bits", "failure", "diagnostics", "limits")),
            Map.entry("length", Set.of("model", "failure")),
            Map.entry("converter", Set.of("model", "bits", "failure")),
            Map.entry("bits", Set.of("failure", "limits")),
            Map.entry("model", Set.of()),
            Map.entry("keys", Set.of("failure")),
            Map.entry("diagnostics", Set.of("failure")),
            Map.entry("limits", Set.of("failure")),
            Map.entry("failure", Set.of())));

    /** Internal packages that the entry points may use (ADR 0029). */
    private static final Set<String> ALLOWED_FOR_API = Set.of(
            "model", "loader", "evaluator", "decoder", "encoder", "failure", "diagnostics");

    /** Exceptions that only the entry points create (ADR 0023). */
    private static final Set<String> PUBLIC_EXCEPTIONS = Set.of(
            API + ".WsgdException", API + ".DescriptionException", API + ".DecodeException", API + ".EncodeException");

    /** Classes of the library, without the tests. */
    private static JavaClasses library;

    /** Reads the compiled library. */
    @BeforeAll
    static void readLibrary() {
        assertTrue(Files.isDirectory(CLASSES), "compile the library first");
        library = new ClassFileImporter().importPath(CLASSES);
    }

    /**
     * Names of the internal packages.
     *
     * @return the names, in alphabetical order
     */
    static Stream<String> internalPackages() {
        return ALLOWED.keySet().stream();
    }

    /** The internal packages form no cycle, sub-packages included. */
    @Test
    void internalPackagesHaveNoCycle() {
        check(slices().matching(INTERNAL + ".(**)").should().beFreeOfCycles());
    }

    /**
     * An internal package uses only the packages allowed by the model.
     *
     * @param name name of the package
     */
    @ParameterizedTest
    @MethodSource("internalPackages")
    void internalPackageUsesOnlyAllowedPackages(String name) {
        String[] forbidden = ALLOWED.keySet().stream()
                .filter(other -> !other.equals(name) && !ALLOWED.get(name).contains(other))
                .map(other -> INTERNAL + "." + other + "..")
                .toArray(String[]::new);
        check(noClasses().that().resideInAPackage(INTERNAL + "." + name + "..")
                .should().dependOnClassesThat().resideInAnyPackage(forbidden));
    }

    /** The public packages form no cycle: {@code api} may use the others, never the reverse. */
    @Test
    void publicPackagesHaveNoCycle() {
        check(noClasses().that().resideInAnyPackage(API + ".diagnostic", API + ".option", SPI)
                .should().dependOnClassesThat().resideInAnyPackage(API, INTERNAL + ".."));
        check(slices().assignedFrom(new SliceAssignment() {
            /**
             * Puts each public package in its own slice.
             *
             * @param type a class of the library
             * @return the slice, or none for an internal class
             */
            @Override
            public SliceIdentifier getIdentifierOf(JavaClass type) {
                return PUBLIC.contains(type.getPackageName())
                        ? SliceIdentifier.of(type.getPackageName()) : SliceIdentifier.ignore();
            }

            /**
             * Describes the slices.
             *
             * @return the text
             */
            @Override
            public String getDescription() {
                return "public packages";
            }
        }).should().beFreeOfCycles());
    }

    /**
     * The module exports the public packages, and nothing else.
     *
     * @throws IOException if the module cannot be read
     */
    @Test
    void moduleExportsOnlyPublicPackages() throws IOException {
        try (InputStream module = Files.newInputStream(CLASSES.resolve("module-info.class"))) {
            Set<ModuleDescriptor.Exports> exports = ModuleDescriptor.read(module).exports();
            assertEquals(PUBLIC, exports.stream().map(ModuleDescriptor.Exports::source).collect(Collectors.toSet()));
            assertTrue(exports.stream().noneMatch(ModuleDescriptor.Exports::isQualified));
        }
    }

    /** Applications cannot create the exceptions (ADR 0023), nor see what they are made from. */
    @Test
    void applicationsCannotCreateExceptions() {
        for (String name : PUBLIC_EXCEPTIONS) {
            assertTrue(library.get(name).getConstructors().stream().noneMatch(one ->
                    one.getModifiers().contains(JavaModifier.PUBLIC)
                            || one.getModifiers().contains(JavaModifier.PROTECTED)), name);
        }
        assertFalse(library.get(API + ".ErrorDetails").getModifiers().contains(JavaModifier.PUBLIC));
    }

    /** Every class is in a public package or in a package of the model, and no public package is empty. */
    @Test
    void everyPackageIsInTheModel() {
        Set<String> found = new TreeSet<>();
        Set<String> unknown = new TreeSet<>();
        for (JavaClass type : library) {
            String name = type.getPackageName();
            if (PUBLIC.contains(name)) {
                found.add(name);
            }
            boolean known = PUBLIC.contains(name) || type.getSimpleName().equals("module-info")
                    || ALLOWED.keySet().stream().anyMatch(part ->
                            name.equals(INTERNAL + "." + part) || name.startsWith(INTERNAL + "." + part + "."));
            if (!known) {
                unknown.add(name);
            }
        }
        assertEquals(Set.of(), unknown, "add these packages to structure.sysml and to this test");
        assertEquals(new TreeSet<>(PUBLIC), found, "a rule on an empty package checks nothing");
    }

    /** Only the entry points of the API call the internal packages. */
    @Test
    void onlyEntryPointsUseInternalPackages() {
        check(noClasses().that().resideInAnyPackage(API + "..", SPI + "..").and(isNot(ENTRY_POINTS))
                .should().dependOnClassesThat().resideInAPackage(INTERNAL + ".."));
    }

    /** The entry points use only the internal packages allowed by the model. */
    @Test
    void entryPointsUseOnlyAllowedPackages() {
        String[] forbidden = ALLOWED.keySet().stream().filter(name -> !ALLOWED_FOR_API.contains(name))
                .map(name -> INTERNAL + "." + name + "..").toArray(String[]::new);
        check(noClasses().that().resideInAPackage(API).should().dependOnClassesThat().resideInAnyPackage(forbidden));
    }

    /** The internal packages use three types of the package {@code api}, which depend on nothing. */
    @Test
    void internalPackagesUseOnlySharedData() {
        check(noClasses().that().resideInAPackage(INTERNAL + "..").should().dependOnClassesThat(
                JavaClass.Predicates.resideInAPackage(API).and(isNot(SHARED_DATA))));
        for (String name : SHARED_DATA) {
            check(noClasses().that(isOneOf(Set.of(name))).should().dependOnClassesThat(
                    JavaClass.Predicates.resideInAPackage(ROOT + "..").and(isNot(Set.of(name)))));
        }
    }

    /** The internal packages signal a failure by the internal exception, never by a public one. */
    @Test
    void internalPackagesDoNotUsePublicExceptions() {
        check(noClasses().that().resideInAPackage(INTERNAL + "..")
                .should().dependOnClassesThat(isOneOf(PUBLIC_EXCEPTIONS)));
    }

    /** No class opens a connection, starts a process, or reaches such calls by reflection. */
    @Test
    void nothingUsesNetworkProcessesOrReflection() {
        check(noClasses().should().dependOnClassesThat().resideInAnyPackage(
                "java.net..", "javax.net..", "java.nio.channels..", "java.rmi..", "javax.naming..",
                "java.lang.reflect..", "java.lang.foreign..", "sun..", "jdk..", "com.sun.."));
        check(noClasses().should().dependOnClassesThat(isOneOf(Set.of(
                "java.lang.ProcessBuilder", "java.lang.Process", "java.lang.ProcessHandle", "java.lang.ClassLoader",
                "java.util.ServiceLoader"))));
        check(noClasses().should().callCodeUnitWhere(target(isCall(Map.of(
                "java.lang.Runtime", List.of("exec", "load", "loadLibrary"),
                "java.lang.System", List.of("load", "loadLibrary"),
                "java.lang.Class", List.of("forName", "getResource", "getResourceAsStream"))))));
    }

    /** Only the loader reads files, and only it uses ANTLR, which can open files too. */
    @Test
    void onlyTheLoaderReadsFiles() {
        String loader = INTERNAL + ".loader..";
        check(noClasses().that().resideOutsideOfPackage(loader)
                .should().dependOnClassesThat().resideInAnyPackage(
                        "java.nio.file.attribute..", "java.nio.file.spi..", "java.util.zip..", "java.util.jar..",
                        "org.antlr.."));
        check(noClasses().that().resideOutsideOfPackage(loader)
                .should().dependOnClassesThat(isOneOf(Set.of(
                        "java.nio.file.Files", "java.nio.file.FileSystem", "java.nio.file.FileSystems",
                        "java.io.File", "java.io.FileInputStream", "java.io.FileOutputStream", "java.io.FileReader",
                        "java.io.FileWriter", "java.io.RandomAccessFile", "java.util.Scanner"))));
        check(noClasses().that().resideOutsideOfPackage(loader)
                .should().callCodeUnitWhere(target(isCall(Map.of("java.nio.file.Path", List.of("toFile"))))));
        // These constructors open the file whose name they receive.
        check(noClasses().that().resideOutsideOfPackage(loader)
                .should().callCodeUnitWhere(target(describe("open a file by its name", call ->
                        call.getName().equals("<init>")
                                && Set.of("java.util.Formatter", "java.io.PrintStream", "java.io.PrintWriter")
                                        .contains(call.getOwner().getName())
                                && !call.getRawParameterTypes().isEmpty()
                                && call.getRawParameterTypes().getFirst().getName().equals("java.lang.String")))));
    }

    /**
     * Checks one rule on the library.
     *
     * @param rule rule to check
     */
    private static void check(ArchRule rule) {
        rule.allowEmptyShould(true).check(library);
    }

    /**
     * Matches classes by name, with the types nested in them and the arrays of them.
     *
     * @param names full names
     * @return the predicate
     */
    private static DescribedPredicate<JavaClass> isOneOf(Set<String> names) {
        return describe("are one of " + new TreeSet<>(names), type ->
                names.contains(type.getBaseComponentType().getName().split("\\$", 2)[0]));
    }

    /**
     * Matches the classes that are not in a list.
     *
     * @param names full names
     * @return the predicate
     */
    private static DescribedPredicate<JavaClass> isNot(Set<String> names) {
        return DescribedPredicate.not(isOneOf(names));
    }

    /**
     * Matches calls by class and method name.
     *
     * @param methods names of the methods of each class
     * @return the predicate
     */
    private static DescribedPredicate<CodeUnitCallTarget> isCall(Map<String, List<String>> methods) {
        return describe("are one of " + new TreeMap<>(methods), call ->
                methods.getOrDefault(call.getOwner().getName(), List.of()).contains(call.getName()));
    }
}
