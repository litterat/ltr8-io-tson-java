package io.ltr8.tson.schema.atom;

import java.util.function.Function;

/**
 * Pairs an {@link AtomType} with the type-ref name a writer emits a value under. The name is the
 * value's: one host class can hold values of more than one atom, and a {@code java.net.URI} is written
 * under the narrowest of {@code uri}, {@code uri_reference}, {@code iri} and {@code iri_reference} that
 * admits it -- {@code iri} once a character is beyond US-ASCII, {@code _reference} where there is no
 * scheme -- so that it reads back.
 */
public record WrittenAtom(Function<Object, String> typeRefOf, AtomType<?> atomType) {

    /** One type-ref name for every value of the host class. */
    public WrittenAtom(String typeRef, AtomType<?> atomType) {
        this(value -> typeRef, atomType);
    }

    /**
     * Every value of the host class written as a string with no type annotation: a family with no root name has no
     * annotation a schemaless reader reads, so a schema's position is what reads the string as the family's value.
     */
    public static WrittenAtom untagged(AtomType<?> atomType) {
        return new WrittenAtom(value -> null, atomType);
    }

    /** The type-ref name {@code value} is written under, or null where it is written with none. */
    public String typeRef(Object value) {
        return typeRefOf.apply(value);
    }

    @SuppressWarnings("unchecked")
    public String write(Object value) {
        return ((AtomType<Object>) atomType).write(value);
    }
}
