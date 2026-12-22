package io.ltr8.tson.schema.meta;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.schema.EntryFacts;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the {@link Top}/{@link Atom}/{@link Product}/{@link Sum} hierarchy actually replicates
 * the kernel's own composition chain (`atom => top & {}`, `product => top & { ... }`, `sum => top &
 * {}`, `alias => top & { target: meta.type_ref }`, Part 2 §4.1) as real Java subtyping.
 *
 * <p>There's no need to also assert e.g. {@code !(unit instanceof Product)} -- {@code Product}'s
 * own {@code permits} list doesn't name {@link VoidType} (a {@code final} record), so the compiler
 * already rejects that check as provably impossible at compile time, a stronger guarantee than a
 * runtime assertion would give.
 */
class TopKindHierarchyTest {

    @Test
    void atomFamilyVariantsAreAtomAndTop() {
        assertInstanceOf(Atom.class, new VoidType());
        assertInstanceOf(Top.class, new VoidType());

        EnumBody members = new EnumBody(List.of("true", "false"));
        assertInstanceOf(Atom.class, members);
        assertInstanceOf(Top.class, members);
    }

    @Test
    void productFamilyVariantsAreProductAndTop() {
        RecordBody record = RecordBody.of(RecordBody.fieldMap());
        ArrayBody array = ArrayBody.of(TypeRef.of("integer"));
        MapBody map = MapBody.of(TypeRef.of("text"), TypeRef.of("text"));
        TupleBody tuple = new TupleBody(List.of());

        for (Top body : List.of(record, array, map, tuple)) {
            assertInstanceOf(Product.class, body);
            assertInstanceOf(Top.class, body);
        }
    }

    @Test
    void sumFamilyVariantsAreSumAndTop() {
        ChoiceBody choice = new ChoiceBody(List.of(TypeRef.of("email"), TypeRef.of("phone")));
        assertInstanceOf(Sum.class, choice);
        assertInstanceOf(Top.class, choice);
    }

    /** A reference is an atom whose values are names (Part 2 §4.2), as an enum is: a set of names, not a sum. */
    @Test
    void aReferenceIsAnAtom() {
        RefBody reference = RefBody.of("uuid_type");
        assertInstanceOf(Atom.class, reference);
        assertInstanceOf(Type.class, reference);
    }

    /**
     * A reference's identity is its {@code of}: its index is derived over a closure, and one reference holds
     * different members in two schemas. A refinement's {@code of} is the source's or IS-A it, a question the
     * namespace answers ({@link RefBody#ofNarrowing}); a reference refines only a reference.
     */
    @Test
    void aReferenceIsItsOf() {
        RefBody linked = RefBody.of("uuid_type").linked(true, List.of("stock_id", "customer_id"), Map.of(),
                List.of("stock_id", "customer_id"));

        assertEquals(RefBody.of("uuid_type"), linked);
        assertEquals(List.of("customer_id", "stock_id"), linked.memberNames());
        assertTrue(linked.namesTypes());
        assertEquals(List.of(), linked.constraintsCheck(RefBody.of("uuid_type")));
        assertEquals(List.of(), linked.constraintsCheck(RefBody.of("text_type")));
        assertEquals(1, linked.constraintsCheck(new EnumBody(List.of("A"))).size());

        BiPredicate<String, String> isA = (sub, sup) -> sub.equals(sup)
                || sub.equals("uuid_v4_type") && sup.equals("uuid_type");
        assertEquals(List.of(), linked.ofNarrowing(RefBody.of("uuid_type"), isA));
        assertEquals(List.of(), linked.ofNarrowing(RefBody.of("uuid_v4_type"), isA));
        assertEquals(1, linked.ofNarrowing(RefBody.of("text_type"), isA).size());
        assertEquals(1, RefBody.of("uuid_v4_type").ofNarrowing(RefBody.of("uuid_type"), isA).size());
    }

    /**
     * A reference read in data is a name ([TSON-SCHEMA] §4.2): it finds the entry its name names in the closure the
     * reference was linked over, and an application, which names no entry there, finds nothing.
     */
    @Test
    void aReadReferenceFindsTheEntryItsNameNames() {
        Top boxed = new Alias(TypeRef.of("text"));
        TypeRef.Closure closure = RefBody.of("type").linked(true, List.of("boxed"), Map.of("boxed", boxed),
                List.of("boxed")).closure();

        assertEquals(Optional.of(boxed), closure.referentOf(TypeRef.of("boxed")));
        assertEquals(Optional.empty(), closure.referentOf(TypeRef.of("nowhere")));
        assertEquals(Optional.empty(), RefBody.of("type").closure().referentOf(TypeRef.of("boxed")));
    }

    @Test
    void aliasIsTopDirectlyNotThroughAnyBaseKind() {
        // alias => top & { target: meta.type_ref } -- composes with top directly, not through
        // atom/product/sum, so Alias implements Top but is sealed out of all three base kinds
        // (Alias isn't in Atom's/Product's/Sum's own permits lists).
        Alias alias = new Alias(TypeRef.of("token"));
        assertInstanceOf(Top.class, alias);
    }

    /** The three base kinds, and an application, which stands for a type only once its parametric record is applied. */
    @Test
    void theThreeBaseKindsAndAnApplicationAreTypes() {
        assertEquals(Set.of(Atom.class, Product.class, Sum.class, ApplyBody.class),
                Set.of(Type.class.getPermittedSubclasses()));
    }

    @Test
    void whatComposesWithTopDirectlyIsNoType() {
        assertEquals(Set.of(Type.class, Alias.class, Extern.class, ValueEntry.class, IncompleteEntry.class),
                Set.of(Top.class.getPermittedSubclasses()));
        assertFalse(Type.class.isAssignableFrom(Alias.class));
        assertFalse(Type.class.isAssignableFrom(Extern.class));
        assertFalse(Type.class.isAssignableFrom(ValueEntry.class));
        assertFalse(Type.class.isAssignableFrom(IncompleteEntry.class));
    }

    @Test
    void anExternNamesItsConstructor() {
        assertEquals("meta.extern", EntryFacts.constructorOf(new Extern(SchemaReference.parse("https://example.test/order-1.tn"), "order")));
    }

    @Test
    void anIncompleteEntryNamesItsConstructor() {
        IncompleteEntry nonempty = new IncompleteEntry("meta.array", List.of("element_type"), "written", Map.of(),
                List.of());
        assertEquals("meta.array", EntryFacts.constructorOf(nonempty));
    }

    @Test
    void anIncompleteEntryWithNothingAbsentIsABrokenInvariant() {
        assertThrows(IllegalStateException.class,
                () -> new IncompleteEntry("meta.array", List.of(), "written", Map.of(), List.of()));
    }

    @Test
    void aNamespaceTypeIsAProductLikeAMapType() {
        assertInstanceOf(Product.class, NamespaceBody.of(TypeRef.of("meta.identifier"), TypeRef.of("method"), false));
    }
}
