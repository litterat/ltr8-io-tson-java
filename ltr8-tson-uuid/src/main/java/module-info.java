/**
 * uuid.tn's library: the document and the parser that reads its atom ({@link io.ltr8.tson.uuid.TsonUuid}), and in a
 * package of its own the constraint record its constructor binds to. The parser is package-private: a caller reaches
 * it through the library's atom.
 */
module io.ltr8.tson.uuid {
    exports io.ltr8.tson.uuid;
    exports io.ltr8.tson.uuid.schema;

    requires transitive io.ltr8.tson.schema;
    requires io.ltr8.bind;
    requires io.ltr8.uuid;
    requires io.ltr8.unicode.units;
}
