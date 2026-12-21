package io.ltr8.tson.bundled;

import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.schema.TsonLibrary;

/**
 * A schema source serving the text of every library in {@link StandardLibraries#ALL}, matched by canonical identity so
 * a pinned import is served as written: the six documents live in more than one module, so no one module's resources
 * hold them all.
 */
public final class BundledTexts {

    private BundledTexts() {
    }

    /** @throws IllegalStateException if {@code uri} names none of the six */
    public static String fetch(String uri) {
        String identity = CanonicalIdentity.canonicalize(uri);
        for (TsonLibrary library : StandardLibraries.ALL) {
            if (CanonicalIdentity.canonicalize(library.id()).equals(identity)) {
                return library.text();
            }
        }
        throw new IllegalStateException("'" + uri + "' is none of the bundled schemas");
    }
}
