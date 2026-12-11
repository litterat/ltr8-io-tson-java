/*
 * Copyright (c) 2026, Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.ltr8.uuid;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.module.ModuleDescriptor;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The public surface is exactly the one the project settled, so that nothing is added to it unnoticed. */
class PublicSurfaceTest {

    @Test
    void theOnlyPublicTypesAreTheSettled() throws Exception {
        Path root = Path.of(Uuids.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        String packageName = Uuids.class.getPackageName();
        Path dir = root.resolve(packageName.replace('.', '/'));
        Set<String> exported = new TreeSet<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".class") || name.equals("package-info.class")) {
                    continue;
                }
                String binary = packageName + "." + name.substring(0, name.length() - ".class".length());
                Class<?> type = Class.forName(binary);
                if (accessible(type)) {
                    exported.add(binary.substring(packageName.length() + 1));
                }
            }
        }
        assertEquals(Set.of("Uuids", "UuidSyntaxException", "UuidSyntaxException$Reason", "UuidVariant", "UuidParser",
                "UuidParser$Builder", "UuidConstraintException", "UuidConstraintException$Constraint", "UuidValue",
                "UuidRefusal", "UuidReader", "UuidOptionRefusal", "UuidOptionRefusal$Option",
                "UuidOptionRefusal$Violation"), exported);
    }

    @Test
    void uuidsHasExactlyTheSettledMembers() {
        assertEquals(Set.of("field NIL", "field MAX", "field OCTET_ORDER", "parse(CharSequence)",
                "parse(CharSequence,int,int)", "parse(CharSequence,UuidValue,UuidRefusal)",
                "parse(CharSequence,int,int,UuidValue,UuidRefusal)", "tryParse(CharSequence)",
                "tryParse(CharSequence,int,int)", "isValid(CharSequence)", "isValid(CharSequence,int,int)",
                "parse(byte[],int,int)", "parse(byte[],int,int,UuidValue,UuidRefusal)", "tryParse(byte[],int,int)",
                "isValid(byte[],int,int)", "parser()", "writeText(long,long,byte[],int)",
                "writeText(long,long,StringBuilder)", "ofBytes(byte[])", "ofBytes(byte[],int)", "toBytes(UUID)",
                "toBytes(UUID,byte[],int)", "variant(UUID)", "version(UUID)", "unixMillis(UUID)",
                "timestampField(UUID)", "timestampInstant(UUID)"), publicMembers(Uuids.class));
    }

    @Test
    void theParserHasExactlyTheSettledMembers() {
        assertEquals(Set.of("field ANY", "parse(CharSequence)", "parse(CharSequence,int,int)",
                "parse(CharSequence,UuidValue,UuidRefusal)", "parse(CharSequence,int,int,UuidValue,UuidRefusal)",
                "reader(UuidValue,UuidRefusal)", "tryParse(CharSequence)", "tryParse(CharSequence,int,int)",
                "isValid(CharSequence)", "isValid(CharSequence,int,int)", "parse(byte[],int,int)",
                "parse(byte[],int,int,UuidValue,UuidRefusal)", "tryParse(byte[],int,int)", "isValid(byte[],int,int)",
                "violation(UUID)", "variants()", "versions()"), publicMembers(UuidParser.class));
        assertEquals(Set.of("variants(Collection)", "variants(UuidVariant[])", "versions(Collection)",
                "versions(long[])", "validate(UuidOptionRefusal)", "build()"), publicMembers(UuidParser.Builder.class));
    }

    @Test
    void theFunctionsAreAValueOfTwoHalvesAndARefusalOfTwoKinds() {
        assertEquals(Set.of("of(long,long)"), publicMembers(UuidValue.class));
        assertTrue(UuidValue.class.isAnnotationPresent(FunctionalInterface.class));
        assertEquals(Set.of("syntax(CharSequence,int,int,Reason,int)",
                "constraint(CharSequence,int,int,Constraint,long,long)", "throwing()"), publicMembers(UuidRefusal.class));
        assertTrue(UuidRefusal.class.isAnnotationPresent(FunctionalInterface.class));
        assertEquals(Set.of("read(CharSequence)", "read(CharSequence,int,int)", "read(byte[],int,int)", "parser()"),
                publicMembers(UuidReader.class));
    }

    @Test
    void theOptionRefusalIsOneFunctionOfTheOptionTheViolationTheOtherAndTheValue() {
        assertEquals(Set.of("refuse(Option,Violation,Option,long)"), publicMembers(UuidOptionRefusal.class));
        assertTrue(UuidOptionRefusal.class.isAnnotationPresent(FunctionalInterface.class));
        assertEquals(List.of(UuidOptionRefusal.Option.VARIANTS, UuidOptionRefusal.Option.VERSIONS),
                List.of(UuidOptionRefusal.Option.values()));
        assertEquals(List.of(UuidOptionRefusal.Violation.EMPTY, UuidOptionRefusal.Violation.OUT_OF_RANGE,
                UuidOptionRefusal.Violation.CONFLICT), List.of(UuidOptionRefusal.Violation.values()));
    }

    @Test
    void theParserItsReaderItsBuilderAndTheExceptionsCannotBeMadeOutsideThePackage() {
        for (Class<?> type : List.of(UuidParser.class, UuidParser.Builder.class, UuidConstraintException.class,
                UuidSyntaxException.class, UuidReader.class)) {
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                assertFalse(Modifier.isPublic(constructor.getModifiers()) || Modifier.isProtected(
                        constructor.getModifiers()), constructor::toString);
            }
        }
    }

    @Test
    void uuidsHoldsOnlyStaticMembers() {
        for (Method method : Uuids.class.getDeclaredMethods()) {
            assertTrue(Modifier.isStatic(method.getModifiers()), method::toString);
        }
    }

    @Test
    void uuidsCannotBeMade() {
        for (Constructor<?> constructor : Uuids.class.getDeclaredConstructors()) {
            assertTrue(Modifier.isPrivate(constructor.getModifiers()), constructor::toString);
        }
    }

    @Test
    void theModuleExportsTheOnePackage() throws Exception {
        Path root = Path.of(Uuids.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        ModuleDescriptor module;
        try (InputStream in = Files.newInputStream(root.resolve("module-info.class"))) {
            module = ModuleDescriptor.read(in);
        }
        assertEquals("io.ltr8.uuid " + Set.of("io.ltr8.uuid"), module.name() + " "
                + module.exports().stream().map(ModuleDescriptor.Exports::source).collect(Collectors.toSet()));
    }

    @Test
    void theExceptionHasExactlyTheSettledMembers() {
        assertEquals(Set.of("reason()", "index()"), publicMembers(UuidSyntaxException.class));
    }

    @Test
    void theExceptionIsAnIllegalArgumentException() {
        assertEquals(IllegalArgumentException.class, UuidSyntaxException.class.getSuperclass());
    }

    @Test
    void theConstraintExceptionHasExactlyTheSettledMembers() {
        assertEquals(Set.of("constraint()", "uuid()"), publicMembers(UuidConstraintException.class));
        assertEquals(IllegalArgumentException.class, UuidConstraintException.class.getSuperclass());
    }

    @Test
    void theConstraintsAreTheTwoCodesInJudgingOrder() {
        assertEquals(List.of(UuidConstraintException.Constraint.VARIANTS, UuidConstraintException.Constraint.VERSIONS),
                List.of(UuidConstraintException.Constraint.values()));
    }

    @Test
    void theReasonsAreTheThreeCodes() {
        assertEquals(Set.of("field LENGTH", "field SEPARATOR", "field DIGIT", "values()", "valueOf(String)"),
                publicMembers(UuidSyntaxException.Reason.class));
    }

    @Test
    void theVariantsAreTheFourRanges() {
        assertEquals(Set.of("field NCS_COMPATIBLE", "field IETF", "field MICROSOFT_COMPATIBLE",
                "field RESERVED_FUTURE", "values()", "valueOf(String)"), publicMembers(UuidVariant.class));
    }

    @Test
    void thePublicClassesAreFinal() {
        for (Class<?> type : List.of(Uuids.class, UuidSyntaxException.class, UuidParser.class, UuidParser.Builder.class,
                UuidConstraintException.class, UuidReader.class)) {
            assertTrue(Modifier.isFinal(type.getModifiers()), type::toString);
        }
    }

    /** Public, and public all the way out, so that code outside the package can name it. */
    private static boolean accessible(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getEnclosingClass()) {
            if (!Modifier.isPublic(c.getModifiers())) {
                return false;
            }
        }
        return true;
    }

    /** The public members {@code type} declares, constructors and fields included, as name and parameter types. */
    private static Set<String> publicMembers(Class<?> type) {
        Set<String> members = new TreeSet<>();
        for (Method method : type.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && !method.isSynthetic() && !method.isBridge()) {
                StringJoiner parameters = new StringJoiner(",", method.getName() + "(", ")");
                for (Class<?> parameter : method.getParameterTypes()) {
                    parameters.add(parameter.getSimpleName());
                }
                members.add(parameters.toString());
            }
        }
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            if (Modifier.isPublic(constructor.getModifiers())) {
                members.add("new " + constructor);
            }
        }
        for (Field field : type.getDeclaredFields()) {
            if (Modifier.isPublic(field.getModifiers())) {
                members.add("field " + field.getName());
            }
        }
        return members;
    }
}
