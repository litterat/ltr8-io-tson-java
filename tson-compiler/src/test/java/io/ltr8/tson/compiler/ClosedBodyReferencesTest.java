package io.ltr8.tson.compiler;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.NamespaceBody;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.suite.SuiteBindings;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The type slots a namespace type holds are walked as every other body's are ({@code TypeSlots}): an application at
 * its {@code value_type} closes in place, as a map type's does ([TSON-SCHEMA] §5.10).
 */
class ClosedBodyReferencesTest {

    private static final String ID = "https://example.test/closed-body-refs.tn";

    private static TsonSchema linked(String declarations, List<Diagnostic> problems) {
        String text = """
                !!id:"https://example.test/closed-body-refs.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  box => <T> { v: T }
                  %s
                }
                """.formatted(declarations);
        SchemaSource source = uri -> {
            if (SchemaReference.parse(uri).sameDocument(SchemaReference.parse(ID))) {
                return text;
            }
            throw new IllegalStateException("unexpected fetch: " + uri);
        };
        return TsonCompiledVocabularyRegistry.withStandardLibrary(SuiteBindings.context(), source)
                .resolveLinked(ID, problems::add);
    }

    /** The schema linked clean: no problem reported, and its entries in hand. */
    private static TsonSchema clean(String declarations) {
        List<Diagnostic> problems = new ArrayList<>();
        TsonSchema linked = linked(declarations, problems);
        assertEquals(List.of(), problems);
        assertNotNull(linked);
        return linked;
    }

    private static Top entry(TsonSchema linked, String name) {
        return linked.entries().get(name);
    }

    /** The schema compiled for reading, its source the one {@link #linked} resolves. */
    private static TsonCompiledSchema compiled(String declarations) {
        String text = """
                !!id:"https://example.test/closed-body-refs.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  box => <T> { v: T }
                  %s
                }
                """.formatted(declarations);
        SchemaSource source = uri -> {
            if (SchemaReference.parse(uri).sameDocument(SchemaReference.parse(ID))) {
                return text;
            }
            throw new IllegalStateException("unexpected fetch: " + uri);
        };
        return TsonCompiledSchemaRegistry.tree(
                TsonCompiledVocabularyRegistry.withStandardLibrary(SuiteBindings.context(), source)).get(ID);
    }

    /**
     * {@code value_type: box<text>} closes in place to the record {@code box<text>} closes to, as a map type's does
     * (§5.10), so a value of the namespace type reads against it. Unclosed, the value at {@code a} would be judged
     * against the parametric record {@code box}, which no position names bare.
     */
    @Test
    void aNamespaceTypesValueTypeClosesItsApplication() {
        TsonCompiledSchema compiled = compiled("""
                api => !meta.namespace { key_type: meta.identifier
                                         value_type: { of: !meta.apply { head: box  arguments: [text] } } }
                use => { f: api }""");

        NamespaceBody api = assertInstanceOf(NamespaceBody.class, compiled.schema().entries().get("api"));
        RecordBody closed = assertInstanceOf(RecordBody.class,
                assertInstanceOf(io.ltr8.tson.schema.meta.TypeInline.class, api.valueType()).of());
        assertEquals(TypeRef.of("text"), closed.fields().get("v").type());
        assertNotNull(compiled.get("use").read(TestDocuments.document("{ f: { a => { v: \"s\" } } }")));
    }

}
