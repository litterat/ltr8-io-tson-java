package io.ltr8.tson.http;

import static io.ltr8.tson.schema.atom.AtomLibrary.Content.STRING;

import io.ltr8.http.MediaType;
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
    public static final String SHA256 = "17db710e4603d312a1f3cb0b68c08c638aa7459311c6137868e15bc26e470ee4";

    /** http.tn's one family and its instance, over its packaged text. */
    public static final TsonLibrary LIBRARY = TsonLibrary.of(ID, SHA256, TsonHttp.class, "/http.tn")
            .family(MediaTypeType.class, MediaTypeParser::new)
            .atom(MediaTypeParser.TYPENAME, MediaType.class, STRING, MediaTypeParser.UNCONSTRAINED)
            .build();

    private TsonHttp() {
    }
}
