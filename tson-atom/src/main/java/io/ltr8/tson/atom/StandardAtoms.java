package io.ltr8.tson.atom;

import io.ltr8.tson.schema.atom.AtomVocabulary;
import java.util.List;

/** The bundled documents' atoms: the kernel's, {@code numeric.tn}'s, {@code temporal.tn}'s and {@code net.tn}'s. */
public final class StandardAtoms {

    public static final AtomVocabulary VOCABULARY = AtomVocabulary.of(List.of(
            KernelAtoms.LIBRARY, NumericAtoms.LIBRARY, TemporalAtoms.LIBRARY, NetAtoms.LIBRARY));

    private StandardAtoms() {
    }
}
