/**
 * The join between a linked schema and a deployment's host classes, which both encodings make when a document is
 * read into Java objects: which class each entry binds to, answered once, when a schema is compiled for bind mode,
 * and read by both stacks' readers. A consumer asks it of a compiled schema ({@code TsonCompiledSchema.binding},
 * {@code JsonCompiledSchema.binding}), each answer a {@link io.ltr8.tson.encoding.TsonTypeBinding}.
 *
 * <p><b>A module of its own because neither stack can hold it for the other.</b> {@code tson-json} does not depend on
 * {@code tson-compiler}, so the join left in either stack is that stack's alone; and it cannot go lower, since it
 * names {@code ltr8-bind}'s descriptors, which {@code tson-schema} does not. Which entry a written name is asked as
 * is a fact of the linked schema alone, and stays there ({@code TsonSchema.bindingCandidates}).
 *
 * <p>{@code io.ltr8.tson.encoding.plan} is the two stacks' and no consumer's: the implementation their compiles share
 * ({@code BindingTable}), strict for a compile reading data and lenient for the resolution core's, whether a host class
 * can carry what a schema type reads ({@code Agreements}), and the refusal of a value entry no class binds
 * ({@code UnboundValues}).
 */
module io.ltr8.tson.encoding {
    exports io.ltr8.tson.encoding;
    exports io.ltr8.tson.encoding.plan to io.ltr8.tson.compiler, io.ltr8.tson.json;

    requires transitive io.ltr8.tson.schema;
    requires transitive io.ltr8.bind;

    // Whether an atom reaches a host class is the atom vocabulary's answer (`AtomType.boundTo`), in both encodings.
    requires io.ltr8.tson.atom;

    // A value entry no class binds is held as a tree ([TSON-SCHEMA] §4.1), which a bind compile refuses (`UnboundValues`).
    requires io.ltr8.tson.tree;
}
