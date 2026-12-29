/**
 * net.tn's library: the document and the type constructors of its atoms ({@link
 * io.ltr8.tson.internet.TsonInternet}), and in a package of their own the constraint records those constructors bind to.
 */
module io.ltr8.tson.internet {
    exports io.ltr8.tson.internet;
    exports io.ltr8.tson.internet.schema;

    requires transitive io.ltr8.tson.schema;
    // The host values the library binds, and the records' network facets.
    requires transitive io.ltr8.internet;
    requires io.ltr8.bind;
    requires io.ltr8.iregex;
    requires io.ltr8.unicode.units;
}
