package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.TsonBundledSchemas;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** net.tn's {@code mac} and {@code eui64}, end to end: a schema loaded, a document read, its diagnostics. */
class MacFacetTest {

    private static final String ID = "https://example.test/mac.tn";

    private static final String SCHEMA = schema(ID, """
            macs => !meta.array { element_type: mac  unique_items: true }
              nic => { address: mac }
              node => { address: eui64 }
              ledger => { texts: [mac] }
              holder => { any?: mac  wide?: eui64  set?: macs  table?: { mac => text } }""");

    /** {@code nic}'s class, its address the text as written. */
    @Typename(name = "nic")
    public record Nic(String address) {
    }

    /** {@code node}'s class, its address the text as written. */
    @Typename(name = "node")
    public record Node(String address) {
    }

    /** {@code ledger}'s class, each element the text as written. */
    @Typename(name = "ledger")
    public record Ledger(List<String> texts) {
    }

    private static String schema(String id, String body) {
        return """
                !!id:"%s"
                !!import:"%s"
                !!import:"%s"
                !schema { %s }
                """.formatted(id, TsonBundledSchemas.META_ID, TsonInternet.ID, body);
    }

    private static Tson processor() {
        return Tson.builder().library(TsonInternet.LIBRARY).config(ProcessorConfig.defaults()
                .withDataBindContext(DataBindContext.builder()
                        .nameBinder(DataNameBinder.ofMap(Map.of("nic", Nic.class, "node", Node.class,
                                "ledger", Ledger.class))).build()))
                .build();
    }

    private static Tson loaded() {
        Tson tson = processor();
        tson.resolve(SCHEMA);
        return tson;
    }

    private static String document(String root) {
        return "!!import:\"" + ID + "\"\n" + root;
    }

    private static List<Diagnostic> read(String fields) {
        return loaded().validate(document("!holder { " + fields + " }"));
    }

    private static void refuses(String fields, Diagnostic.Code code, String fragment) {
        List<Diagnostic> reported = read(fields);
        assertEquals(List.of(code), reported.stream().map(Diagnostic::code).toList(), reported::toString);
        assertTrue(reported.getFirst().message().contains(fragment), reported.toString());
    }

    @Test
    void twoSpellingsOfOneAddressAreDuplicateElementsOfAUniqueArray() {
        assertEquals(List.of(), processor().validateSchema(SCHEMA));
        assertEquals(List.of(), read("set: [\"AA-BB-CC-DD-EE-FF\" \"AA-BB-CC-DD-EE-FE\"]"));
        refuses("set: [\"AA-BB-CC-DD-EE-FF\" \"aa:bb:cc:dd:ee:ff\"]", Diagnostic.Code.TYPE_MISMATCH,
                "'aa:bb:cc:dd:ee:ff' appears more than once");
        refuses("set: [\"aa-bb-cc-dd-ee-ff\" \"AA-BB-CC-DD-EE-FF\"]", Diagnostic.Code.TYPE_MISMATCH,
                "'AA-BB-CC-DD-EE-FF' appears more than once");
    }

    @Test
    void twoSpellingsOfOneAddressAreOneKeyOfAMap() {
        assertEquals(List.of(), read("table: { \"AA-BB-CC-DD-EE-FF\" => a  \"AA-BB-CC-DD-EE-FE\" => b }"));
        refuses("table: { \"AA-BB-CC-DD-EE-FF\" => a  \"aa:bb:cc:dd:ee:ff\" => b }", Diagnostic.Code.DUPLICATE_MAP_KEY,
                "aa:bb:cc:dd:ee:ff");
    }

    @Test
    void aStringHoldsEachTextAsWritten() {
        Tson tson = loaded();
        assertEquals(new Nic("aa:BB:cc:DD:ee:FF"),
                tson.objectReader().read(document("!nic { address: \"aa:BB:cc:DD:ee:FF\" }"), Nic.class));
        assertEquals(new Ledger(List.of("AA-BB-CC-DD-EE-FF", "aa:bb:cc:dd:ee:ff")), tson.objectReader().read(
                document("!ledger { texts: [\"AA-BB-CC-DD-EE-FF\" \"aa:bb:cc:dd:ee:ff\"] }"), Ledger.class));
    }

    @Test
    void eui64ReadsAnEui64AndRefusesAnEui48() {
        assertEquals(List.of(), read("wide: \"00-1B-63-FF-FE-84-45-E6\""));
        assertEquals(List.of(), read("wide: \"00:1b:63:ff:fe:84:45:e6\""));
        refuses("wide: \"00-1B-63-84-45-E6\"", Diagnostic.Code.ATOM_FORM_INVALID, "EUI-64 form, eight hex octets");
    }

    @Test
    void macReadsAnEui48AndRefusesAnEui64() {
        assertEquals(List.of(), read("any: \"00-1B-63-84-45-E6\""));
        refuses("any: \"00-1B-63-FF-FE-84-45-E6\"", Diagnostic.Code.ATOM_FORM_INVALID, "EUI-48 form, six hex octets");
    }

    @Test
    void theWidthIsRefusedAsARefinement() {
        for (String body : List.of("w => !mac ^ { width: EUI_64 }", "n => !eui64 ^ { width: EUI_48 }")) {
            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> processor().resolve(schema("https://example.test/mac-width.tn", body)), body);
            assertTrue(thrown.getMessage().contains("a width picks the type and is not a narrowing"),
                    thrown.getMessage());
        }
        assertEquals(List.of(), processor().validateSchema(
                schema("https://example.test/mac-same.tn", "w => !mac ^ { width: EUI_48 }")));
    }

    @Test
    void anUnknownWidthIsRefused() {
        SchemaValidationException thrown = assertThrows(SchemaValidationException.class, () -> processor().resolve(
                schema("https://example.test/mac-unknown.tn", "w => !net.mac_type { width: EUI_32 }")));
        assertTrue(thrown.getMessage().contains("EUI_32"), thrown.getMessage());
    }

    @Test
    void aTextRoundTripsAsWritten() {
        Tson tson = loaded();
        String nic = tson.objectWriter().toTson(new Nic("aa:BB:cc:DD:ee:FF"));
        assertTrue(nic.contains("\"aa:BB:cc:DD:ee:FF\""), nic);
        assertEquals(new Nic("aa:BB:cc:DD:ee:FF"), tson.objectReader().withSchema(ID).readAs(nic, "nic", Nic.class));
        String node = tson.objectWriter().toTson(new Node("00:1b:63:ff:fe:84:45:E6"));
        assertEquals(new Node("00:1b:63:ff:fe:84:45:E6"),
                tson.objectReader().withSchema(ID).readAs(node, "node", Node.class));
    }
}
