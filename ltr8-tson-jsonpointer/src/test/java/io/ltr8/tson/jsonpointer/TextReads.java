package io.ltr8.tson.jsonpointer;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** An atom's slice read of a target as a read of a whole text, the shape these tests call. */
public final class TextReads {

    private static final MethodHandle LENGTH;

    static {
        try {
            LENGTH = MethodHandles.publicLookup().findVirtual(CharSequence.class, "length",
                    MethodType.methodType(int.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private TextReads() {
    }

    /** A handle of type exactly {@code (CharSequence)target}: {@code atom}'s slice read over the whole text. */
    public static MethodHandle bind(RuntimeAtom<?, ?> atom, Class<?> target) throws AtomBindException {
        MethodHandle slice = atom.bindReaderTo(target);
        MethodHandle fromZero = MethodHandles.insertArguments(slice, 1, 0);
        MethodHandle lengthFirst = MethodHandles.permuteArguments(fromZero,
                MethodType.methodType(target, int.class, CharSequence.class), 1, 0);
        return MethodHandles.foldArguments(lengthFirst, LENGTH);
    }
}
