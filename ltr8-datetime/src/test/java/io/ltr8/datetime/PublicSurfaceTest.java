package io.ltr8.datetime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.lang.module.ModuleDescriptor;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class PublicSurfaceTest {

    private static final Set<String> STATIC_ENTRY = Set.of("parse(CharSequence)", "parse(CharSequence,int,int)",
            "tryParse(CharSequence)", "tryParse(CharSequence,int,int)", "isValid(CharSequence)",
            "isValid(CharSequence,int,int)", "parser()");

    @Test
    void theOnlyPublicTypesAreTheSettled() throws Exception {
        Path dir = root().resolve(Dates.class.getPackageName().replace('.', '/'));
        Set<String> exported = new TreeSet<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".class") || name.equals("package-info.class")) {
                    continue;
                }
                String simple = name.substring(0, name.length() - ".class".length());
                if (accessible(Class.forName(Dates.class.getPackageName() + "." + simple))) {
                    exported.add(simple);
                }
            }
        }
        assertEquals(new TreeSet<>(Set.of("Dates", "Times", "DateTimes", "DateParser", "DateParser$Builder",
                "TimeParser", "TimeParser$Builder", "DateTimeParser", "DateTimeParser$Builder",
                "DateTimeSyntaxException", "DateTimeSyntaxException$Reason", "DateConstraintException",
                "DateConstraintException$Constraint", "TimeConstraintException", "TimeConstraintException$Constraint",
                "DateTimeConstraintException", "DateTimeConstraintException$Constraint", "DateTimeTextException",
                "DateTimeTextException$Reason", "Durations", "Periods", "DurationParser", "DurationParser$Builder",
                "PeriodParser", "PeriodParser$Builder", "SpanSyntaxException", "SpanSyntaxException$Reason",
                "DurationConstraintException", "DurationConstraintException$Constraint", "PeriodConstraintException",
                "PeriodConstraintException$Constraint", "SpanTextException", "SpanTextException$Reason")), exported);
    }

    @Test
    void theStaticEntriesHaveExactlyTheSettledMembers() {
        for (Class<?> type : List.of(Dates.class, Times.class, DateTimes.class, Durations.class, Periods.class)) {
            String value = type == Dates.class ? "LocalDate" : type == Times.class ? "OffsetTime"
                    : type == DateTimes.class ? "OffsetDateTime" : type == Durations.class ? "Duration" : "Period";
            assertEquals(union(STATIC_ENTRY, "text(" + value + ")"), publicMembers(type), type::getSimpleName);
            for (Method method : type.getDeclaredMethods()) {
                assertTrue(Modifier.isStatic(method.getModifiers()), method::toString);
            }
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                assertTrue(Modifier.isPrivate(constructor.getModifiers()), constructor::toString);
            }
        }
    }

    @Test
    void theParsersHaveExactlyTheSettledMembers() {
        Set<String> common = Set.of("field ANY", "parse(CharSequence)", "parse(CharSequence,int,int)",
                "tryParse(CharSequence)", "tryParse(CharSequence,int,int)", "isValid(CharSequence)",
                "isValid(CharSequence,int,int)", "min()", "exclusiveMin()", "max()", "exclusiveMax()");
        assertEquals(union(common, "violation(LocalDate)"), publicMembers(DateParser.class));
        assertEquals(union(common, "violation(OffsetTime)", "fractionDigits()"), publicMembers(TimeParser.class));
        assertEquals(union(common, "violation(OffsetDateTime)", "fractionDigits()"),
                publicMembers(DateTimeParser.class));
        assertEquals(union(common, "violation(Duration)", "fractionDigits()", "multipleOf()"),
                publicMembers(DurationParser.class));
        assertEquals(union(common, "violation(Period)", "multipleOf()"), publicMembers(PeriodParser.class));
        assertEquals(Set.of("min(LocalDate)", "exclusiveMin(LocalDate)", "max(LocalDate)", "exclusiveMax(LocalDate)",
                "build()"), publicMembers(DateParser.Builder.class));
        assertEquals(Set.of("min(OffsetTime)", "exclusiveMin(OffsetTime)", "max(OffsetTime)",
                "exclusiveMax(OffsetTime)", "fractionDigits(int)", "build()"), publicMembers(TimeParser.Builder.class));
        assertEquals(Set.of("min(OffsetDateTime)", "exclusiveMin(OffsetDateTime)", "max(OffsetDateTime)",
                "exclusiveMax(OffsetDateTime)", "fractionDigits(int)", "build()"),
                publicMembers(DateTimeParser.Builder.class));
        assertEquals(Set.of("min(Duration)", "exclusiveMin(Duration)", "max(Duration)", "exclusiveMax(Duration)",
                "fractionDigits(int)", "multipleOf(Duration)", "build()"), publicMembers(DurationParser.Builder.class));
        assertEquals(Set.of("min(Period)", "exclusiveMin(Period)", "max(Period)", "exclusiveMax(Period)",
                "multipleOf(Period)", "build()"), publicMembers(PeriodParser.Builder.class));
    }

    @Test
    void nothingButTheStaticEntriesMakesAParserOrAnException() {
        for (Class<?> type : List.of(DateParser.class, DateParser.Builder.class, TimeParser.class,
                TimeParser.Builder.class, DateTimeParser.class, DateTimeParser.Builder.class,
                DateTimeSyntaxException.class, DateConstraintException.class, TimeConstraintException.class,
                DateTimeConstraintException.class, DateTimeTextException.class, DurationParser.class,
                DurationParser.Builder.class, PeriodParser.class, PeriodParser.Builder.class, SpanSyntaxException.class,
                DurationConstraintException.class, PeriodConstraintException.class, SpanTextException.class)) {
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                assertFalse(Modifier.isPublic(constructor.getModifiers())
                        || Modifier.isProtected(constructor.getModifiers()), constructor::toString);
            }
        }
    }

    @Test
    void theExceptionsHaveExactlyTheSettledMembers() {
        assertEquals(Set.of("reason()", "index()", "detail()"), publicMembers(DateTimeSyntaxException.class));
        assertEquals(Set.of("constraint()", "date()"), publicMembers(DateConstraintException.class));
        assertEquals(Set.of("constraint()", "time()"), publicMembers(TimeConstraintException.class));
        assertEquals(Set.of("constraint()", "dateTime()"), publicMembers(DateTimeConstraintException.class));
        assertEquals(Set.of("reason()", "value()"), publicMembers(DateTimeTextException.class));
        assertEquals(Set.of("reason()", "index()", "detail()"), publicMembers(SpanSyntaxException.class));
        assertEquals(Set.of("constraint()", "duration()"), publicMembers(DurationConstraintException.class));
        assertEquals(Set.of("constraint()", "period()"), publicMembers(PeriodConstraintException.class));
        assertEquals(Set.of("reason()", "value()"), publicMembers(SpanTextException.class));
        for (Class<?> type : List.of(DateTimeSyntaxException.class, DateConstraintException.class,
                TimeConstraintException.class, DateTimeConstraintException.class, DateTimeTextException.class,
                SpanSyntaxException.class, DurationConstraintException.class, PeriodConstraintException.class,
                SpanTextException.class)) {
            assertEquals(IllegalArgumentException.class, type.getSuperclass(), type::getSimpleName);
        }
    }

    @Test
    void theReasonsAreTheCodesInJudgingOrder() {
        assertEquals(List.of("DIGIT", "SEPARATOR", "OFFSET", "END", "TRAILING", "FRACTION_LENGTH", "MONTH", "DAY",
                "HOUR", "MINUTE", "SECOND", "LEAP_SECOND", "OFFSET_HOUR", "OFFSET_MINUTE"),
                Arrays.stream(DateTimeSyntaxException.Reason.values()).map(Enum::name).toList());
        assertEquals(List.of("YEAR", "OFFSET_SECONDS"),
                Arrays.stream(DateTimeTextException.Reason.values()).map(Enum::name).toList());
        assertEquals(List.of("DIGIT", "DESIGNATOR", "COMPONENT", "ORDER", "END", "TRAILING", "EMPTY",
                "FRACTION_LENGTH", "MAGNITUDE", "MONTHS_RANGE"),
                Arrays.stream(SpanSyntaxException.Reason.values()).map(Enum::name).toList());
        assertEquals(List.of("MAGNITUDE", "DAYS", "MONTHS_RANGE"),
                Arrays.stream(SpanTextException.Reason.values()).map(Enum::name).toList());
    }

    @Test
    void theConstraintsAreTheCodesInJudgingOrder() {
        assertEquals(List.of("MIN", "EXCLUSIVE_MIN", "MAX", "EXCLUSIVE_MAX"),
                Arrays.stream(DateConstraintException.Constraint.values()).map(Enum::name).toList());
        List<String> fractioned = List.of("FRACTION_DIGITS", "MIN", "EXCLUSIVE_MIN", "MAX", "EXCLUSIVE_MAX");
        assertEquals(fractioned, Arrays.stream(TimeConstraintException.Constraint.values()).map(Enum::name).toList());
        assertEquals(fractioned,
                Arrays.stream(DateTimeConstraintException.Constraint.values()).map(Enum::name).toList());
        assertEquals(List.of("FRACTION_DIGITS", "MIN", "EXCLUSIVE_MIN", "MAX", "EXCLUSIVE_MAX", "MULTIPLE_OF"),
                Arrays.stream(DurationConstraintException.Constraint.values()).map(Enum::name).toList());
        assertEquals(List.of("MIN", "EXCLUSIVE_MIN", "MAX", "EXCLUSIVE_MAX", "MULTIPLE_OF"),
                Arrays.stream(PeriodConstraintException.Constraint.values()).map(Enum::name).toList());
    }

    @Test
    void thePublicClassesAreFinal() {
        for (Class<?> type : List.of(Dates.class, Times.class, DateTimes.class, DateParser.class,
                DateParser.Builder.class, TimeParser.class, TimeParser.Builder.class, DateTimeParser.class,
                DateTimeParser.Builder.class, DateTimeSyntaxException.class, DateConstraintException.class,
                TimeConstraintException.class, DateTimeConstraintException.class, DateTimeTextException.class,
                Durations.class, Periods.class, DurationParser.class, DurationParser.Builder.class, PeriodParser.class,
                PeriodParser.Builder.class, SpanSyntaxException.class, DurationConstraintException.class,
                PeriodConstraintException.class, SpanTextException.class)) {
            assertTrue(Modifier.isFinal(type.getModifiers()), type::toString);
        }
    }

    @Test
    void theModuleExportsTheOnePackageAndRequiresOnlyTheBase() throws Exception {
        ModuleDescriptor module;
        try (InputStream in = Files.newInputStream(root().resolve("module-info.class"))) {
            module = ModuleDescriptor.read(in);
        }
        assertEquals("io.ltr8.datetime", module.name());
        assertEquals(Set.of("io.ltr8.datetime"),
                module.exports().stream().map(ModuleDescriptor.Exports::source).collect(Collectors.toSet()));
        assertEquals(Set.of("java.base"),
                module.requires().stream().map(ModuleDescriptor.Requires::name).collect(Collectors.toSet()));
    }

    private static Path root() throws Exception {
        return Path.of(Dates.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    private static Set<String> union(Set<String> members, String... more) {
        Set<String> all = new TreeSet<>(members);
        all.addAll(List.of(more));
        return all;
    }

    private static boolean accessible(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getEnclosingClass()) {
            if (!Modifier.isPublic(c.getModifiers())) {
                return false;
            }
        }
        return true;
    }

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
