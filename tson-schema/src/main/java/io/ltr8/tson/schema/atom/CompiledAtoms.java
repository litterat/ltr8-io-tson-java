package io.ltr8.tson.schema.atom;

import io.ltr8.tson.schema.atom.constructor.EnumTypeConstructor;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.unicode.identifier.Normalization;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A resolved atom body to the {@link RuntimeAtom} a processor holds for it, in the vocabulary its schema reads in:
 * built by the vocabulary's constructor of the body's class on the first ask, and held for as long as this is.
 *
 * <p><b>It reads no stream</b>: the token is already in hand, which is what lets a phase running before compilation
 * -- {@code TsonSchemaLinker}, checking a field's {@code ~}/{@code =} value against the field's declared type -- ask
 * the question at all.
 *
 * <p><b>Held by the body object, never by its value.</b> A {@link RefBody}'s equality leaves out the index its atom
 * judges with, which linking computes over each schema's own closure, so two equal references are two atoms. A
 * holder's lifetime is therefore what bounds it: a linked schema holds one for its own bodies, a link one for the
 * bodies it checks.
 *
 * <p>A hit takes no lock: a race on a miss builds twice and keeps the first.
 */
public final class CompiledAtoms {

    private final AtomVocabulary vocabulary;
    private final Map<Key, RuntimeAtom<?, ?>> constructed = new ConcurrentHashMap<>();

    public CompiledAtoms(AtomVocabulary vocabulary) {
        this.vocabulary = vocabulary;
    }

    /** The vocabulary each atom is compiled in. */
    public AtomVocabulary vocabulary() {
        return vocabulary;
    }

    /**
     * The atom a position typed {@code body} reads through, an enum's matching its members in {@code enumForm}, its
     * name type's form ([TSON-SCHEMA] §5.5), which only linking sees: held for as long as this is, so a type written
     * in place has one atom however many readers read it. A named entry's
     * is {@code Entry.runtime}, which its link built through {@link #construct}.
     *
     * @return empty where the body is no atom, or no library holds a constructor of its class
     * @throws IllegalStateException where the constructor refuses the body as incoherent
     */
    public Optional<RuntimeAtom<?, ?>> atom(Top body, Normalization enumForm) {
        if (!(body instanceof Atom atom)) {
            return Optional.empty();
        }
        Key key = new Key(atom, body instanceof EnumBody ? enumForm : Normalization.NONE);
        RuntimeAtom<?, ?> cached = constructed.get(key);
        if (cached != null) {
            return Optional.of(cached);
        }
        Optional<RuntimeAtom<?, ?>> fresh = construct(vocabulary, atom, key.enumForm);
        if (fresh.isEmpty()) {
            return fresh;
        }
        RuntimeAtom<?, ?> raced = constructed.putIfAbsent(key, fresh.get());
        return Optional.of(raced != null ? raced : fresh.get());
    }

    /**
     * {@code atom}'s atom, built by {@code vocabulary}'s constructor of its class: an enum's matching its members in
     * {@code enumForm}, its name type's form, which only a link follows.
     *
     * @return empty where no library holds a constructor of the atom's class
     * @throws IllegalStateException where the constructor refuses the atom as incoherent
     */
    public static Optional<RuntimeAtom<?, ?>> construct(AtomVocabulary vocabulary, Atom atom,
                                                        Normalization enumForm) {
        return construct(vocabulary, atom, atom.getClass(), enumForm);
    }

    private static <B extends Atom> Optional<RuntimeAtom<?, ?>> construct(AtomVocabulary vocabulary, Atom atom,
                                                                          Class<B> type, Normalization enumForm) {
        return vocabulary.constructor(type).map(constructor -> switch (constructor) {
            case EnumTypeConstructor enumeration -> enumeration.construct((EnumBody) atom, enumForm);
            default -> constructor.construct(type.cast(atom));
        });
    }

    /** A body by identity, with an enum's form, which its atom depends on too. */
    private record Key(Atom body, Normalization enumForm) {

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && body == key.body && enumForm == key.enumForm;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(body) * 31 + enumForm.hashCode();
        }
    }
}
