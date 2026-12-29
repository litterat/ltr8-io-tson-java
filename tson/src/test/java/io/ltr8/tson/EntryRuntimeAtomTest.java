package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.bundled.BundledTson;
import io.ltr8.tson.schema.Entry;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.constructor.EnumTypeConstructor;
import org.junit.jupiter.api.Test;

import java.lang.invoke.MethodHandle;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A linked entry whose value is an atom a library constructs holds that atom ({@link Entry#runtime}), found by the
 * entry's name, and an importer holds the declaring schema's.
 */
class EntryRuntimeAtomTest {

    private static final String PRICES = "https://example.test/prices.tn";

    private static final String PRICES_SCHEMA = """
            !!id:"https://example.test/prices.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              price => !numeric.float_type { format: BINARY32  max: 10 }
              item => { cost: price }
            }
            """;

    private static final String ORDERS_SCHEMA = """
            !!id:"https://example.test/orders.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://example.test/prices.tn"
            !schema {
              order => { total: price }
            }
            """;

    @Test
    void anAtomEntryReadsThroughItsRuntimeAtomAndRefusesAsADocumentRead() throws Throwable {
        Tson tson = BundledTson.of();
        TsonSchema prices = tson.resolve(PRICES_SCHEMA);

        RuntimeAtom<?, ?> atom = prices.entries().get("price").runtime().orElseThrow();
        MethodHandle read = atom.bindReaderTo(float.class);
        assertEquals(1.5f, (float) read.invokeExact((CharSequence) "1.5", 0, 3));

        AtomTypeException refused = assertThrows(AtomTypeException.class, () -> {
            float ignored = (float) read.invokeExact((CharSequence) "11", 0, 2);
        });
        Diagnostic reported = tson.validate("!!import:\"" + PRICES + "\"\n!item { cost: 11 }").getFirst();
        assertEquals(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, reported.code());
        assertEquals(reported.expected(), refused.expected());
        assertTrue(reported.message().contains(refused.getMessage()), reported.message() + " / "
                + refused.getMessage());
    }

    /** An enum of {@code true} and {@code false} is a boolean by its members, meta.tn's and a user's alike. */
    @Test
    void anEnumOfTrueAndFalseHoldsTheBooleanAtom() throws Throwable {
        TsonSchema flags = BundledTson.of().resolve("""
                !!id:"https://example.test/flags.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  flag => !enum [false true]
                  colour => !enum [red green]
                }
                """);

        RuntimeAtom<?, ?> kernel = flags.entries().get("boolean").runtime().orElseThrow();
        assertInstanceOf(EnumTypeConstructor.BooleanAtom.class, kernel);
        assertEquals(true, (boolean) kernel.bindReaderTo(boolean.class).invokeExact((CharSequence) "true", 0, 4));
        assertInstanceOf(EnumTypeConstructor.BooleanAtom.class, flags.entries().get("flag").runtime().orElseThrow());
        assertInstanceOf(EnumTypeConstructor.EnumAtom.class, flags.entries().get("colour").runtime().orElseThrow());
    }

    @Test
    void anEntryThatIsNoConstructedAtomHoldsNone() {
        TsonSchema prices = BundledTson.of().resolve(PRICES_SCHEMA);

        assertEquals(Optional.empty(), prices.entries().get("item").runtime());
    }

    @Test
    void anImportedEntryIsTheDeclaringSchemasWithItsAtom() {
        Tson tson = BundledTson.of();
        TsonSchema prices = tson.resolve(PRICES_SCHEMA);
        TsonSchema orders = tson.resolve(ORDERS_SCHEMA);

        Entry declared = prices.entries().get("price");
        Entry imported = orders.entries().get("price");
        assertEquals(Optional.of(prices.identity()), imported.origin());
        assertSame(declared.runtime().orElseThrow(), imported.runtime().orElseThrow());
        assertEquals(declared.position(), imported.position());
    }
}
