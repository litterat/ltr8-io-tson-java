package io.ltr8.tson.bundled;

import io.ltr8.tson.Tson;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.temporal.TsonTemporal;

/** A {@link Tson} over {@link WithTemporal#LIBRARIES}, for a test reading a temporal type through the front door. */
public final class TemporalTson {

    private TemporalTson() {
    }

    /** {@code Tson.standard()}'s counterpart. */
    public static Tson standard() {
        return of(ProcessorConfig.defaults());
    }

    public static Tson of(ProcessorConfig config) {
        return Tson.builder().standard().library(TsonTemporal.LIBRARY).config(config).build();
    }
}
