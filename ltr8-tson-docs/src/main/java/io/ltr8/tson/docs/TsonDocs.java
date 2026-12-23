package io.ltr8.tson.docs;

import io.ltr8.tson.schema.TsonLibrary;

/** docs.tn, the documentation library: its identity, its content-hash digest, and the library it states. */
public final class TsonDocs {

    /** docs.tn's published identity, its {@code !!id} without the pin. */
    public static final String ID = "https://tson.io/2027/41/m/docs.tn";

    /**
     * docs.tn's published content-hash digest, the {@code ?sha256=} on its {@code !!id} ([TSON-SCHEMA] §10.2), which
     * the packaged text is checked against where it is loaded.
     */
    public static final String SHA256 = "eb72cbc44b7db2361bfb2d70dacdcd6d58be8971aad3a9ba14ef110ff0db5a92";

    /** docs.tn's annotations are types read as any type is, so the library is its text alone. */
    public static final TsonLibrary LIBRARY = TsonLibrary.of(ID, SHA256, TsonDocs.class, "/docs.tn").build();

    private TsonDocs() {
    }
}
