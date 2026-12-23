package io.ltr8.tson;

import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A <b>closed application at a composition operand</b> -- {@code dog => pet_of<text> & { pet_type?: = "dog" … }},
 * where the argument is a closed type rather than the declaring declaration's own parameter (§5.10).
 *
 * <p><b>The member is the author's own declaration, and the operand is absorbed by value.</b> §5.8 absorbs
 * the operand's fields, the member pins the selector where it is declared, and what outlives the substitution is
 * that {@code dog} IS-A what {@code pet_of}'s written parents reach: {@code pet}, the abstract record the family is
 * declared with. No application is IS-A its head, so no edge runs to {@code pet_of}.
 *
 * <p>That is what puts {@code dog} in {@code pet.subtypes} and makes a {@code pet} position dispatch -- by the
 * discriminators where the base states them, by a tag where it states none.
 *
 * <p>The sibling shape, where the argument is the declaration's own parameter ({@code ok => <T> result<T> &
 * { … }}), is {@code ParametricSubtypeFamilyTest}'s: that operand stays open, the declaration is held, and each
 * instantiation derives its own edge as it closes.
 */
class ClosedOperandFamilyTest {

    private static final String SEALED = """
              pet    => abstract { pet_type: text =? }
              pet_of => <T> pet & { name: T }
              dog    => pet_of<text> & { pet_type?: = "dog"  breed: text }
              cat    => pet_of<text> & { pet_type?: = "cat"  indoor: boolean }
              holder => { p: pet }
            """;

    private static final String ABSTRACT = """
              pet    => abstract { }
              pet_of => <T> pet & { name: T }
              dog    => pet_of<text> & { breed: text }
              cat    => pet_of<text> & { indoor: boolean }
              holder => { p: pet }
            """;

    private static String schema(String id, String body) {
        return """
                !!id:"https://example.test/%s.tn"
                !!import:"%s"
                !!import:"%s"
                !schema {
                %s}
                """.formatted(id, TsonBundledSchemas.META_ID, BundledLibraries.TEST_ID, body);
    }

    private static TsonValue read(String id, String body, String document) {
        Tson tson = BundledTson.of();
        tson.resolve(schema(id, body));
        return tson.treeReader().withSchema("https://example.test/" + id + ".tn").readAs(document, "holder");
    }

    @Test
    void theMemberIsIndexedUnderTheFamilyBaseItComposes() {
        TsonSchema linked = BundledTson.of().resolve(schema("cof1", SEALED));

        assertEquals(java.util.List.of("cat", "dog"), TypeChain.subtypesOf(linked.entries().get("pet")),
                "the base's members are the declarations that compose it");
        assertTrue(TypeChain.supertypesOf(linked.entries().get("dog")).contains("pet"),
                () -> "dog IS-A pet: " + TypeChain.supertypesOf(linked.entries().get("dog")));
    }

    /** SEALED dispatches on the discriminator, so the member needs no tag. */
    @Test
    void aSealedBaseDispatchesOnThePinnedDiscriminator() {
        TsonValue value = read("cof3", SEALED, "{ p: { pet_type: \"dog\"  name: \"Rex\"  breed: \"corgi\" } }");

        assertEquals("corgi", value.at("/p/breed").asString().orElseThrow());
    }

    /** ABSTRACT dispatches on a tag, and the tag is the author's own member name. */
    @Test
    void anAbstractBaseDispatchesOnTheMembersOwnName() {
        TsonValue value = read("cof4", ABSTRACT,
                "{ p: !dog { name: \"Rex\"  breed: \"corgi\" } }");

        assertEquals("corgi", value.at("/p/breed").asString().orElseThrow());
    }
}
