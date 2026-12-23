package io.ltr8.tson;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.MissingBindingException;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.consumer.Operation;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.ValueEntry;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A consumer's own imported vocabulary, reached through the front door. {@code
 * ImportedVocabularyTest} pins the mechanism itself against a hand-built {@code
 * TsonCompiledVocabularyRegistry}; this pins that a caller gets it from {@link Tson#defaults()} without giving up
 * the reader, the writer or the per-mode registries that come with a {@link Tson}.
 *
 * <p>The configured bind context's name binder ({@link ProcessorConfig#withDataBindContext}) is the whole difference. It is
 * composed over {@link SchemaModelNameBinder#INSTANCE} rather than replacing it, so what it changes is which names resolve
 * and nothing else -- the standard library still compiles in object-binding mode, which is the thing the internal context is
 * fixed to protect.
 */
class ImportedVocabularyThroughTsonTest {

    private static final String META_HTTP = "https://example.test/meta-http.tn";
    private static final String API = "https://example.test/api.tn";

    /** The vocabulary schema: an operation record, and the namespace type whose values are operations. */
    private static final String META_HTTP_SCHEMA = """
            !!id:"https://example.test/meta-http.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !schema {
              operation => {
                path:     text
                method:   text
                request:  meta.type_ref
                response: meta.type_ref
              }
              operations => !meta.namespace { key_type: meta.identifier  value_type: operation }
              webhook => {
                path:     text
                delivers?: [meta.type_ref]?
              }
            }
            """;

    /** An ordinary API schema importing it -- two real types, and one entry that is a value, not a type. */
    private static final String API_SCHEMA = """
            !!id:"https://example.test/api.tn"
            !!import:"https://example.test/meta-http.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              search_request  => { q: text }
              search_response => { hits: [text] }
              api => !operations {
                search => { path: "/search"  method: "GET"  request: search_request  response: search_response }
              }
            }
            """;

    private static final Map<String, String> DOCUMENTS = Map.of(META_HTTP, META_HTTP_SCHEMA, API, API_SCHEMA);

    private static final SchemaSource SOURCE = uri -> {
        for (Map.Entry<String, String> document : DOCUMENTS.entrySet()) {
            if (SchemaReference.parse(uri).sameDocument(SchemaReference.parse(document.getKey()))) {
                return document.getValue();
            }
        }
        throw new IllegalStateException("unexpected fetch: " + uri);
    };

    /** The consumer's half: their own classes, found by package. */
    private static final DataNameBinder CONSUMER_NAMES =
            new DataNameBinder.DefaultDataNameBinder(Set.of("io.ltr8.tson.consumer"), Map.of());

    private static Tson tson() {
        return BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(SOURCE))
                .withDataBindContext(io.ltr8.bind.DataBindContext.builder().nameBinder(CONSUMER_NAMES).build()));
    }

    /** The point of the whole exercise: each resolved value of the namespace <em>is</em> the consumer's own class. */
    @Test
    void aConsumersImportedRecordBindsThroughTheDefaults() {
        TsonSchema linked = tson().resolve(API_SCHEMA);

        Namespace<?> api = assertInstanceOf(Namespace.class, ((ValueEntry) linked.entries().get("api")).value());
        Operation search = assertInstanceOf(Operation.class, api.get("search"));
        assertEquals("/search", search.path());
        assertEquals("GET", search.method());
        assertEquals(TypeRef.of("search_request"), search.request());
    }

    /**
     * Without the binder the same schema loads with the value held as a tree, and is refused where a consumer
     * obtains it to bind -- the schema, the source and every other option identical. Pins that the option is what
     * carries the case, not something else in the wiring.
     *
     * <p>And it fails as a <b>misconfiguration</b>, not a library gap: the consumer never registered a class
     * for their own record, which is a line of wiring rather than something this library cannot do.
     */
    @Test
    void withoutTheBinderTheSameSchemaHasNoBoundClass() {
        Tson unextended = BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(SOURCE)));

        unextended.resolve(API_SCHEMA); // held as a tree: the schema loads and validates without the class
        MissingBindingException thrown = assertThrows(MissingBindingException.class,
                () -> unextended.bindRegistry().get("https://example.test/api.tn"));

        assertTrue(thrown.getMessage().contains("binds no class for it"), thrown.getMessage());
        assertTrue(thrown.getMessage().contains("bind 'operations'"), "it names the way to fix it: "
                + thrown.getMessage());
    }

    /**
     * The extension adds names and takes none away: the kernel's own vocabulary still resolves, so the
     * bundled standard library loads and the schema's ordinary types read as they always did. A consumer
     * binder that answered first -- or a context built from scratch -- is what this composition rules out.
     */
    @Test
    void theKernelsOwnVocabularyIsUntouchedAndOrdinaryTypesStillRead() {
        Tson tson = tson();
        tson.resolve(API_SCHEMA);

        TsonValue value = tson.treeReader().withSchema(API).readAs("{ q: \"tson\" }", "search_request");

        assertEquals("tson", value.get("q").asString().orElseThrow());
        assertEquals(List.of(), tson.validate("""
                !!import:"https://example.test/api.tn"
                !search_response { hits: ["a" "b"] }
                """));
    }

    /**
     * A name neither binder knows fails with the consumer's own account of where it looked -- the packages
     * they configured, which is where a name the kernel does not declare was expected to be.
     */
    @Test
    void anUnknownNameReportsTheConsumersOwnSearchPath() {
        DataBindException thrown = assertThrows(DataBindException.class,
                () -> SchemaModelNameBinder.extendedWith(CONSUMER_NAMES, BundledLibraries.LIBRARIES)
                .resolve("no_such_constructor"));

        assertTrue(thrown.getMessage().contains("io.ltr8.tson.consumer.NoSuchConstructor"), thrown.getMessage());
    }

    /** The composed binder is a {@link DataNameBinder}, so a caller assembling a context themselves gets the same names. */
    @Test
    void theComposedBinderResolvesBothVocabularies() throws DataBindException {
        DataNameBinder binder = SchemaModelNameBinder.extendedWith(CONSUMER_NAMES, BundledLibraries.LIBRARIES);

        assertEquals(Operation.class, binder.resolve("operation"));
        assertEquals(io.ltr8.tson.schema.meta.RecordBody.class, binder.resolve("meta.record"));

        DataBindContext context = BundledLibraries.contextExtendedWith(CONSUMER_NAMES);
        assertEquals(Operation.class, context.getDescriptor("operation").typeClass());
    }
}
