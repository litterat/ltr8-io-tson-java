package io.ltr8.tson;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.BindMismatchException;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.CountType;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code meta.count} at the front door: a schema importing the kernel alone writes and refines it, every count facet
 * is one, it has one spelling, and a host class binds it to any integral target.
 */
class MetaCountTest {

    private static final String ID = "https://example.test/count.tn";

    private static final String SCHEMA = """
            !!id:"https://example.test/count.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !schema {
              few      => !meta.count ^ { max: 10 }
              positive => !meta.count ^ { min: 1 }
              t        => { n: meta.count  few?: few }
            }
            """;

    /** {@code t} with the one field each binding record below declares. */
    private static final String BOUND = """
            !!id:"https://example.test/count.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !schema {
              t => { n: meta.count }
            }
            """;

    private static Tson tson(String schema, Class<?> bound) {
        DataNameBinder binder = name -> "t".equals(name) ? bound : BundledLibraries.MODEL_BINDER.resolve(name);
        SchemaSource source = uri -> schema;
        return BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(source))
                .withDataBindContext(DataBindContext.builder().nameBinder(binder).build()));
    }

    private static Tson tson() {
        return BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of((SchemaSource) uri -> SCHEMA)));
    }

    private static String doc(String body) {
        return "!!import:\"" + ID + "\"\n" + body;
    }

    private static List<Diagnostic.Code> codes(String body) {
        return tson().validate(doc(body)).stream().map(Diagnostic::code).toList();
    }

    /** A kernel-only schema: the refinements are count bodies chained to {@code meta.count}. */
    @Test
    void aSchemaImportingTheKernelAloneRefinesACount() {
        TsonSchema schema = tson().resolve(SCHEMA);

        CountType few = (CountType) schema.entries().get("few");
        assertEquals(new CountType(Optional.empty(), Optional.of(10L)), few.withChain(TypeChain.EMPTY));
        assertEquals(List.of("meta.count"), TypeChain.supertypesOf(schema.entries().get("positive")));
    }

    @Test
    void aCountAdmitsItsRangeAndRefusesTheRest() {
        assertEquals(List.of(), codes("!t { n: 0  few: 10 }"));
        assertEquals(List.of(), codes("!t { n: 9223372036854775807 }"));
        assertEquals(List.of(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION), codes("!t { n: 0  few: 11 }"));
        assertEquals(List.of(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION), codes("!t { n: 9223372036854775808 }"));
        for (String spelling : List.of("-1", "+5", "0x5", "1_0", "-0", "007", "1.0", "1e2")) {
            assertEquals(List.of(Diagnostic.Code.ATOM_FORM_INVALID), codes("!t { n: %s }".formatted(spelling)),
                    spelling);
        }
    }

    /** Every count facet in the bundled documents is a {@code meta.count}: an integer's spelling is refused there. */
    @Test
    void aCountFacetHasOneSpelling() {
        for (String facet : List.of("!text ^ { min_length: +5 }", "!text ^ { max_length: 0x10 }",
                "!meta.array { element_type: text  max_items: 1_000 }", "!text ^ { length: -0 }",
                "!bytes ^ { length: 032 }")) {
            List<Diagnostic> problems = BundledTson.of().validateSchema("""
                    !!id:"https://example.test/facet.tn"
                    !!import:"https://tson.io/2027/41/m/meta.tn"
                    !!import:"https://tson.io/2027/41/m/binary.tn"
                    !schema { f => %s }
                    """.formatted(facet));
            assertEquals(1, problems.size(), facet);
            assertTrue(problems.getFirst().message().contains("is not a count"), problems.getFirst().message());
        }
    }

    @Test
    void numericCountIsNoName() {
        List<Diagnostic> problems = BundledTson.of().validateSchema("""
                !!id:"https://example.test/old.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema { t => { n: numeric.count } }
                """);

        assertEquals(1, problems.size());
        assertTrue(problems.getFirst().message().contains("unresolved reference 'numeric.count'"),
                problems.getFirst().message());
    }

    // ── Binding ──────────────────────────────────────────────────────────

    public record AsLong(long n) {
    }

    public record AsInt(int n) {
    }

    public record AsInteger(Integer n) {
    }

    public record AsBigInteger(BigInteger n) {
    }

    public record AsDouble(double n) {
    }

    public record AsText(String n) {
    }

    /** A count is a {@code long}; the other integral targets bind too, each exact or refused. */
    @Test
    void aCountBindsTheIntegralTargets() {
        assertEquals(new AsLong(Long.MAX_VALUE), tson(BOUND, AsLong.class).objectReader()
                .read(doc("!t { n: 9223372036854775807 }"), AsLong.class));
        assertEquals(new AsInt(7), tson(BOUND, AsInt.class).objectReader().read(doc("!t { n: 7 }"), AsInt.class));
        assertEquals(new AsInteger(7), tson(BOUND, AsInteger.class).objectReader()
                .read(doc("!t { n: 7 }"), AsInteger.class));
        assertEquals(new AsBigInteger(BigInteger.valueOf(7)), tson(BOUND, AsBigInteger.class).objectReader()
                .read(doc("!t { n: 7 }"), AsBigInteger.class));
    }

    /** A count is no measurement and no text: neither target is one a count produces, refused where it is wired. */
    @Test
    void aFloatingOrTextTargetIsRefusedAtCompile() {
        for (Class<?> target : List.of(AsDouble.class, AsText.class)) {
            BindMismatchException thrown = assertThrows(BindMismatchException.class,
                    () -> tson(BOUND, target).bindRegistry().get(ID), target.getName());
            assertTrue(thrown.getMessage().contains("cannot produce"), thrown.getMessage());
        }
    }

    @Test
    void aBoundCountIsWrittenAsItsDigits() {
        String written = tson(BOUND, AsLong.class).objectWriter().toTson(new AsLong(42));

        assertTrue(written.contains("n: 42"), written);
    }
}
