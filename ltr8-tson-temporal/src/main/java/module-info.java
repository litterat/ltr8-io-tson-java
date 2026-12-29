/**
 * temporal.tn's library: the document and the type constructors of its five atoms ({@link
 * io.ltr8.tson.temporal.TsonTemporal}), and in a package of their own the constraint records those constructors bind to.
 */
module io.ltr8.tson.temporal {
    exports io.ltr8.tson.temporal;
    exports io.ltr8.tson.temporal.schema;

    requires transitive io.ltr8.tson.schema;
    requires io.ltr8.bind;
    requires transitive io.ltr8.datetime;
    requires io.ltr8.unicode.units;
}
