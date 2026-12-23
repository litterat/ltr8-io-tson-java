/**
 * The standard list: the documents a processor links by default, each with the atoms it declares
 * ({@code StandardLibraries}), and the vocabulary they make ({@code StandardAtoms}). The kernel's atoms are
 * {@code tson-schema}'s and every other library's its own module's; what is here is which of them make the list.
 */
module io.ltr8.tson.atom {
    exports io.ltr8.tson.atom;

    requires transitive io.ltr8.tson.schema;
    requires transitive io.ltr8.tson.base;
    // A schema over StandardLibraries.NUMERIC, BINARY, NET, UUID or HTTP holds the library's constraint records as its
    // bodies.
    requires transitive io.ltr8.tson.numeric;
    requires transitive io.ltr8.tson.binary;
    requires transitive io.ltr8.tson.internet;
    requires transitive io.ltr8.tson.uuid;
    requires transitive io.ltr8.tson.http;
    requires io.ltr8.tson.docs;
}
