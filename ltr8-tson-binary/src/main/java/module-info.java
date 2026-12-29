/**
 * binary.tn's library: the document and its atom's type constructor ({@link io.ltr8.tson.binary.TsonBinary}), and
 * in a package of its own the constraint record that constructor binds to.
 */
module io.ltr8.tson.binary {
    exports io.ltr8.tson.binary;
    exports io.ltr8.tson.binary.schema;

    requires transitive io.ltr8.tson.schema;
    requires io.ltr8.bind;
    requires transitive io.ltr8.bytes;
    requires io.ltr8.unicode.units;
}
