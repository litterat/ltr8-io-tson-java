package io.ltr8.tson;
import io.ltr8.tson.base.ProcessorConfig;

import io.ltr8.bind.DataBindContext;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.compiler.TsonCompiledVocabulary;
import io.ltr8.tson.compiler.TsonCompiledSchema;
import io.ltr8.tson.compiler.TsonObjectReader;
import io.ltr8.tson.schema.Entry;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;
import java.math.BigInteger;
import java.util.Map;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The same real scenario {@code TinySchemaImportsCoreTn1Test} proves by hand-assembling
 * {@code TsonSchemaRegistry}/{@code TsonCompiledVocabularyRegistry} directly -- a small, user-defined schema
 * importing the tests' document -- but through this class's own public front door instead, confirming the builder
 * genuinely replaces that wiring.
 */
class TsonTest {

    private static final String TINY_DOCUMENT = """
            !!id:"https://example.test/tson-test.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              my_int => int32
              my_percentage => !integer ^ { min: 1  max: 100 }
            }
            """;

    /**
     * An imported type library contributes its namespace ([TSON-SCHEMA] §2.2.3): uuid.tn's {@code uuid},
     * through the tests' document, resolves.
     */
    @Test
    void anImportedTypeLibrarysNamesResolve() {
        TsonSchema linked = BundledTson.of().resolve("""
                !!id:"https://example.test/oops.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  my_thing => uuid
                }
                """);
        assertTrue(linked.entries().containsKey("uuid"));
    }

    @Test
    void resolvesAndCompilesATinySchemaThatImportsCoreTn1() {
        Tson tson = BundledTson.of();

        TsonSchema linked = tson.resolve(TINY_DOCUMENT);
        // Merged view: the two local declarations, plus the tests' document's whole closure, the kernel's
        // entries among it -- TsonSchemaLinker.link copies an import's own entries in, unlike the raw resolved
        // TsonResolvedSchema resolve()'s own resolution step produces internally, which stays local-only.
        String own = io.ltr8.tson.base.SchemaReference.parse(linked.id()).identity();
        assertEquals(2, linked.entries().keySet().stream().filter(n -> linked.originOf(n).equals(own))
                .count());
        assertTrue(linked.entries().containsKey("meta.record_field"));
        assertTrue(linked.entries().containsKey("my_int"));
        assertTrue(linked.entries().containsKey("my_percentage"));

        TsonCompiledSchema compiled = tson.treeRegistry().compile(linked);

        // int32's atom has the natural type Integer, and the tree leaf holds the atom's natural value.
        TsonValue myInt = (TsonValue) compiled.get("my_int").read(TestDocuments.document("42"));
        assertEquals(Optional.of(42), myInt.as(Integer.class)); // as(Class) asserts the host type; asInt() would take either

        // my_percentage sets no size, and its range 0 to 100 is one a byte holds, so its atom's natural type is Byte.
        TsonValue myPercentage = (TsonValue) compiled.get("my_percentage").read(TestDocuments.document("50"));
        assertEquals(Optional.of((byte) 50), myPercentage.as(Byte.class));
        assertEquals(BigInteger.valueOf(50), myPercentage.asBigInteger().orElseThrow());
    }

    /**
     * Every resolved definition carries where it was declared. {@code PositionalReadErrorsTest} proves the
     * pieces connect by handing {@code DefinitionResolver} a position itself; this is the production path,
     * where {@code Tson.resolve} passes {@code TsonSchemaParser.declarationPositions()} through. Without
     * that hop {@code Top.position()} is empty for every entry, and so is the {@code
     * schemaPosition} on every read diagnostic derived from it.
     */
    @Test
    void resolvingKeepsEachDeclarationsOwnSourcePosition() {
        TsonSchema linked = BundledTson.of().resolve(TINY_DOCUMENT);

        // Declared on lines 5 and 6 of TINY_DOCUMENT (1-based, counting the three header lines and `{`).
        assertEquals(5, linked.entry("my_int").flatMap(Entry::position).orElseThrow().line());
        assertEquals(6, linked.entry("my_percentage").flatMap(Entry::position).orElseThrow().line());
    }

    /** An imported entry keeps its *own* schema's position, not one relative to the importer. */
    @Test
    void anImportedEntryKeepsThePositionItsOwnSchemaGaveIt() {
        TsonSchema linked = BundledTson.of().resolve(TINY_DOCUMENT);

        // int32 comes from numeric.tn, which declares it far below this three-line document could reach.
        int int32Line = linked.entry("int32").flatMap(Entry::position).orElseThrow().line();
        assertTrue(int32Line > 10, "expected numeric.tn's own line for int32, got " + int32Line);
    }

