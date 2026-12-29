/**
 * numeric.tn's library: the document and the type constructors of its atoms ({@link
 * io.ltr8.tson.numeric.TsonNumeric}), and in a package of their own the constraint records those constructors bind to.
 */
module io.ltr8.tson.numeric {
    exports io.ltr8.tson.numeric;
    exports io.ltr8.tson.numeric.schema;

    requires transitive io.ltr8.tson.schema;
    // The host values `rational` and `complex` read to, and `RationalType`'s bounds.
    requires transitive io.ltr8.number;
    requires io.ltr8.bind;
    requires io.ltr8.unicode.units;
}
