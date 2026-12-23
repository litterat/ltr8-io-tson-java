package io.ltr8.tson.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.base.policy.TokenPolicy;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.temporal.TsonTemporal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A {@link Json} over a list of libraries binds the scalars that list states, and no others. */
class JsonSchemalessLibrariesTest {

    private static final List<TsonLibrary> KERNEL = List.of(TsonKernel.LIBRARY);

    private static final List<TsonLibrary> TEMPORAL = List.of(TsonKernel.LIBRARY, TsonTemporal.LIBRARY);

    private static final Stamp STAMP = new Stamp(LocalDate.of(2026, 1, 15));

    private static final String JSON = "{\"on\":\"2026-01-15\"}";

    public record Stamp(LocalDate on) {
    }

    @Test
    void itReadsAndWritesTheScalarsOfItsLibrariesUnderTheConfigItIsGiven() {
        ProcessorConfig config = ProcessorConfig.defaults().withTokenPolicy(TokenPolicy.asciiOnly());
        Json json = Json.of(config, TEMPORAL);

        assertEquals(STAMP, json.objectReader().read(JSON, Stamp.class));
        assertEquals(JSON, json.objectWriter().toJson(STAMP));
        assertEquals(config.processorPolicy(), json.processorPolicy());
        assertEquals(config.processorPolicy(), json.objectReader().processorPolicy());
        assertEquals(Diagnostic.Code.BIND_MISMATCH, assertThrows(ReadException.class,
                () -> Json.of(config, KERNEL).objectReader().read(JSON, Stamp.class)).diagnostic().code());
    }

    @Test
    void itsObjectReaderKeepsTheScalarsThroughEveryDerivation() {
        JsonObjectReader reader = Json.of(ProcessorConfig.defaults(), TEMPORAL).objectReader();

        assertEquals(STAMP, reader.ignoringUnknownFields().read("{\"on\":\"2026-01-15\",\"by\":1}", Stamp.class));
        assertEquals(STAMP, reader.withDiagnostics(DiagnosticsReceiver.collecting()).read(JSON, Stamp.class));
    }
}
