package io.ltr8.tson.bundled;

import io.ltr8.tson.Tson;
import io.ltr8.tson.base.ProcessorConfig;

/**
 * A {@link Tson} over {@link BundledLibraries#LIBRARIES}, for a test reading through the front door. Each call builds
 * its own, since a test registers into it; every build forks the one root those libraries share.
 */
public final class BundledTson {

    private BundledTson() {
    }

    /** Under the defaults. */
    public static Tson of() {
        return of(ProcessorConfig.defaults());
    }

    public static Tson of(ProcessorConfig config) {
        return builder().config(config).build();
    }

    /** A builder holding {@link BundledLibraries#LIBRARIES}, for a test appending a library of its own. */
    public static Tson.Builder builder() {
        return Tson.builder().libraries(BundledLibraries.LIBRARIES.subList(1, BundledLibraries.LIBRARIES.size()));
    }
}
