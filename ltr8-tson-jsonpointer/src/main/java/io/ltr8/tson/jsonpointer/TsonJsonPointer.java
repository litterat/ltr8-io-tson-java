package io.ltr8.tson.jsonpointer;

import io.ltr8.jsonpointer.JsonPointer;
import io.ltr8.tson.jsonpointer.schema.JsonPointerType;
import io.ltr8.tson.schema.TsonLibrary;

/** jsonpointer.tn, the JSON Pointer library: its identity, its content-hash digest, and the library it states. */
public final class TsonJsonPointer {

    /** jsonpointer.tn's published identity, its {@code !!id} without the pin. */
    public static final String ID = "https://tson.io/2027/41/m/jsonpointer.tn";

    /**
     * jsonpointer.tn's published content-hash digest, the {@code ?sha256=} on its {@code !!id} ([TSON-SCHEMA] §10.2),
     * which the packaged text is checked against where it is loaded.
     */
    public static final String SHA256 = "6d87e81cdffcc85367b3b8602dd7c65c9684756844ac6fd697f3f20fa9b94f10";

    /** jsonpointer.tn's one family and its instance, over its packaged text. */
    public static final TsonLibrary LIBRARY = builder().build();

    private TsonJsonPointer() {
    }

    /**
     * A builder of {@link #LIBRARY}, each call a new one, for a caller to register its own reads and writes on before
     * it builds.
     */
    public static TsonLibrary.Builder builder() {
        return TsonLibrary.of(ID, SHA256, TsonJsonPointer.class, "/jsonpointer.tn")
                .binds(JsonPointerType.class)
                .scalar(JsonPointer.class)
                .constructor(JsonPointerTypeConstructor.builder())
                .instance("json_pointer", JsonPointerType.UNCONSTRAINED);
    }
}
