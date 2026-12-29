package io.ltr8.tson.schema.atom.constructor;

import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.Top;
import java.util.List;
import java.util.Optional;

/**
 * The atoms {@link TsonKernel#LIBRARY}'s constructors give with no registry: a kernel constant's, and a reference's
 * as a schema document's own value reads it.
 */
public final class KernelAtoms {

    private static final AtomVocabulary KERNEL = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));

    private KernelAtoms() {
    }

    /**
     * {@code body}'s atom, built on each call: an enum's matching its members as written, since a constant's name
     * type is the kernel's and no form of one is a link's to supply. Empty for a body no kernel constructor builds.
     *
     * @throws UnsupportedOperationException for a reference that names values: a value a schema writes there is
     *         judged by what its name reaches, which only the schema's own link can follow
     * @throws IllegalStateException where the constructor refuses {@code body} as incoherent
     */
    public static Optional<RuntimeAtom<?, ?>> forType(Top body) {
        if (body instanceof RefBody reference && !reference.namesTypes()) {
            throw new UnsupportedOperationException("a value a schema writes at a reference-typed position ('meta.ref<"
                    + reference.of().text()
                    + ">') is not yet judged: a reference's value is judged by what its name reaches");
        }
        return body instanceof Atom atom ? construct(atom, atom.getClass()) : Optional.empty();
    }

    /**
     * How a value read at a position typed by {@code body} reads in a schema document's value, where that differs from
     * a data document's: a reference reads the grammar alone ({@link RefTypeConstructor#namesOnly}), since a name there
     * resolves in the schema being resolved and its link judges it ([TSON-SCHEMA] §4.2, §5.12). Empty for every other
     * body, which reads alike in both.
     */
    public static Optional<RuntimeAtom<?, ?>> inSchemaDocument(Top body) {
        if (!(body instanceof RefBody reference)) {
            return Optional.empty();
        }
        return KERNEL.constructor(RefBody.class).map(constructor -> ((RefTypeConstructor) constructor)
                .namesOnly(reference));
    }

    private static <B extends Atom> Optional<RuntimeAtom<?, ?>> construct(Atom atom, Class<B> type) {
        return KERNEL.constructor(type).map(constructor -> constructor.construct(type.cast(atom)));
    }
}
