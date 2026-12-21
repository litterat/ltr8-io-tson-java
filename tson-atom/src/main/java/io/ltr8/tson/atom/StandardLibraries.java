package io.ltr8.tson.atom;

import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.temporal.TsonTemporal;
import java.util.List;

/** The six documents this library bundles, each with the atoms it declares. */
public final class StandardLibraries {

    /** The kernel, which every list a registry's root is linked from starts with. */
    public static final TsonLibrary META = KernelAtoms.LIBRARY;

    public static final TsonLibrary NUMERIC = NumericAtoms.LIBRARY;

    public static final TsonLibrary TEMPORAL = TsonTemporal.LIBRARY;

    public static final TsonLibrary NET = NetAtoms.LIBRARY;

    public static final TsonLibrary CORE = TsonLibrary.of(TsonBundledSchemas.CORE_ID, TsonBundledSchemas.CORE_SHA256,
            () -> TsonBundledSchemas.fetch(TsonBundledSchemas.CORE_ID)).build();

    public static final TsonLibrary POLICY = TsonLibrary.of(TsonBundledSchemas.POLICY_ID,
            TsonBundledSchemas.POLICY_SHA256, () -> TsonBundledSchemas.fetch(TsonBundledSchemas.POLICY_ID)).build();

    /** The six in dependency order: each follows every one it imports. */
    public static final List<TsonLibrary> ALL = List.of(META, NUMERIC, TEMPORAL, NET, CORE, POLICY);

    private StandardLibraries() {
    }
}
