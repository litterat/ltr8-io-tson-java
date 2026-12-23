package io.ltr8.tson.bundled;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.policy.TsonPolicy;
import io.ltr8.tson.schema.TsonLibrary;
import java.util.List;
import java.util.stream.Stream;

/**
 * A schema source serving the text of every library in {@link BundledLibraries#LIBRARIES} and of {@link
 * TsonPolicy#LIBRARY}, matched by canonical identity so a pinned import is served as written: the eleven documents live
 * in more than one module, so no one module's resources hold them all.
 */
public final class BundledTexts {

    private static final List<TsonLibrary> ALL = Stream.concat(BundledLibraries.LIBRARIES.stream(),
            Stream.of(TsonPolicy.LIBRARY)).toList();

    private BundledTexts() {
    }

    /** @throws IllegalStateException if {@code uri} names none of the eleven */
    public static String fetch(String uri) {
        String identity = SchemaReference.parse(uri).identity();
        for (TsonLibrary library : ALL) {
            if (SchemaReference.parse(library.id()).identity().equals(identity)) {
                return library.text();
            }
        }
        throw new IllegalStateException("'" + uri + "' is none of the bundled schemas");
    }

    /**
     * The text of the bundled document whose identity ends in {@code document} ({@code numeric.tn}).
     *
     * @throws IllegalStateException if {@code document} names none of the eleven
     */
    public static String text(String document) {
        for (TsonLibrary library : ALL) {
            if (SchemaReference.parse(library.id()).identity().endsWith("/" + document)) {
                return library.text();
            }
        }
        throw new IllegalStateException("'" + document + "' is none of the bundled schemas");
    }
}
