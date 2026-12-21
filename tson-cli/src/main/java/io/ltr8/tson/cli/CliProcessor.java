package io.ltr8.tson.cli;

import io.ltr8.tson.Tson;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.temporal.TsonTemporal;
import java.util.List;
import java.util.stream.Stream;

/**
 * The processor every command builds: the standard libraries and temporal.tn's. A schemaless document has the
 * built-in names of the libraries a processor is composed with and no others, so a command that built its own would
 * read {@code !date} as an unknown type where another reads a date.
 */
final class CliProcessor {

    /** After the kernel, which {@link Tson#builder()} starts with. */
    static final List<TsonLibrary> LIBRARIES = Stream.concat(
            StandardLibraries.ALL.stream().skip(1), Stream.of(TsonTemporal.LIBRARY)).toList();

    private CliProcessor() {
    }

    static Tson of(ProcessorConfig config) {
        return Tson.builder().libraries(LIBRARIES).config(config).build();
    }
}
