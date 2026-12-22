package io.ltr8.tson.bundled;

import io.ltr8.tson.Tson;
import io.ltr8.tson.policy.TsonPolicy;

/** A {@link Tson} over the standard libraries and policy.tn's, for a test reading a policy document. */
public final class PolicyTson {

    private PolicyTson() {
    }

    /** {@code Tson.standard()}'s counterpart. */
    public static Tson standard() {
        return Tson.builder().standard().library(TsonPolicy.LIBRARY).build();
    }
}
