package io.ltr8.tson.encoding.atom;

import io.ltr8.tson.schema.Entry;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.Top;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import io.ltr8.unicode.identifier.Normalization;

import java.util.Optional;

/**
 * The atom a position reads through, and its read bound to the class a position binds, as {@code
 * (CharSequence,int,int)Object}, for both encodings' bind modes.
 */
public final class AtomReads {

    private static final MethodType READ = MethodType.methodType(Object.class, CharSequence.class, int.class,
            int.class);

    private AtomReads() {
    }

    /**
     * The atom a position typed {@code definition} reads through: the entry {@code name}'s own ({@link Entry#runtime})
     * where it is the atom of this very definition, and otherwise the one the schema holds for the body -- a type
     * written in place, or an entry of a schema assembled by hand, which no link built an atom for.
     *
     * @return empty where no constructor of the vocabulary builds the definition
     * @throws IllegalStateException where its constructor refuses it as incoherent
     */
    public static Optional<RuntimeAtom<?, ?>> atomOf(String name, Top definition, TsonSchema linked) {
        Optional<RuntimeAtom<?, ?>> held = name == null ? Optional.empty() : linked.entry(name)
                .flatMap(Entry::runtime).filter(atom -> atom.definition() == definition);
        return held.isPresent() ? held
                : linked.compiledAtoms().atom(definition, name == null ? Normalization.NONE : linked.enumForm(name));
    }

    /**
     * {@code atom}'s read as {@code target}: its natural class, a class it offers, or a lossless widening of one
     * ({@link RuntimeAtom#bindReaderTo}).
     *
     * @throws AtomBindException where nothing reaches {@code target}
     */
    public static MethodHandle bound(RuntimeAtom<?, ?> atom, Class<?> target) throws AtomBindException {
        return atom.bindReaderTo(target).asType(READ);
    }

    /** {@code read} over the whole of {@code text}, a {@link #bound} handle's own exceptions passed through unchanged. */
    public static Object read(MethodHandle read, String text) {
        try {
            return (Object) read.invokeExact((CharSequence) text, 0, text.length());
        } catch (RuntimeException | Error unchecked) {
            throw unchecked;
        } catch (Throwable checked) {
            throw new IllegalStateException("an atom's read threw " + checked, checked);
        }
    }
}
