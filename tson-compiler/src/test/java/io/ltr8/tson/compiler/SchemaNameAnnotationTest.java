package io.ltr8.tson.compiler;

import io.ltr8.annotation.AnnotatedMap;
import io.ltr8.annotation.Annotations;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonResolvedSchema;
import io.ltr8.tson.schema.EntryFacts;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.Top;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Documentation on a schema declaration, which is where the bundled schemas actually put it: every one of
 * their {@code @doc} annotations precedes the declared name, so §6 binds it to the <em>name</em> and forbids
 * hoisting it onto the definition. A resolved schema is a <code>{meta.type_name =&gt; top}</code>, so the
 * name is that map's key -- and {@link AnnotatedMap} is what keeps a key's annotations reachable while the
 * map still presents its plain {@code String} keys.
 *
 * <p>The two sets stay separate, as §6 requires: an annotation written after {@code =>} lands on the entry's
 * own {@link Top}, one written before the name lands here.
 */
class SchemaNameAnnotationTest {

    private static Namespace<Top> entriesOf(String id) {
        return linked(id).entries();
    }

    private static EntryFacts factsOf(String id, String name) {
        return linked(id).factsOf(name);
    }

    private static TsonResolvedSchema linked(String id) {
        return linkedSchema(id).schema();
    }

    private static io.ltr8.tson.schema.TsonLinkedSchema linkedSchema(String id) {
        TsonCompiledVocabularyRegistry core = TsonCompiledVocabularyRegistry.withStandardLibrary(
                SchemaModelNameBinder.defaultContext(), uri -> {
                    throw new IllegalStateException("unexpected fetch: " + uri);
                });
        return core.resolveLinked(id);
    }

    /** Bound through the type §6 says the name refers to -- {@code doc => @meta.annotation text}, a String. */
    @Test
    void aDeclarationsDocArrivesAsAString() {
        Namespace<Top> core = entriesOf(TsonBundledSchemas.CORE_ID);

        assertEquals("A note for a schema's maintainers, which a documentation tool leaves out.",
                core.getAnnotations("comment").value("doc", String.class).orElseThrow());
    }

    /** The plain-key interface is untouched, which is the whole point of the facade. */
    @Test
    void theMapStillBehavesAsAPlainStringKeyedMap() {
        Namespace<Top> core = entriesOf(TsonBundledSchemas.CORE_ID);

        assertTrue(core.containsKey("boolean"));
        assertEquals(core.get("boolean"), core.entrySet().stream()
                .filter(e -> e.getKey().equals("boolean")).findFirst().orElseThrow().getValue());
    }

    /**
     * Every entry core.tn declares is documented, its aliases of the kernel's entries aside, and the annotations
     * survive resolution *and* linking --
     * the linker rebuilds its entry map several times over, so this is the pass that would silently lose
     * them.
     */
    @Test
    void everyCoreDeclarationKeepsItsDocumentationThroughLinking() {
        io.ltr8.tson.schema.TsonLinkedSchema linked = linkedSchema(TsonBundledSchemas.CORE_ID);
        Namespace<Top> core = linked.schema().entries();
        String own = io.ltr8.tson.base.CanonicalIdentity.canonicalize(TsonBundledSchemas.CORE_ID);

        List<String> declared = core.keySet().stream().filter(k -> linked.originOf(k).equals(own))
                .filter(k -> !(core.get(k) instanceof io.ltr8.tson.schema.meta.Alias)).toList();
        long documented = declared.stream().filter(k -> core.getAnnotations(k).has("doc")).count();
        assertEquals(declared.size(), documented, "core.tn documents every declaration it makes");
    }

    /** An imported name keeps the documentation its own schema resolved, not the importer's. */
    @Test
    void animportedNameKeepsItsOwnDocumentation() {
        Namespace<Top> core = entriesOf(TsonBundledSchemas.CORE_ID);
        Namespace<Top> kernel = entriesOf(TsonBundledSchemas.META_ID);

        // meta.schema is the kernel's own declaration, reached by core.tn through its !!import.
        assertEquals(kernel.getAnnotations("meta.schema").value("doc", String.class),
                core.getAnnotations("meta.schema").value("doc", String.class));
        assertTrue(core.getAnnotations("meta.schema").has("doc"));
    }

    /**
     * §6's split, held: {@code application => @meta.annotation meta.type_ref} writes its marker after {@code =>}, so
     * it is the definition's, while the {@code @doc} above the name is the name's. Neither is hoisted onto the
     * other.
     */
    @Test
    void nameAndDefinitionAnnotationsStaySeparate() {
        Namespace<Top> kernel = entriesOf(TsonBundledSchemas.META_ID);

        Annotations onValue = factsOf(TsonBundledSchemas.META_ID, "meta.application").annotations();
        assertTrue(onValue.has("meta.annotation"), "the definition's own marker");
        assertTrue(kernel.getAnnotations("meta.application").has("doc"), "the name's own documentation");
        assertTrue(onValue.value("doc", String.class).isEmpty(), "not hoisted onto the definition");
    }
}
