package io.ltr8.tson.encoding.atom;

import io.ltr8.bind.DataBindException;
import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.AtomVocabulary.HostAtom;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.Optional;

/**
 * Which atom writes a host value no schema types, in either encoding, and its write, each class's bound once: the
 * encoding frames the text the write gives.
 *
 * <p><b>A value no schema types is written by its class, in four steps</b>, each asked only where the one before it
 * gives no answer:
 *
 * <ol>
 *   <li>The binder holds a bridge for the class: the value is converted, and its result is what the steps below
 *       write. The writer applies it before asking here.</li>
 *   <li>The class is a base type ([TSON-DATA] §4: a boolean, a number, a string): it is written bare, and no
 *       library is asked. The writer answers it before asking here.</li>
 *   <li>A library loaded has an atom for the class ({@link AtomVocabulary#atomWriting}): that atom writes the text,
 *       tagged with the atom's name, or untagged where it has none, since a tag is of use only where a reader can
 *       resolve it.</li>
 *   <li>Nothing claims the class: the write is refused ({@link Write#none}).</li>
 * </ol>
 *
 * The tag is the class's, never the value's: every value of a class is written under one name, the one a read with
 * no schema type and no tag asks for that class ({@link AtomVocabulary#atomReading}).
 */
public final class AtomWrites {

    /**
     * A class's write: the tag it is written under (null where the atom has no name), its write and its carriage; or
     * the refusal of the class; or none of them, where no atom writes the class.
     */
    public record Write(String tag, MethodHandle write, AtomCarriage carriage, String refusal) {

        /** Whether no atom writes the class. */
        public boolean none() {
            return write == null && refusal == null;
        }

        /**
         * {@code value}'s text, as the atom writes it.
         *
         * @throws DataBindException where the vocabulary refuses the class
         * @throws IllegalStateException where no atom writes it ({@link #none})
         */
        public String text(Object value) throws DataBindException {
            if (refusal != null) {
                throw new DataBindException(refusal);
            }
            if (write == null) {
                throw new IllegalStateException("no atom writes " + value.getClass().getName());
            }
            StringBuilder text = new StringBuilder();
            try {
                write.invokeExact(text, value);
            } catch (RuntimeException | Error unchecked) {
                throw unchecked;
            } catch (Throwable checked) {
                throw new IllegalStateException("the atom of " + value.getClass().getName() + "'s write threw "
                        + checked, checked);
            }
            return text.toString();
        }
    }

    private static final MethodType WRITE = MethodType.methodType(void.class, StringBuilder.class, Object.class);

    private static final Write NONE = new Write(null, null, null, null);

    private final AtomVocabulary atoms;

    private final ClassValue<Write> writes = new ClassValue<>() {
        @Override
        protected Write computeValue(Class<?> type) {
            return bind(type);
        }
    };

    public AtomWrites(AtomVocabulary atoms) {
        this.atoms = atoms;
    }

    public Write of(Class<?> type) {
        return writes.get(type);
    }

    private Write bind(Class<?> type) {
        Optional<HostAtom> host;
        try {
            host = atoms.atomWriting(type);
        } catch (IllegalStateException ambiguous) {
            return new Write(null, null, null, ambiguous.getMessage());
        }
        if (host.isEmpty()) {
            return NONE;
        }
        String tag = host.get().name().orElse(null);
        try {
            return new Write(tag, host.get().atom().bindWriterTo(type).asType(WRITE), host.get().atom().carriage(),
                    null);
        } catch (AtomBindException refused) {
            return new Write(null, null, null, "the atom " + host.get().name().orElse("of " + type.getName())
                    + " writes " + type.getName() + " and binds no write of it: " + refused.getMessage());
        }
    }
}
