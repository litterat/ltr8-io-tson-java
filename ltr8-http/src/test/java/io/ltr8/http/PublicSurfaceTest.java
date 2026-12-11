package io.ltr8.http;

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
        Path root = Path.of(MediaType.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        String packageName = MediaType.class.getPackageName();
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
        assertEquals(Set.of("MediaType", "MediaTypeSyntaxException", "MediaTypeSyntaxException$Reason",
                "MediaTypeParser", "MediaTypeParser$Builder", "MediaTypeConstraintException",
                "MediaTypeConstraintException$Constraint", "MediaTypeValue", "MediaTypeRefusal", "MediaTypeReader",
                "HeldMediaTypes"), exported);
    }

    @Test
    void theMediaTypeHasExactlyTheSettledMembers() {
        assertEquals(Set.of("parse(CharSequence)", "tryParse(CharSequence)", "isValid(CharSequence)", "parser()",
                "of(CharSequence,int,int,int,int)", "isRestrictedName(CharSequence)", "type()", "subtype()",
                "suffix()", "parameters()", "equals(Object)", "hashCode()", "toString()"),
                publicMembers(MediaType.class));
    }

    @Test
    void theParserHasExactlyTheSettledMembers() {
        assertEquals(Set.of("field ANY", "parse(CharSequence)", "tryParse(CharSequence)", "isValid(CharSequence)",
                "parse(CharSequence,MediaTypeValue,MediaTypeRefusal)",
                "parse(CharSequence,int,int,MediaTypeValue,MediaTypeRefusal)", "reader(MediaTypeValue,MediaTypeRefusal)",
                "violation(MediaType)", "allowParameters()", "types()", "suffixes()"),
                publicMembers(MediaTypeParser.class));
        assertEquals(Set.of("allowParameters(boolean)", "types(Collection)", "types(String[])",
                "suffixes(Collection)", "suffixes(String[])", "build()"), publicMembers(MediaTypeParser.Builder.class));
    }

    @Test
    void theFunctionsAreAValueOfTheComponentsAndARefusalOfTwoKinds() {
        assertEquals(Set.of("of(CharSequence,int,int,int,int)"), publicMembers(MediaTypeValue.class));
        assertTrue(MediaTypeValue.class.isAnnotationPresent(FunctionalInterface.class));
        assertEquals(Set.of("syntax(CharSequence,int,int,Reason,int)",
                "constraint(CharSequence,int,int,Constraint,int,int)", "throwing()"),
                publicMembers(MediaTypeRefusal.class));
        assertTrue(MediaTypeRefusal.class.isAnnotationPresent(FunctionalInterface.class));
        assertEquals(Set.of("read(CharSequence)", "read(CharSequence,int,int)", "parser()"),
                publicMembers(MediaTypeReader.class));
    }

    @Test
    void theHeldMediaTypesAreAValueFunctionWithItsParse() {
        assertEquals(Set.of("field COMMON", "holding(Collection)", "holding(MediaType[])", "mediaTypes()",
                "parse(CharSequence)", "parse(CharSequence,int,int)", "of(CharSequence,int,int,int,int)"),
                publicMembers(HeldMediaTypes.class));
        assertEquals(List.of(MediaTypeValue.class), List.of(HeldMediaTypes.class.getInterfaces()));
    }

    @Test
    void nothingIsMadeOutsideThePackage() {
        for (Class<?> type : List.of(MediaType.class, MediaTypeParser.class, MediaTypeParser.Builder.class,
                MediaTypeSyntaxException.class, MediaTypeConstraintException.class, MediaTypeReader.class,
                HeldMediaTypes.class)) {
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                assertFalse(Modifier.isPublic(constructor.getModifiers()) || Modifier.isProtected(
                        constructor.getModifiers()), constructor::toString);
            }
        }
    }

    @Test
    void theModuleExportsTheOnePackageAndRequiresNothing() throws Exception {
        Path root = Path.of(MediaType.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        ModuleDescriptor module;
        try (InputStream in = Files.newInputStream(root.resolve("module-info.class"))) {
            module = ModuleDescriptor.read(in);
        }
        assertEquals("io.ltr8.http " + Set.of("io.ltr8.http"), module.name() + " "
                + module.exports().stream().map(ModuleDescriptor.Exports::source).collect(Collectors.toSet()));
        assertEquals(Set.of("java.base"), module.requires().stream().map(ModuleDescriptor.Requires::name)
                .collect(Collectors.toSet()));
    }

    @Test
    void theSyntaxExceptionHasExactlyTheSettledMembers() {
        assertEquals(Set.of("reason()", "index()", "text()", "detail()",
                "detail(CharSequence,int,int,Reason,int)"),
                publicMembers(MediaTypeSyntaxException.class));
        assertEquals(IllegalArgumentException.class, MediaTypeSyntaxException.class.getSuperclass());
    }

    @Test
    void theConstraintExceptionHasExactlyTheSettledMembers() {
        assertEquals(Set.of("constraint()", "mediaType()"), publicMembers(MediaTypeConstraintException.class));
        assertEquals(IllegalArgumentException.class, MediaTypeConstraintException.class.getSuperclass());
    }

    @Test
    void theConstraintsAreTheThreeCodesInJudgingOrder() {
        assertEquals(List.of(MediaTypeConstraintException.Constraint.ALLOW_PARAMETERS,
                MediaTypeConstraintException.Constraint.TYPES, MediaTypeConstraintException.Constraint.SUFFIXES),
                List.of(MediaTypeConstraintException.Constraint.values()));
    }

    @Test
    void theReasonsAreTheFourteenCodes() {
        assertEquals(Set.of("field NO_SLASH", "field MEDIA_RANGE", "field TYPE_LENGTH", "field TYPE_CHARACTER",
                "field SUBTYPE_LENGTH", "field SUBTYPE_CHARACTER", "field TRAILING_WHITESPACE", "field SEPARATOR",
                "field PARAMETER_NAME", "field UNCLOSED_QUOTE", "field QUOTED_PAIR", "field QUOTED_CHARACTER",
                "field NO_VALUE", "field DUPLICATE_PARAMETER", "values()", "valueOf(String)"),
                publicMembers(MediaTypeSyntaxException.Reason.class));
    }

    @Test
    void thePublicClassesAreFinal() {
        for (Class<?> type : List.of(MediaType.class, MediaTypeParser.class, MediaTypeParser.Builder.class,
                MediaTypeSyntaxException.class, MediaTypeConstraintException.class, MediaTypeReader.class,
                HeldMediaTypes.class)) {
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