    @Test
    void resolveThenCompileThroughTheTreeRegistry() {
        Tson tson = BundledTson.of();

        TsonCompiledSchema compiled = tson.treeRegistry().compile(tson.resolve(TINY_DOCUMENT));

        TsonValue myInt = (TsonValue) compiled.get("my_int").read(TestDocuments.document("7"));
        assertEquals(7, myInt.asInt().orElseThrow());
    }

    @Test
    void theStandardLibraryItselfIsReachableThroughTheLoader() {
        Tson tson = BundledTson.of();

        TsonCompiledVocabulary meta = tson.loader().loadVocabulary(TsonBundledSchemas.META_ID);

        assertTrue(meta.schema().entries().containsKey("unicode.text_type"));
    }

    /**
     * The configured context is the one schemas and data bind through, with the kernel's vocabulary composed under
     * its binder and asked first: the consumer's names bind, and a consumer naming a kernel type rebinds nothing.
     */
    @Test
    void theConfiguredContextBindsAndTheKernelsNamesAreFixed() throws Exception {
        DataBindContext context = DataBindContext.builder()
                .nameBinder(io.ltr8.bind.DataNameBinder.ofMap(Map.of("point", Point.class, "meta.record", Point.class)))
                .build();
        Tson tson = BundledTson.of(ProcessorConfig.defaults().withDataBindContext(context));

        assertEquals(Point.class, tson.dataBindContext().nameBinder().resolve("point"));
        assertEquals(io.ltr8.tson.schema.meta.RecordBody.class,
                tson.dataBindContext().nameBinder().resolve("meta.record"),
                "the kernel's name binds to the schema model whatever the consumer's binder says");
        assertTrue(tson.loader().loadVocabulary(TsonBundledSchemas.META_ID).schema().entries()
                        .containsKey("unicode.text_type"),
                "and the standard library resolves through the same context");
    }

    /**
     * Only a name the kernel declares is fixed. {@code token} and {@code value_entry} mangle to classes of
     * the schema model ({@code Token}, {@code ValueEntry}) and are entries of no bundled schema, so a consumer's schema
     * declaring them binds them through the consumer's binder like any other name it declares.
     */
    @Test
    void aNameNoLibrarySchemaDeclaresBindsThroughTheConsumer() throws Exception {
        String schema = """
                !!id:"https://example.test/tokens.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  token => { text: text }
                  value_entry => { label: text }
                }
                """;
        DataBindContext context = DataBindContext.builder()
                .nameBinder(io.ltr8.bind.DataNameBinder.ofMap(Map.of(
                        "token", Token.class, "value_entry", ValueEntry.class, "meta.record", Point.class)))
                .build();
        Tson tson = BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(io.ltr8.tson.base.source.SchemaAccess.of(uri -> schema))
                .withDataBindContext(context));
        io.ltr8.bind.DataNameBinder binder = tson.dataBindContext().nameBinder();

        assertEquals(Token.class, binder.resolve("token"));
        assertEquals(ValueEntry.class, binder.resolve("value_entry"));
        assertEquals(io.ltr8.tson.schema.meta.RecordBody.class, binder.resolve("meta.record"),
                "a name the kernel declares still binds to the schema model");

        assertEquals(new Token("a"), tson.objectReader().read("""
                !!import:"https://example.test/tokens.tn"
                !token { text: "a" }""", Token.class));
        assertEquals(new ValueEntry("b"), tson.objectReader().read("""
                !!import:"https://example.test/tokens.tn"
                !value_entry { label: "b" }""", ValueEntry.class));
    }

    @Test
    void objectReaderIsUsableWithTheDefaultDataBindContext() throws Exception {
        Tson tson = BundledTson.of();
        assertNotNull(tson.dataBindContext());

        TsonObjectReader reader = tson.objectReader();

        Point point = reader.read("{ x: 1 y: 2 }", Point.class);
        assertEquals(new Point(1, 2), point);
    }

    /**
     * Public, not local or package-private: {@code ltr8-bind}'s reflective binding finds only <em>public</em>
     * constructors, as {@code tson-cli}'s {@code CliDiagnostic} also notes.
     */
    public record Point(int x, int y) {
    }

    /** A consumer's {@code token}, named as a class of the schema model is. */
    public record Token(String text) {
    }

    /** A consumer's {@code value_entry}, named as a class of the schema model is. */
    public record ValueEntry(String label) {
    }
}
