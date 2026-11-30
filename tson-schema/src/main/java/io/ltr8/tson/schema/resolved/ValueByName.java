package io.ltr8.tson.schema.resolved;

import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.ValueRef;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One reference a value body holds by name: {@code slot} is the path from the body to the position it
 * fills -- a field name at a record, a key at a map, an index at an array, as the read descended --, {@code
 * type} that position's declared type, as the reader that read the name knows it, and {@code reference} the
 * reference read there, its {@code name} the qualified name as written; {@code cell} is the host's {@code ValueRef}
 * where the host holds one.
 */
public record ValueByName(List<String> slot, SlotType type, TypeRef reference, Optional<ValueRef<?>> cell) {

    public ValueByName {
        slot = List.copyOf(slot);
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(reference, "reference");
    }
}
