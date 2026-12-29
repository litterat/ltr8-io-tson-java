package io.ltr8.tson;
import io.ltr8.tson.base.ProcessorConfig;

import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.bundled.BundledTson;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * <b>Constructor level is inherited, not declared.</b> What makes an entry a constructor is that it IS-A {@code top}
 * ([TSON-SCHEMA] §4.1), and composition propagates the supertype chain, so an entry composing with a constructor is
 * one too, by construction: nothing can derive from a constructor and fail to be one.
 *
 * <p>Any schema may declare one ([TSON-SCHEMA] §4.2): the base kinds are the kernel's, and every closure
 * reaching meta.tn holds them. A schema importing the one that declares a constructor applies it, and so does the
 * document declaring it, in wait order ([TSON-SCHEMA] §3.4.1): the instance waits on the constructor being ready.
 */
class ConstructorLevelDisciplineTest {

    private static final String ID = "https://example.test/m.tn";

    private static List<Diagnostic> problems(String firstImport, String secondImport, String declarations) {
        String source = """
                !!id:"https://example.test/m.tn"
                !!import:"%s"
                !!import:"%s"
                !schema {
                %s }
                """.formatted(firstImport, secondImport, declarations);
        return BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.of(SchemaSource.ofMap(Map.of(ID, source)))))
                .validateSchema(source);
    }

    private static final String KERNEL = "https://tson.io/2027/41/m/meta.tn";
    private static final String META = "https://tson.io/2027/41/m/meta.tn";
    private static final String LIBRARIES = "https://tson.io/2027/41/io/ltr8/test/libraries.tn";

    /** In any schema, deriving from a constructor is ordinary — and the result is one. */
    @Test
    void aSchemaMayDeriveFromAConstructor() {
        assertEquals(List.of(), problems(KERNEL, KERNEL, """
                  c        => meta.product & { id: meta.identifier }
                  composed => c & { extra: meta.identifier }
                """));
    }

    /** The derived entry IS-A {@code top}, so it is constructor level and applicable. */
    @Test
    void theDerivedEntryIsItselfConstructorLevel() {
        String source = """
                !!id:"https://example.test/m.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  c        => meta.product & { id: meta.identifier }
                  composed => c & { extra: meta.identifier }
                }
                """;
        var entries = BundledTson.of().resolve(source).asSchemaValue();

        assertTrue(TypeChain.supertypesOf(entries.get("c")).contains("meta.top"), "the base-kind composition");
        assertTrue(TypeChain.supertypesOf(entries.get("composed")).contains("meta.top"),
                "and everything deriving from it");
    }

    /**
     * A base kind counts only as the kernel's own entry ([TSON-SCHEMA] §5.5): a schema's own {@code product} beside
     * the kernel's {@code atom} leaves the chain reaching one.
     */
    @Test
    void aSchemasOwnProductIsNoBaseKind() {
        assertEquals(List.of(), problems(META, LIBRARIES, """
                  product => { size: int32 }
                  mine    => meta.atom & product & { extra: text }
                """));
    }

    /** Two base kinds are a diamond over {@code meta.type}'s {@code chain} ([TSON-SCHEMA] §5.5, §5.8). */
    @Test
    void twoBaseKindsAreRefusedAsADiamond() {
        List<Diagnostic> problems = problems(META, LIBRARIES, "  both => meta.atom & meta.product & { extra: text }");

        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.getFirst().message().contains("chain"), problems.toString());
    }

    /** An ordinary schema composes a base kind: the kernel's {@code product} is in its namespace. */
    @Test
    void anOrdinarySchemaDeclaresAConstructor() {
        assertEquals(List.of(), problems(META, LIBRARIES, "  mine => meta.product & { id: meta.identifier }"));
    }

    /** A constructor an ordinary library declares is applied by a schema importing it. */
    @Test
    void anImporterAppliesALibrarysConstructor() {
        String libraryId = "https://example.test/lib.tn";
        String library = """
                !!id:"https://example.test/lib.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  steps => !meta.namespace { key_type: meta.identifier  value_type: text }
                }
                """;
        String importer = """
                !!id:"https://example.test/app.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://example.test/lib.tn"
                !schema {
                  plan => !steps { first => "a"  second => "b" }
                }
                """;
        Tson tson = BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.of(SchemaSource.ofMap(Map.of(libraryId, library)))));

        assertEquals(List.of(), tson.validateSchema(library));
        assertEquals(List.of(), tson.validateSchema(importer));
    }

    /**
     * The document declaring a constructor applies it: the instance waits on the constructor being ready, whichever is
     * written first.
     */
    @Test
    void theDeclaringDocumentAppliesItsOwnConstructorInEitherOrder() {
        assertEquals(List.of(), problems(META, LIBRARIES, """
                  my_array => !meta.array ^ { ordered: false }
                  tags     => !my_array { element_type: text }
                """));
        assertEquals(List.of(), problems(META, LIBRARIES, """
                  tags     => !my_array { element_type: text }
                  my_array => !meta.array ^ { ordered: false }
                """));
    }

    /**
     * A constructor composing a base kind directly makes a new form, which a processor backs with readers and writers
     * of its own. Declaring one is sound; this library backs no form beyond the bundled ones, so an instance of one is
     * a capability gap, {@code NOT_IMPLEMENTED} at the instance, and never a verdict on the schema.
     */
    @Test
    void anInstanceOfANewFormIsAGap() {
        for (String kind : List.of("meta.atom", "meta.product", "meta.sum")) {
            List<Diagnostic> problems = problems(META, LIBRARIES, """
                      c => %s & { extra: text }
                      x => !c { extra: "hello" }
                    """.formatted(kind));

            assertEquals(List.of(Diagnostic.Code.NOT_IMPLEMENTED), problems.stream().map(Diagnostic::code).toList(),
                    kind);
            assertEquals(Optional.of("/x"), problems.getFirst().schemaPointer(), kind);
        }
    }

    /** An ordinary type over an ordinary type is untouched — the overwhelmingly common case. */
    @Test
    void anOrdinaryDerivationIsUnaffected() {
        assertEquals(List.of(), problems(META, LIBRARIES, """
                  base    => { id: text }
                  derived => base & { extra: text }
                """));
    }
}
