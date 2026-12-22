package io.ltr8.tson.schema.meta;

import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.base.SchemaReference;

/**
 * The kernel's {@code schema_reference_type} constructor: an atom with no constraint vocabulary, whose value is a
 * {@link SchemaReference}. Its one instance is the kernel's {@code meta.schema_reference}, the type of an extern's
 * {@code schema}. A family of its own rather than a text family, because what it compares is the identity and the
 * pin, never a spelling a text facet could judge.
 */
@Typename(name = "meta.schema_reference_type")
public record SchemaReferenceType(TypeChain chain) implements Atom {

    /** {@code schema_reference => !meta.schema_reference_type {}}, with an empty IS-A chain. */
    public static final SchemaReferenceType UNCONSTRAINED = new SchemaReferenceType();

    /** The chain normalised: absent and empty are one list. */
    @Record
    public SchemaReferenceType {
        chain = TypeChain.orEmpty(chain);
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public SchemaReferenceType() {
        this(TypeChain.EMPTY);
    }

    @Override
    public SchemaReferenceType withChain(TypeChain chain) {
        return new SchemaReferenceType(chain);
    }
}
