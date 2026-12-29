/**
 * uuid.tn's library: the document and its atom's type constructor ({@link io.ltr8.tson.uuid.TsonUuid}), and
 * in a package of its own the constraint record that constructor binds to.
 */
module io.ltr8.tson.uuid {
    exports io.ltr8.tson.uuid;
    exports io.ltr8.tson.uuid.schema;

    requires transitive io.ltr8.tson.schema;
    requires io.ltr8.bind;
    requires transitive io.ltr8.uuid;
    requires io.ltr8.unicode.units;
}
