package io.ltr8.tson.uuid;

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
    public static final String SHA256 = "55f8f337a5591b5bbebe1b2a2111e6f5023742895fbb4214f57c7455b4880f2b";

    /** uuid.tn's one family and its instance, over its packaged text. */
    public static final TsonLibrary LIBRARY = builder().build();

    private TsonUuid() {
    }

    /**
     * A builder of {@link #LIBRARY}, each call a new one, for a caller to register its own reads and writes on before
     * it builds.
     */
    public static TsonLibrary.Builder builder() {
        return TsonLibrary.of(ID, SHA256, TsonUuid.class, "/uuid.tn")
                .binds(UuidType.class)
                .scalar(UUID.class)
                .constructor(UuidTypeConstructor.builder())
                .instance("uuid", UuidType.UNCONSTRAINED);
    }
}
