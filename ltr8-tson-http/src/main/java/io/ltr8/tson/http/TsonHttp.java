package io.ltr8.tson.http;

import io.ltr8.http.MediaRange;
import io.ltr8.http.MediaType;
import io.ltr8.tson.http.schema.MediaRangeType;
import io.ltr8.tson.http.schema.MediaTypeType;
import io.ltr8.tson.schema.TsonLibrary;

/** http.tn, the HTTP library: its identity, its content-hash digest, and the library it states. */
public final class TsonHttp {

    /** http.tn's published identity, its {@code !!id} without the pin. */
    public static final String ID = "https://tson.io/2027/41/m/http.tn";

    /**
     * http.tn's published content-hash digest, the {@code ?sha256=} on its {@code !!id} ([TSON-SCHEMA] §10.2), which
     * the packaged text is checked against where it is loaded.
     */
    public static final String SHA256 = "5e09f377088280276bb026df9ba091934fb14f45aa6144295affd9b26415e331";

    /** http.tn's two families and their instances, over its packaged text. */
    public static final TsonLibrary LIBRARY = builder().build();

    private TsonHttp() {
    }

    /**
     * A builder of {@link #LIBRARY}, each call a new one, for a caller to register its own reads and writes on before
     * it builds.
     */
    public static TsonLibrary.Builder builder() {
        return TsonLibrary.of(ID, SHA256, TsonHttp.class, "/http.tn")
                .binds(MediaTypeType.class)
                .binds(MediaRangeType.class)
                .scalar(MediaType.class)
                .scalar(MediaRange.class)
                .constructor(MediaTypeTypeConstructor.builder())
                .instance("media_type", MediaTypeType.UNCONSTRAINED)
                .constructor(MediaRangeTypeConstructor.builder())
                .instance("media_range", MediaRangeType.UNCONSTRAINED);
    }
}
