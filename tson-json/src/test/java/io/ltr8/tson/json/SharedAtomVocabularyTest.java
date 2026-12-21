package io.ltr8.tson.json;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.bridge.DataBridge;
import io.ltr8.tson.Tson;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.TsonObjectReader;
import io.ltr8.tson.compiler.TsonObjectWriter;
import io.ltr8.tson.schema.TsonLibrary;
import org.junit.jupiter.api.Test;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.HexFormat;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Both encodings bind the standard libraries' scalars through a consumer's context that registers none of them: every
 * front door and facade built over a context registers each it lacks, and keeps the consumer's own registration of
 * one. [TSON-JSON] §5.1 hands a string's content to the atom's own parser exactly as a TSON quoted token's text would
 * be, so which classes bind as scalars is the type system's and not either encoding's.
 */
class SharedAtomVocabularyTest {

    public record Stamp(Inet4Address at, UUID id) {
    }

    private static final Stamp STAMP = new Stamp((Inet4Address) InetAddress.ofLiteral("192.0.2.1"),
            UUID.fromString("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09"));

    private static final String TSON_STAMP = "{ at: !ipv4 192.0.2.1  id: !uuid 9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09 }";

    private static final String JSON_STAMP = "{\"at\":\"192.0.2.1\",\"id\":\"9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09\"}";

    private static DataBindContext bare() {
        return DataBindContext.builder().build();
    }

    /** A bridge spelling an IPv4 address as its octets in hex, which the {@code ipv4} atom does not read. */
    public static final class HexAddressBridge implements DataBridge<String, Inet4Address> {
        @Override
        public String toData(Inet4Address address) {
            return HexFormat.of().formatHex(address.getAddress());
        }

        @Override
        public Inet4Address toObject(String text) {
            try {
                return (Inet4Address) InetAddress.getByAddress(HexFormat.of().parseHex(text));
            } catch (UnknownHostException e) {
                throw new IllegalArgumentException(e);
            }
        }
    }

    private static DataBindContext bridged() {
        return DataBindContext.builder().registerAtom(Inet4Address.class, new HexAddressBridge()).build();
    }

    @Test
    void aContextRegisteringEveryScalarIsTheOneBoundThroughSoItsDescriptorsAreShared() {
        DataBindContext composed = TsonLibrary.withScalars(bare(), StandardLibraries.ALL);
        DataBindContext lacking = bare();

        assertSame(composed, TsonLibrary.withScalars(composed, StandardLibraries.ALL));
        assertSame(composed, JsonObjectReader.using(composed).dataBindContext());
        assertSame(composed, Json.of(ProcessorConfig.defaults().withDataBindContext(composed)).dataBindContext());
        assertNotSame(lacking, JsonObjectReader.using(lacking).dataBindContext());
    }

    @Test
    void theDefaultConfigurationRegistersNoScalar() {
        DataBindContext.Builder defaults = ProcessorConfig.defaults().dataBindContext().toBuilder();

        for (TsonLibrary library : StandardLibraries.ALL) {
            for (Class<?> scalar : library.scalars()) {
                assertFalse(defaults.registersAtom(scalar), scalar.getName());
            }
        }
    }

    @Test
    void theTsonFrontDoorBindsTheScalarsThroughABareContext() {
        Tson tson = Tson.of(ProcessorConfig.defaults().withDataBindContext(bare()));

        assertEquals(STAMP, tson.objectReader().read(TSON_STAMP, Stamp.class));
        assertEquals(STAMP, tson.objectReader().read(tson.objectWriter().toTson(STAMP), Stamp.class));
    }

    @Test
    void theTsonFacadesBindTheScalarsThroughABareContext() {
        assertEquals(STAMP, new TsonObjectReader(bare()).read(TSON_STAMP, Stamp.class));
        assertEquals(STAMP, new TsonObjectReader(bare()).read(new TsonObjectWriter(bare()).toTson(STAMP), Stamp.class));
    }

    @Test
    void theJsonFrontDoorBindsTheScalarsThroughABareContext() {
        Json json = Json.of(ProcessorConfig.defaults().withDataBindContext(bare()));

        assertEquals(STAMP, json.objectReader().read(JSON_STAMP, Stamp.class));
        assertEquals(JSON_STAMP, json.objectWriter().toJson(STAMP));
    }

    @Test
    void theJsonFacadesBindTheScalarsThroughABareContext() {
        assertEquals(STAMP, JsonObjectReader.using(bare()).read(JSON_STAMP, Stamp.class));
        assertEquals(JSON_STAMP, JsonObjectWriter.using(bare()).toJson(STAMP));
    }

    @Test
    void aConsumersOwnBridgeForAScalarStandsInTson() {
        String written = new TsonObjectWriter(bridged()).toTson(STAMP);

        assertTrue(written.contains("c0000201"), written);
        assertEquals(STAMP, new TsonObjectReader(bridged()).read(written, Stamp.class));
        Tson tson = Tson.of(ProcessorConfig.defaults().withDataBindContext(bridged()));
        assertEquals(written, tson.objectWriter().toTson(STAMP));
        assertEquals(STAMP, tson.objectReader().read(written, Stamp.class));
    }

    @Test
    void aConsumersOwnBridgeForAScalarStandsInJson() {
        String written = JsonObjectWriter.using(bridged()).toJson(STAMP);

        assertTrue(written.contains("\"c0000201\""), written);
        assertEquals(STAMP, JsonObjectReader.using(bridged()).read(written, Stamp.class));
        Json json = Json.of(ProcessorConfig.defaults().withDataBindContext(bridged()));
        assertEquals(written, json.objectWriter().toJson(STAMP));
        assertEquals(STAMP, json.objectReader().read(written, Stamp.class));
    }
}
