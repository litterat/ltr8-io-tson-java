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
    public static final String SHA256 = "6f3ff5944b748a39efcaccc38d6efc752e9d31159060c8736e19537014559731";

    /** uuid.tn's one family and its instance, over its packaged text. */
    public static final TsonLibrary LIBRARY = TsonLibrary.of(ID, SHA256, TsonUuid.class, "/uuid.tn")
            .family(UuidType.class, UuidParser::new)
            .atom(UuidParser.TYPENAME, UUID.class, STRING, UuidParser.UNCONSTRAINED)
            .build();

    private TsonUuid() {
    }
}
