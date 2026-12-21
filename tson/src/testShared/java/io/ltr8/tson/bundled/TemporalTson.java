package io.ltr8.tson.bundled;

import io.ltr8.tson.Tson;
import io.ltr8.tson.base.ProcessorConfig;

/** A {@link Tson} over {@link WithTemporal#LIBRARIES}, for a test reading a temporal type through the front door. */
public final class TemporalTson {

    private TemporalTson() {
    }

    /**
     * {@code Tson.standard()}'s counterpart, a fork of one processor: a list of libraries other than the standard one
     * links a root on every build.
     */
    public static Tson standard() {
        return Base.TSON.fork();
    }

    public static Tson of(ProcessorConfig config) {
        return Tson.builder().libraries(WithTemporal.AFTER_KERNEL).config(config).build();
    }

    private static final class Base {
        static final Tson TSON = of(ProcessorConfig.defaults());
    }
}
