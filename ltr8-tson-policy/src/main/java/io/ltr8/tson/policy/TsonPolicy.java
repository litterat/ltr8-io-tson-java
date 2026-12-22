package io.ltr8.tson.policy;

import io.ltr8.tson.policy.schema.IdentifierPolicy;
import io.ltr8.tson.policy.schema.Limits;
import io.ltr8.tson.policy.schema.Processor;
import io.ltr8.tson.policy.schema.TokenPolicy;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.unicode.identifier.RestrictionLevel;

/** policy.tn, the processor policy's vocabulary: its identity, its content-hash digest, and the library it states. */
public final class TsonPolicy {

    /** policy.tn's published identity, its {@code !!id} without the pin. */
    public static final String ID = "https://tson.io/2027/41/m/policy.tn";

    /**
     * policy.tn's published content-hash digest, the {@code ?sha256=} on its {@code !!id} ([TSON-SCHEMA] §10.2),
     * which the packaged text is checked against where it is loaded.
     */
    public static final String SHA256 = "13ae1ef73b38550b82945c312ce61c661992a14bf24105095b818a45fdb635fc";

    /**
     * policy.tn's records, and UTS #39's levels under the name the document gives them. {@code policy.limit} binds
     * no class: a limit is an {@code int64}, read to the {@code long} a record's component declares.
     */
    public static final TsonLibrary LIBRARY = TsonLibrary.of(ID, SHA256, TsonPolicy.class, "/policy.tn")
            .binds("policy.restriction_level", RestrictionLevel.class)
            .binds(TokenPolicy.class)
            .binds(IdentifierPolicy.class)
            .binds(Limits.class)
            .binds(Processor.class)
            .build();

    private TsonPolicy() {
    }
}
