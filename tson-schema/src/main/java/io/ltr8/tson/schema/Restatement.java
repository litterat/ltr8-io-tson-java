package io.ltr8.tson.schema;

import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.schema.meta.TypeExpr;

import java.util.Objects;

/**
 * A field a record restates over a source no record on its closed chain is ([TSON-SCHEMA] §5.8): an application
 * at a composition operand, which gives no edge to its head (§5.10), or an operand of a subtraction, which leaves
 * the chain empty (§5.9). {@code source} is the operand, an application written in place or a name; {@code
 * inherited} and {@code restated} are the field before and after the restatement. Inside a parametric record each
 * may hold its parameters, substituted wherever the record is applied or absorbed.
 */
public record Restatement(TypeExpr source, String field, RecordField inherited, RecordField restated) {

    public Restatement {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(inherited, "inherited");
        Objects.requireNonNull(restated, "restated");
    }
}
