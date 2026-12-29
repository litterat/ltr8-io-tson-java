package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomRead;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomWrite;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.Atom;
import java.lang.invoke.MethodHandle;

/** A caller's host type registered on one family's constructor, as each family's test checks it. */
final class CallerRegistration {

    private CallerRegistration() {
    }

    /** A test-side host type a caller registers, holding the text it was read from. */
    record Held(String text) {
    }

    /**
     * A {@link Held} registered on the family's constructor through {@link TsonInternet#builder()} is bound on the
     * built library's atom {@code name}, of {@code definition}, refusing {@code refused} as its natural read does;
     * {@link TsonInternet#LIBRARY}'s atom of that name binds no {@link Held}.
     */
    static <B extends Atom, A extends RuntimeAtom<B, ?>, C extends AtomTypeConstructor<B, A>> void registers(
            Class<C> constructor, AtomRead<? super A, Held> read, AtomWrite<? super A, Held> write, String name,
            B definition, String text, String refused) throws Throwable {
        TsonLibrary.Builder builder = TsonInternet.builder();
        builder.<B, A, C>constructor(constructor).reads(Held.class, read).writes(Held.class, write);
        TsonLibrary library = builder.build();
        RuntimeAtom<?, ?> named = library.atoms().constructors().instance(name);
        assertSame(definition, named.definition());
        assertSame(TsonInternet.LIBRARY.atoms().constructors().construct(definition).getClass(), named.getClass());
        assertTrue(named.readTypes().contains(Held.class), name);
        assertTrue(named.writeTypes().contains(Held.class), name);
        Held held = (Held) TextReads.bind(named, Held.class).invokeExact((CharSequence) text);
        assertEquals(new Held(text), held);
        StringBuilder sink = new StringBuilder("a=");
        named.bindWriterTo(Held.class).invokeExact(sink, held);
        assertEquals("a=" + text, sink.toString());
        MethodHandle heldRead = TextReads.bind(named, Held.class);
        AtomTypeException natural = assertThrows(AtomTypeException.class, () -> named.read(refused));
        AtomTypeException registered = assertThrows(AtomTypeException.class,
                () -> { Held unused = (Held) heldRead.invokeExact((CharSequence) refused); });
        assertSame(natural.getClass(), registered.getClass());
        assertEquals(natural.getMessage(), registered.getMessage());
        assertEquals(natural.expected(), registered.expected());

        RuntimeAtom<?, ?> constant = TsonInternet.LIBRARY.atoms().constructors().instance(name);
        assertSame(definition, constant.definition());
        assertFalse(constant.readTypes().contains(Held.class), name);
        assertFalse(constant.writeTypes().contains(Held.class), name);
        assertThrows(AtomBindException.class, () -> TextReads.bind(constant, Held.class));
        assertThrows(AtomBindException.class, () -> constant.bindWriterTo(Held.class));
    }
}
