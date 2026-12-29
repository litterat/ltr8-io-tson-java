package io.ltr8.tson.compiler.atom;

import static io.ltr8.tson.schema.atom.AtomLibrary.Content.NUMBER;
import static io.ltr8.tson.schema.atom.AtomLibrary.Content.STRING;
import static io.ltr8.tson.schema.atom.AtomLibrary.Content.TYPED;
import static io.ltr8.tson.schema.atom.AtomVocabulary.Decided.DECLARED;
import static io.ltr8.tson.schema.atom.AtomVocabulary.Decided.NATURAL_TYPE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.http.MediaType;
import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.internet.Host;
import io.ltr8.internet.HostName;
import io.ltr8.internet.Iri;
import io.ltr8.number.Complex;
import io.ltr8.number.Rational;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.schema.atom.AtomLibrary;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.AtomVocabulary.HostAtom;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.SchemaReferenceType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The atom a host class of the bundled libraries is read and written as by {@link AtomVocabulary#atomReading} and
 * {@link AtomVocabulary#atomWriting}, which step decided it, and the kind each atom found admits.
 */
class AtomsByHostClassRuleTest {

    private static final AtomVocabulary VOCABULARY = BundledLibraries.VOCABULARY;

    /** One host class: the kind its token takes in JSON, the atom the rule finds, and the step that decided it. */
    private record Row(Class<?> host, AtomLibrary.Content kind, String rule, AtomVocabulary.Decided step) {

        static Row same(Class<?> host, AtomLibrary.Content kind, String atom, AtomVocabulary.Decided step) {
            return new Row(host, kind, atom, step);
        }
    }

    private static final List<Row> READS = List.of(
            Row.same(boolean.class, TYPED, "boolean", NATURAL_TYPE),
            Row.same(Boolean.class, TYPED, "boolean", NATURAL_TYPE),
            Row.same(String.class, TYPED, "text", DECLARED),
            // meta.schema_reference has no root name: the kernel declares an atom with none the default.
            new Row(SchemaReference.class, STRING, null, DECLARED),
            Row.same(BigInteger.class, NUMBER, "integer", DECLARED),
            Row.same(byte.class, NUMBER, "int8", NATURAL_TYPE),
            Row.same(Byte.class, NUMBER, "int8", NATURAL_TYPE),
            Row.same(short.class, NUMBER, "int16", DECLARED),
            Row.same(Short.class, NUMBER, "int16", DECLARED),
            Row.same(int.class, NUMBER, "int32", DECLARED),
            Row.same(Integer.class, NUMBER, "int32", DECLARED),
            Row.same(long.class, NUMBER, "int64", DECLARED),
            Row.same(Long.class, NUMBER, "int64", DECLARED),
            Row.same(BigDecimal.class, NUMBER, "number", NATURAL_TYPE),
            Row.same(float.class, NUMBER, "float32", NATURAL_TYPE),
            Row.same(Float.class, NUMBER, "float32", NATURAL_TYPE),
            Row.same(double.class, NUMBER, "float64", NATURAL_TYPE),
            Row.same(Double.class, NUMBER, "float64", NATURAL_TYPE),
            Row.same(byte[].class, STRING, "bytes", NATURAL_TYPE),
            Row.same(MediaType.class, STRING, "media_type", NATURAL_TYPE),
            Row.same(URI.class, STRING, "iri_reference", DECLARED),
            Row.same(Iri.class, STRING, "iri_reference", DECLARED),
            Row.same(Inet4Address.class, STRING, "ipv4", NATURAL_TYPE),
            Row.same(Inet6Address.class, STRING, "ipv6", NATURAL_TYPE),
            Row.same(CidrInet4Network.class, STRING, "cidr4", NATURAL_TYPE),
            Row.same(CidrInet6Network.class, STRING, "cidr6", NATURAL_TYPE),
            Row.same(HostName.class, STRING, "hostname", NATURAL_TYPE),
            Row.same(Host.class, STRING, "host", NATURAL_TYPE),
            Row.same(LocalDate.class, STRING, "date", NATURAL_TYPE),
            Row.same(OffsetTime.class, STRING, "time", NATURAL_TYPE),
            Row.same(OffsetDateTime.class, STRING, "datetime", NATURAL_TYPE),
            Row.same(Duration.class, STRING, "duration", NATURAL_TYPE),
            Row.same(Period.class, STRING, "period", NATURAL_TYPE),
            Row.same(UUID.class, STRING, "uuid", NATURAL_TYPE));

    private static final List<Row> WRITES = List.of(
            new Row(SchemaReference.class, null, null, DECLARED),
            Row.same(Rational.class, null, "rational", DECLARED),
            Row.same(Complex.class, null, "complex", NATURAL_TYPE),
            Row.same(byte[].class, null, "bytes", NATURAL_TYPE),
            Row.same(MediaType.class, null, "media_type", NATURAL_TYPE),
            Row.same(URI.class, null, "iri_reference", DECLARED),
            Row.same(Iri.class, null, "iri_reference", DECLARED),
            Row.same(Inet4Address.class, null, "ipv4", NATURAL_TYPE),
            Row.same(Inet6Address.class, null, "ipv6", NATURAL_TYPE),
            Row.same(HostName.class, null, "hostname", NATURAL_TYPE),
            Row.same(Host.Address.class, null, "host", DECLARED),
            Row.same(LocalDate.class, null, "date", NATURAL_TYPE),
            Row.same(OffsetTime.class, null, "time", NATURAL_TYPE),
            Row.same(OffsetDateTime.class, null, "datetime", NATURAL_TYPE),
            Row.same(Duration.class, null, "duration", NATURAL_TYPE),
            Row.same(Period.class, null, "period", NATURAL_TYPE),
            Row.same(UUID.class, null, "uuid", NATURAL_TYPE));

    @Test
    void eachHostClassFindsTheAtomTheRuleNames() {
        for (Row row : READS) {
            check(row, VOCABULARY.atomReading(row.host()));
        }
    }

    /** The kind a host class's token takes in JSON is admitted by the atom the rule finds for it. */
    @Test
    void theAtomFoundAdmitsTheKindEachClassTakes() {
        for (Row row : READS) {
            if (row.kind() == TYPED || row.step() == null) {
                continue;
            }
            HostAtom found = VOCABULARY.atomReading(row.host()).orElseThrow();
            assertTrue(found.admits(row.kind()), row + " is found as " + found.name().orElse("an unnamed atom"));
            assertTrue(found.admits(TYPED), row.toString());
        }
    }

    /**
     * A float holds a NaN or an infinity as a string, so a float's atom admits a string's content; boolean's atom, an
     * enum's, admits a string and a number both, since JSON reads an enum by content whatever its kind ([TSON-JSON]
     * §5.2).
     */
    @Test
    void aFloatAdmitsAStringAndAnEnumEveryKind() {
        for (Class<?> host : List.of(float.class, Float.class, double.class, Double.class)) {
            assertTrue(VOCABULARY.atomReading(host).orElseThrow().admits(STRING), host.getName());
        }
        for (Class<?> host : List.of(boolean.class, Boolean.class)) {
            HostAtom found = VOCABULARY.atomReading(host).orElseThrow();
            assertTrue(found.admits(STRING), host.getName());
            assertTrue(found.admits(NUMBER), host.getName());
        }
        assertTrue(VOCABULARY.atomReading(String.class).orElseThrow().admits(STRING));
    }

    @Test
    void eachHostClassIsWrittenAsTheAtomTheRuleNames() {
        for (Row row : WRITES) {
            check(row, VOCABULARY.atomWriting(row.host()));
        }
    }

    private static void check(Row row, Optional<HostAtom> found) {
        assertEquals(Optional.ofNullable(row.rule()), found.flatMap(HostAtom::name), row.toString());
        assertEquals(Optional.ofNullable(row.step()), found.map(HostAtom::decided), row.toString());
    }

    /**
     * For each host class a library declares an identity for, the atom the rule finds reduces a value as the
     * vocabulary does: equal reductions, and so the same pairs judged one value.
     */
    @Test
    void theAtomFoundForAClassReducesAValueAsTheVocabularyDoes() {
        List<List<Object>> samples = List.of(
                List.of("caf\u00e9", "cafe\u0301", "Cafe"),
                List.of(new byte[] {1, 2}, new byte[] {1, 2}, new byte[] {2}),
                List.of(new BigDecimal("1.0"), new BigDecimal("1"), new BigDecimal("1E+2"), new BigDecimal("100")),
                List.of(OffsetTime.parse("10:00+01:00"), OffsetTime.parse("09:00Z"), OffsetTime.parse("10:00Z")),
                List.of(OffsetDateTime.parse("2026-01-01T10:00+01:00"), OffsetDateTime.parse("2026-01-01T09:00Z"),
                        OffsetDateTime.parse("2026-01-01T10:00Z")));
        for (List<Object> values : samples) {
            Class<?> host = values.getFirst().getClass();
            @SuppressWarnings("unchecked") // the atom the rule found reads and writes the host class
            RuntimeAtom<?, Object> atom = (RuntimeAtom<?, Object>) VOCABULARY.atomReading(host).orElseThrow().atom();
            for (Object left : values) {
                assertEquals(VOCABULARY.identity(left), atom.identity(left), host + " " + left);
                for (Object right : values) {
                    assertEquals(VOCABULARY.identity(left).equals(VOCABULARY.identity(right)),
                            atom.identity(left).equals(atom.identity(right)), host + " " + left + " and " + right);
                }
            }
        }
    }

    /**
     * A host class reads as the atom that holds it, whatever the token: an {@code int} is int32 from {@code 5} and
     * from {@code "5"} alike ([TSON-DATA] §2), and no class reaches a period or a duration by the secondary reads
     * they offer.
     */
    @Test
    void aClassReadsAsTheAtomThatHoldsItWhateverTheToken() throws Throwable {
        HostAtom int32 = VOCABULARY.atomReading(int.class).orElseThrow();
        assertEquals(Optional.of("int32"), int32.name());
        assertEquals(Optional.of("int64"), VOCABULARY.atomReading(long.class).orElseThrow().name());
        assertEquals(5, (int) int32.atom().bindReaderTo(int.class).invokeExact((CharSequence) "5", 0, 1));
        assertEquals(Optional.of("period"), VOCABULARY.atomReading(Period.class).orElseThrow().name());
        assertEquals(Optional.of("duration"), VOCABULARY.atomReading(Duration.class).orElseThrow().name());
        for (Class<?> other : List.of(int.class, Integer.class, long.class, Long.class, String.class)) {
            String name = VOCABULARY.atomReading(other).orElseThrow().name().orElseThrow();
            assertFalse(name.equals("period") || name.equals("duration"), other + " reads as " + name);
        }
    }

    /**
     * A write finds the atom by its class, a class the encodings write bare included, and a schema reference finds the
     * atom with no name its kernel declares the default, which a writer writes untagged.
     */
    @Test
    void aWriteFindsTheAtomByItsClass() {
        assertEquals(Optional.of("text"), VOCABULARY.atomWriting(String.class).orElseThrow().name());
        assertEquals(Optional.of("int32"), VOCABULARY.atomWriting(int.class).orElseThrow().name());
        assertEquals(Optional.of("boolean"), VOCABULARY.atomWriting(boolean.class).orElseThrow().name());
        assertEquals(Optional.of("iri_reference"), VOCABULARY.atomWriting(URI.class).orElseThrow().name());
        assertEquals(Optional.empty(), VOCABULARY.atomWriting(SchemaReference.class).orElseThrow().name());
    }

    /** A class one atom reads beside its natural type, and none holds, is refused rather than handed to that atom. */
    @Test
    void aClassNoAtomHoldsIsRefusedNamingTheCandidatesAndTheFix() {
        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> VOCABULARY.atomReading(Instant.class));
        assertEquals("no atom is decided for reading java.time.Instant: datetime read it, and none has it as its "
                + "natural type, and no library declares its default: declare one with defaultFor(Instant.class, name) "
                + "on the library that registers it", refused.getMessage());
        assertEquals(refused.getMessage(), assertThrows(IllegalStateException.class,
                () -> VOCABULARY.atomReading(Instant.class)).getMessage());
        assertThrows(IllegalStateException.class, () -> VOCABULARY.atomReading(LocalTime.class));
        assertTrue(VOCABULARY.atomReading(StringBuilder.class).isEmpty(), "no atom reads it");
    }
}
