/**
 * policy.tn's library: the document ({@link io.ltr8.tson.policy.TsonPolicy}), and in a package of their own the
 * records its entries bind to.
 */
module io.ltr8.tson.policy {
    exports io.ltr8.tson.policy;
    exports io.ltr8.tson.policy.schema;

    requires transitive io.ltr8.tson.schema;
    requires io.ltr8.bind;
}
