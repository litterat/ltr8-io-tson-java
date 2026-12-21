package io.ltr8.tson.atom;

import io.ltr8.tson.schema.atom.AtomType;
import java.util.Optional;

/**
 * The built-in type vocabulary's name -&gt; {@link AtomType} table (§5): a fixed, closed set (§5.1) that a Class 1
 * processor never resolves via schema machinery. Each name denotes the type its library declares under it, so a
 * document that moves under a schema importing that library keeps the meaning it had.
 */
public final class BuiltinTypeVocabulary {

    private BuiltinTypeVocabulary() {
    }

    public static Optional<AtomType<?>> lookup(String typeRef) {
        return StandardAtoms.VOCABULARY.forName(typeRef);
    }
}
