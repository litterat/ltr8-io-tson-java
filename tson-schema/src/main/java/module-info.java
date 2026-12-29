module io.ltr8.tson.schema {
    exports io.ltr8.tson.schema;
    exports io.ltr8.tson.schema.meta;
    exports io.ltr8.tson.schema.atom;
    // The constructors' atoms: a registered read or write is found through a public lookup, and a caller names the
    // constructor class it registers one on.
    exports io.ltr8.tson.schema.atom.constructor;
    exports io.ltr8.tson.schema.resolved to io.ltr8.tson.compiler;
    exports io.ltr8.tson.schema.unicode;

    // A client of the binder: the model classes are bind targets, each bound to its schema version.
    requires io.ltr8.bind;
    requires io.ltr8.iregex;
    requires io.ltr8.unicode.units;
    requires transitive io.ltr8.tson.base;
    // DataNumbers.GRAMMAR is a NumberGrammar, and NumberNarrowing reads a NumberForm.
    requires transitive io.ltr8.number;
}
