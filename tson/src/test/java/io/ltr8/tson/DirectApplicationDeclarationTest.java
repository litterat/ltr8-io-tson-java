package io.ltr8.tson;

import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * <b>A declaration whose body is a fully-bound application is the record it closes to</b> (§8.2): {@code bx =>
 * box<text>} resolves to {@code bx => !record { … }} under the author's name, its key recording the application
 * ({@code @meta.application}).
 *
 * <p>So the author's name is the entry a document's {@code typeRef} reports, the entry {@code subtypes} indexes and
 * the name a diagnostic renders. §8.2 makes a declared entry's identity its name, and a declaration that denotes a
 * type obeys it as one that constructs a type does ({@code text_list => [text]}).
 *
 * <p><b>One declaration, one entry.</b> A use site writing the same application closes in place and is never looked
 * up to the declaration (§5.10), and two declarations of one application are two entries.
 */
class DirectApplicationDeclarationTest {

    private static String schema(String id, String declarations) {
        return """
                !!id:"https://example.test/%s.tn"
                !!import:"%s"
                !!import:"%s"
                !schema {
                %s}
                """.formatted(id, TsonBundledSchemas.META_ID, BundledLibraries.TEST_ID, declarations);
    }

    private static TsonSchema resolve(String id, String declarations) {
        return BundledTson.of().resolve(schema(id, declarations));
    }

    private static List<String> named(TsonSchema linked, String prefix) {
        return linked.entries().keySet().stream().filter(n -> n.startsWith(prefix)).toList();
    }

    // ── The declaration is the entry ─────────────────────────────────────

    @Test
    void aDeclaredApplicationIsTheRecordItClosesTo() {
        TsonSchema linked = resolve("dad1", """
                  box => <V> { item: V }
                  bx  => box<text>
                """);

        Top bx = linked.entries().get("bx");
        RecordBody body = assertInstanceOf(RecordBody.class, bx,
                "the declaration is the instantiation, its body the closed record, not a hop to one");
        assertEquals(List.of("item"), body.fields().keySet().stream().toList());
    }

    /** §8.2 keys an instantiation's identity on the application, which its facts record as written. */
    @Test
    void theDeclarationRecordsTheApplication() {
        var application = resolve("dad2", """
                  box => <V> { item: V }
                  bx  => box<text>
                """).applicationOf("bx");

        assertEquals("box", application.orElseThrow().head().name());
        assertEquals(1, application.orElseThrow().arguments().size(),
                () -> "the canonical application, arguments included: " + application);
    }

    /**
     * A use site writing the same application is never looked up to the declaration (§5.10): it closes in place to a
     * record of the same shape, with no name, and adds no entry.
     */
    @Test
    void aUseSiteWritingTheSameApplicationClosesInPlace() {
        TsonSchema linked = resolve("dad4", """
                  box    => <V> { item: V }
                  bx     => box<text>
                  holder => { f: box<text> }
                """);

        assertEquals(List.of(), named(linked, "box_"),
                () -> "one entry for one declaration: " + linked.entries().keySet());
        RecordBody holder = (RecordBody) linked.entries().get("holder");
        io.ltr8.tson.schema.meta.TypeInline f = assertInstanceOf(io.ltr8.tson.schema.meta.TypeInline.class,
                holder.fields().get("f").type(), "the field holds the record in place, not the name 'bx'");
        assertEquals(linked.entries().get("bx"), f.of(), "one shape");
    }

    /**
     * <b>Two declarations of one application are two entries</b>, exactly as {@code a => { v: text }} and
     * {@code b => { v: text }} are two entries with one structure. Neither is
     * privileged: §8.2 gives each its name as its identity, and a rule that cares about the duplication --
     * §5.2's pin distinctness over a family's members -- catches it downstream on its own terms. Neither is IS-A
     * the parametric record (§5.10).
     */
    @Test
    void twoDeclarationsOfOneApplicationAreTwoEntries() {
        TsonSchema linked = resolve("dad5", """
                  box => <V> { item: V }
                  bx  => box<text>
                  by  => box<text>
                """);

        assertInstanceOf(RecordBody.class, linked.entries().get("bx"));
        assertInstanceOf(RecordBody.class, linked.entries().get("by"));
        assertEquals("box", linked.applicationOf("bx").orElseThrow().head().name());
        assertEquals("box", linked.applicationOf("by").orElseThrow().head().name());
        assertEquals(java.util.List.of(), TypeChain.subtypesOf(linked.entries().get("box")),
                "a parametric record is in no index");
    }

    // ── What it buys a family: the member is named by its declaration ───

    private static final String FAMILY = """
              dog_type => { breed: text }
              cat_type => { indoor: boolean }
              pet      => abstract { }
              pet_of   => <V> pet & { value: V }
              dogs     => pet_of<dog_type>
              cats     => pet_of<cat_type>
              holder   => { p: pet }
            """;

    /**
     * The base -- the record the parametric record composes -- indexes the names the author wrote, so a refusal can list
     * names an author can write.
     */
    @Test
    void theFamilyBaseIndexesTheDeclaredMemberNames() {
        TsonSchema linked = resolve("dad6", FAMILY);

        assertEquals(List.of("cats", "dogs"), TypeChain.subtypesOf(linked.entries().get("pet")),
                "the members are the declarations");
    }

    /** And the tag a document writes is that name. */
    @Test
    void anAbstractBaseDispatchesOnTheDeclaredName() {
        Tson tson = BundledTson.of();
        tson.resolve(schema("dad7", FAMILY));

        TsonValue value = tson.treeReader().withSchema("https://example.test/dad7.tn")
                .readAs("{ p: !dogs { value: { breed: lab } } }", "holder");

        assertEquals("lab", value.at("/p/value/breed").asString().orElseThrow());
    }
}
