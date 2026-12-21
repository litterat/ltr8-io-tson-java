package io.ltr8.tson.atom;

import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomVocabulary;

/** The atoms {@link StandardLibraries#ALL} declare. */
public final class StandardAtoms {

    public static final AtomVocabulary VOCABULARY = AtomVocabulary.of(
            StandardLibraries.ALL.stream().map(TsonLibrary::atoms).toList());

    private StandardAtoms() {
    }
}
