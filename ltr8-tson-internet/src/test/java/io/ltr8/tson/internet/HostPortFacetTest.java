package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.internet.HostPort;
import io.ltr8.internet.HostPortFormat;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.TsonBundledSchemas;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** net.tn's {@code host_port} and its facets, end to end: a schema loaded, a document read, its diagnostics. */
class HostPortFacetTest {

    private static final String ID = "https://example.test/host-port.tn";

    private static final String BUCHER = "b\u00FCcher.example";

    private static final String SCHEMA = schema(ID, """
            ascii => !host_port ^ { refuse_idn: true }
              ported => !host_port ^ { refuse_no_port: true }
              registered => !host_port ^ { min_port: 1024  max_port: 49151 }
              web => !registered ^ { refuse_no_port: true  min_port: 8000  max_port: 8999 }
              endpoint => { address: host_port }
              endpoint_text => { address: host_port }
              holder => { any?: host_port  ascii?: ascii  ported?: ported  registered?: registered  web?: web }""");

    /** {@code endpoint}'s class, its address the natural type. */
    @Typename(name = "endpoint")
    public record Endpoint(HostPort address) {
    }

    /** {@code endpoint_text}'s class, its address the text as written. */
    @Typename(name = "endpoint_text")
    public record EndpointText(String address) {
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
                        .nameBinder(DataNameBinder.ofMap(Map.of("endpoint", Endpoint.class,
                                "endpoint_text", EndpointText.class))).build()))
                .build();
    }

    private static Tson loaded() {
        Tson tson = processor();
        tson.resolve(SCHEMA);
        return tson;
    }

    private static List<Diagnostic> read(String field, String value) {
        return loaded().validate("!!import:\"" + ID + "\"\n!holder { " + field + ": \"" + value + "\" }");
    }

    private static void admits(String field, String value) {
        assertEquals(List.of(), read(field, value), field + ": " + value);
    }

    private static void refuses(String field, String value, Diagnostic.Code code, String fragment) {
        List<Diagnostic> reported = read(field, value);
        assertEquals(List.of(code), reported.stream().map(Diagnostic::code).toList(), reported::toString);
        assertTrue(reported.getFirst().message().contains(fragment), reported.toString());
    }

    @Test
    void theSchemaLoadsAndTheInstanceReadsEveryHostKind() {
        assertEquals(List.of(), processor().validateSchema(SCHEMA));
        for (String value : List.of("example.com", "example.com:443", "192.0.2.1:80", "[2001:db8::1]:443", "[::1]",
                BUCHER + ":8080", "xn--bcher-kva.example:080", "example.com:")) {
            admits("any", value);
        }
        refuses("any", "::1", Diagnostic.Code.ATOM_FORM_INVALID, "is not a host and port");
        refuses("any", "example.com:65536", Diagnostic.Code.ATOM_FORM_INVALID, "above 65535");
        refuses("any", "a..b:80", Diagnostic.Code.ATOM_FORM_INVALID, "is not a host and port");
    }

    @Test
    void refuseIdnAdmitsAnAsciiHostAndRefusesAnInternationalizedName() {
        admits("ascii", "example.com:80");
        admits("ascii", "[::1]:80");
        refuses("ascii", BUCHER + ":80", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "(refuse_idn: true)");
        refuses("ascii", "xn--bcher-kva.example", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "(refuse_idn: true)");
    }

    /** The library refuses both for one reason, and only one of them for the facet. */
    @Test
    void underRefuseIdnAHostMalformedOtherwiseIsStillAFormError() {
        refuses("ascii", "-bad.example:80", Diagnostic.Code.ATOM_FORM_INVALID, "is not a host and port");
        refuses("ascii", "a..example:80", Diagnostic.Code.ATOM_FORM_INVALID, "is not a host and port");
    }

    @Test
    void refuseNoPortAdmitsAPortAndRefusesItsAbsence() {
        admits("ported", "example.com:0");
        refuses("ported", "example.com", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "has no port");
        refuses("ported", "example.com:", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "has no port");
    }

    @Test
    void thePortBoundsAdmitTheirRangeInclusiveAndRefuseOutsideIt() {
        admits("registered", "example.com:1024");
        admits("registered", "example.com:49151");
        admits("registered", "example.com");
        refuses("registered", "example.com:80", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION,
                "has port 80, less than the minimum 1024");
        refuses("registered", "example.com:65535", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION,
                "has port 65535, more than the maximum 49151");
        admits("web", "example.com:8080");
        refuses("web", "example.com:9000", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "more than the maximum 8999");
        refuses("web", "example.com", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "has no port");
    }

    @Test
    void aRefinementThatWidensIsRefusedAtSchemaLoad() {
        for (String body : List.of("a => !host_port ^ { refuse_idn: true }  b => !a ^ { refuse_idn: false }",
                "a => !host_port ^ { refuse_no_port: true }  b => !a ^ { refuse_no_port: false }",
                "a => !host_port ^ { min_port: 1024 }  b => !a ^ { min_port: 80 }",
                "a => !host_port ^ { max_port: 1024 }  b => !a ^ { max_port: 8080 }")) {
            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> processor().resolve(schema("https://example.test/host-port-widen.tn", body)), body);
            assertTrue(thrown.getMessage().contains("not a valid refinement"), thrown.getMessage());
        }
    }

    @Test
    void anIncoherentBodyIsRefusedAtSchemaLoad() {
        Map<String, String> bodies = Map.of(
                "p => !host_port ^ { max_port: 70000 }", "max_port 70000 is outside the family range 0-65535",
                "p => !host_port ^ { min_port: 8080  max_port: 80 }", "min_port 8080 is above max_port 80",
                "p => !net.host_port_type { min_port: 65536 }", "min_port 65536 is outside the family range 0-65535");
        bodies.forEach((body, fragment) -> {
            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> processor().resolve(schema("https://example.test/host-port-incoherent.tn", body)), body);
            assertTrue(thrown.getMessage().contains(fragment), thrown.getMessage());
        });
    }

    @Test
    void aValueBindsToItsNaturalClassAndToItsText() {
        Tson tson = loaded();
        String document = "!!import:\"" + ID + "\"\n!endpoint { address: \"XN--BCHER-KVA.example:080\" }";
        Endpoint natural = tson.objectReader().read(document, Endpoint.class);
        assertEquals(HostPortFormat.STANDARD.readHostPort(BUCHER + ":80"), natural.address());
        assertEquals(new EndpointText("XN--BCHER-KVA.example:080"), tson.objectReader().read(
                "!!import:\"" + ID + "\"\n!endpoint_text { address: \"XN--BCHER-KVA.example:080\" }",
                EndpointText.class));
    }

    @Test
    void aValueWrittenReadsBackToAnEqualValueInItsCanonicalText() {
        Tson tson = loaded();
        Endpoint value = new Endpoint(HostPortFormat.STANDARD.readHostPort("[2001:DB8::1]:0443"));
        String written = tson.objectWriter().toTson(value);
        assertTrue(written.contains("\"[2001:db8::1]:443\""), written);
        assertEquals(value, tson.objectReader().withSchema(ID).readAs(written, "endpoint", Endpoint.class));
    }
}
