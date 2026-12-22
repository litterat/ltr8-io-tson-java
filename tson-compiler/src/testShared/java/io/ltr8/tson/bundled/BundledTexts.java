package io.ltr8.tson.bundled;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.schema.TsonLibrary;

/**
 * A schema source serving the text of every library in {@link WithTemporal#LIBRARIES}, matched by canonical identity
 * so a pinned import is served as written: the six documents live in more than one module, so no one module's
 * resources hold them all.
 */
public final class BundledTexts {

    private BundledTexts() {
    }

    /** @throws IllegalStateException if {@code uri} names none of the six */
    public static String fetch(String uri) {
        String identity = SchemaReference.parse(uri).identity();
        for (TsonLibrary library : WithTemporal.LIBRARIES) {
            if (SchemaReference.parse(library.id()).identity().equals(identity)) {
                return library.text();
            }
        }
        throw new IllegalStateException("'" + uri + "' is none of the bundled schemas");
    }
}
