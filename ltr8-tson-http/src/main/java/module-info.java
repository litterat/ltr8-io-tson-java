/**
 * http.tn's library: the document and its atom's type constructor ({@link io.ltr8.tson.http.TsonHttp}), and
 * in a package of its own the constraint record that constructor binds to.
 */
module io.ltr8.tson.http {
    exports io.ltr8.tson.http;
    exports io.ltr8.tson.http.schema;

    requires transitive io.ltr8.tson.schema;
    // The host value the library binds.
    requires transitive io.ltr8.http;
    requires io.ltr8.bind;
    requires io.ltr8.unicode.units;
}
