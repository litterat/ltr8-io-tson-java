package io.ltr8.tson.atom;

import io.ltr8.tson.internet.TsonInternet;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonLibrary;
import java.util.List;

/** The four documents this module bundles, each with the atoms it declares. */
public final class StandardLibraries {

    /** The kernel, which every list a registry's root is linked from starts with. */
    public static final TsonLibrary META = KernelAtoms.LIBRARY;

    public static final TsonLibrary NUMERIC = NumericAtoms.LIBRARY;

    public static final TsonLibrary NET = TsonInternet.LIBRARY;

    public static final TsonLibrary CORE = TsonLibrary.of(TsonBundledSchemas.CORE_ID, TsonBundledSchemas.CORE_SHA256,
            () -> TsonBundledSchemas.fetch(TsonBundledSchemas.CORE_ID)).build();

    /** The four in dependency order: each follows every one it imports. */
    public static final List<TsonLibrary> ALL = List.of(META, NUMERIC, NET, CORE);

    private StandardLibraries() {
    }
}
