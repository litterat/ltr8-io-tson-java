/**
 * jsonpointer.tn's library: the document and its atom's type constructor
 * ({@link io.ltr8.tson.jsonpointer.TsonJsonPointer}), and in a package of its own the constraint record that
 * constructor binds to.
 */
module io.ltr8.tson.jsonpointer {
    exports io.ltr8.tson.jsonpointer;
    exports io.ltr8.tson.jsonpointer.schema;

    requires transitive io.ltr8.tson.schema;
    requires io.ltr8.bind;
    requires transitive io.ltr8.jsonpointer;
    requires io.ltr8.unicode.units;
}
