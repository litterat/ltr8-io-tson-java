module io.ltr8.tson.schema {
    exports io.ltr8.tson.schema;
    exports io.ltr8.tson.schema.meta;
    exports io.ltr8.tson.schema.atom;
    exports io.ltr8.tson.schema.resolved to io.ltr8.tson.compiler;
    exports io.ltr8.tson.schema.unicode;
    exports io.ltr8.tson.schema.numeric;
    exports io.ltr8.tson.schema.net;
    exports io.ltr8.tson.schema.binary;
    exports io.ltr8.tson.schema.temporal;

    // A client of the binder: the model classes are bind targets, each bound to its schema version.
    requires io.ltr8.bind;
    requires io.ltr8.iregex;
    requires io.ltr8.unicode.units;
    requires transitive io.ltr8.tson.base;
    // RationalType's bounds are its Rational values.
    requires transitive io.ltr8.number;
}
