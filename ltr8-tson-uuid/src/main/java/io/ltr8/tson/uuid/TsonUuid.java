package io.ltr8.tson.uuid;

import static io.ltr8.tson.schema.atom.AtomLibrary.Content.STRING;

import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.uuid.schema.UuidType;
import java.util.UUID;

/** uuid.tn, the UUID library: its identity, its content-hash digest, and the library it states. */
public final class TsonUuid {

    /** uuid.tn's published identity, its {@code !!id} without the pin. */
    public static final String ID = "https://tson.io/2027/41/m/uuid.tn";

    /**
     * uuid.tn's published content-hash digest, the {@code ?sha256=} on its {@code !!id} ([TSON-SCHEMA] §10.2), which
     * the packaged text is checked against where it is loaded.
     */
    public static final String SHA256 = "2b7caa0ccfdbc9f0ec0044a87ed96aa6ec0bfc1b19e4ab3859869a60430da425";

    /** uuid.tn's one family and its instance, over its packaged text. */
    public static final TsonLibrary LIBRARY = TsonLibrary.of(ID, SHA256, TsonUuid.class, "/uuid.tn")
            .family(UuidType.class, UuidParser::new)
            .atom(UuidParser.TYPENAME, UUID.class, STRING, UuidParser.UNCONSTRAINED)
            .build();

    private TsonUuid() {
    }
}
