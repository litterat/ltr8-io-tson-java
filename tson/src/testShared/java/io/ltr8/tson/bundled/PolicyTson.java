package io.ltr8.tson.bundled;

import io.ltr8.tson.Tson;
import io.ltr8.tson.policy.TsonPolicy;

/** A {@link Tson} over {@link BundledLibraries#LIBRARIES} and policy.tn's, for a test reading a policy document. */
public final class PolicyTson {

    private PolicyTson() {
    }

    public static Tson of() {
        return BundledTson.builder().library(TsonPolicy.LIBRARY).build();
    }
}
