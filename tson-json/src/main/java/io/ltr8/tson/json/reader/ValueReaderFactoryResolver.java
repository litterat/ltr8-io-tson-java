package io.ltr8.tson.json.reader;

import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.meta.Top;

/**
 * Finds the {@link ValueReaderFactory} that builds a reader for a resolved body. {@link ValueReaderFactoryRegistry}
 * is the one real implementation, one instance per read mode.
 *
 * <p>Internal to {@code tson-json}: a consumer picks a mode by which reader they hold, never by naming this
 * type. It appears in {@code JsonSchemaCompiler}'s signature all the same, which is the accepted
 * {@code -Xlint:exports} warning {@code tson-compiler} takes for the same reason at the same seam.
 */
public interface ValueReaderFactoryResolver {

    /** The factory for {@code body}, an atom's family found in {@code atoms}, the compiled schema's registry's. */
    ValueReaderFactory resolve(AtomVocabulary atoms, Top body);
}
