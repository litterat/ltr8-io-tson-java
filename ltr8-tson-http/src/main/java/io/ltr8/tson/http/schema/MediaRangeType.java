package io.ltr8.tson.http.schema;

import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

/**
 * http.tn's constructor of a media range, one element of an {@code Accept} field (RFC 9110 §12.5.1), its parameters
 * and weight included. Pure constraint value, with nothing to configure beyond its RFC 9110 pin --
 * {@code MediaRangeTypeConstructor}'s atom does the reading, through an {@link io.ltr8.http.AcceptFormat}. An element
 * of {@code Accept} always admits parameters and a weight, so no facet withdraws either. {@code spec} is flat and a
 * bare {@link String}, as {@link MediaTypeType}'s is.
 */
@Typename(name = "http.media_range_type")
public record MediaRangeType(TypeChain chain, String spec) implements Atom {

    /** The chain normalised: absent and empty are one list. */
    @Record
    public MediaRangeType {
        chain = TypeChain.orEmpty(chain);
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public MediaRangeType(String spec) {
        this(TypeChain.EMPTY, spec);
    }

    @Override
    public MediaRangeType withChain(TypeChain chain) {
        return new MediaRangeType(chain, spec);
    }

    /** {@code media_range_type.spec}'s pinned value. */
    public static final String SPEC = "https://www.rfc-editor.org/rfc/rfc9110";

    /** http.tn's {@code media_range}. */
    public static final MediaRangeType UNCONSTRAINED = new MediaRangeType(SPEC);
}
