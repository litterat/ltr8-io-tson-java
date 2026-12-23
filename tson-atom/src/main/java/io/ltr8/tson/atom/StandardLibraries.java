package io.ltr8.tson.atom;

import io.ltr8.tson.binary.TsonBinary;
import io.ltr8.tson.docs.TsonDocs;
import io.ltr8.tson.http.TsonHttp;
import io.ltr8.tson.internet.TsonInternet;
import io.ltr8.tson.numeric.TsonNumeric;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.uuid.TsonUuid;
import java.util.List;

/** The eight documents of the standard list, each with the atoms it declares. */
public final class StandardLibraries {

    public static final TsonLibrary NUMERIC = TsonNumeric.LIBRARY;

    public static final TsonLibrary BINARY = TsonBinary.LIBRARY;

    public static final TsonLibrary NET = TsonInternet.LIBRARY;

    public static final TsonLibrary UUID = TsonUuid.LIBRARY;

    public static final TsonLibrary HTTP = TsonHttp.LIBRARY;

    public static final TsonLibrary DOCS = TsonDocs.LIBRARY;

    public static final TsonLibrary CORE = TsonLibrary.of(TsonBundledSchemas.CORE_ID, TsonBundledSchemas.CORE_SHA256,
            () -> TsonBundledSchemas.fetch(TsonBundledSchemas.CORE_ID)).build();

    /** The eight in dependency order: each follows every one it imports. */
    public static final List<TsonLibrary> ALL =
            List.of(TsonKernel.LIBRARY, NUMERIC, BINARY, NET, UUID, HTTP, DOCS, CORE);

    private StandardLibraries() {
    }
}
