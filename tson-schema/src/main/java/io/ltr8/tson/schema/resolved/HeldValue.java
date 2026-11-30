package io.ltr8.tson.schema.resolved;

import io.ltr8.tson.schema.meta.TypeExpr;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A dependent field's value a value body holds as written ([TSON-SCHEMA] §5.2), to be judged when the schema
 * links against the type its sibling names: that type is one of the reading schema's namespace, which the readers
 * of the layer governing the document do not hold. {@code slot} is the path from the body to the value, as for
 * {@link ValueByName}; {@code field} and {@code sibling} name the dependent field and its sibling. {@code named}
 * is the type the sibling holds in this instance -- its pin, the value written, or its default: a name, or a type
 * written in place -- and is empty where the read produced none there, a refusal it has reported. {@code
 * written} is the value as written, opaque to this model: what the engine that read it replays to judge it.
 */
public record HeldValue(List<String> slot, String field, String sibling, Optional<TypeExpr> named, Object written) {

    public HeldValue {
        slot = List.copyOf(slot);
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(sibling, "sibling");
        Objects.requireNonNull(named, "named");
        Objects.requireNonNull(written, "written");
    }
}
