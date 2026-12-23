package io.ltr8.tson;

import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A record field group (§5.11) -- {@code ( email: text | phone: text )}, a labelled "one of" --
 * enforces its own presence multiplicity at read time: a bare (REQUIRED) group admits exactly one
 * member, a {@code ?} (OPTIONAL) group at most one. The group's members flatten into ordinary
 * OPTIONAL fields during resolution, so this presence count is the one thing only the reader can
 * check; see {@code RecordAbstractReader.validateGroups}.
 */
class RecordGroupValidationTest {

    /** {@code contact} has a bare (REQUIRED) group: exactly one of email/phone must be present. */
    private static TsonTypeReader<?> contactReader() {
        String schema = """
                !!id:"https://example.test/group-1.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  contact => {
                    name: text
                    ( email: text | phone: text )
                  }
                }""";
        Tson tson = BundledTson.of();
        return tson.treeRegistry().compile(tson.resolve(schema)).get("contact");
    }

    @Test
    void exactlyOneMemberValidates() {
        contactReader().read(TestDocuments.document("{ name: \"Ada\"  email: \"ada@example.com\" }")); // no exception
    }

    /** A bare group requires exactly one option, and says so: not "at most one", which is a '?' group's rule. */
    @Test
    void twoPresentMembersAreRejected() {
        ReadException e = assertThrows(ReadException.class,
                () -> contactReader()
                        .read(TestDocuments.document("{ name: \"Ada\"  email: \"ada@example.com\"  phone: \"111\" }")));
        assertTrue(e.getMessage().contains("exactly one option of (email | phone) must be chosen"), e.getMessage());
        assertTrue(e.getMessage().contains("found 2"), e.getMessage());
    }

    @Test
    void zeroPresentMembersAreRejectedForARequiredGroup() {
        ReadException e = assertThrows(ReadException.class,
                () -> contactReader().read(TestDocuments.document("{ name: \"Ada\" }")));
        assertTrue(e.getMessage().contains("exactly one option of (email | phone) must be chosen"), e.getMessage());
        assertTrue(e.getMessage().contains("found none"), e.getMessage());
    }
}
