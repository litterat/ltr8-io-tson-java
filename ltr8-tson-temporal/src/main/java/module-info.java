/**
 * temporal.tn's library: the document, the constraint records its constructors bind to, and the parsers that read its
 * five atoms ({@link io.ltr8.tson.temporal.TsonTemporal}). The parsers are package-private: a caller reaches one
 * through the library's atoms.
 */
module io.ltr8.tson.temporal {
    exports io.ltr8.tson.temporal;

    requires transitive io.ltr8.tson.schema;
    requires io.ltr8.bind;
    requires io.ltr8.datetime;
    requires io.ltr8.unicode.units;
}
