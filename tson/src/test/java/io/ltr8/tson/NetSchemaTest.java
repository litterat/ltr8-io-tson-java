package io.ltr8.tson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.internet.Host;
import io.ltr8.internet.HostName;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.internet.TsonInternet;
import io.ltr8.tson.internet.schema.HostType;
import io.ltr8.tson.internet.schema.HostnameType;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@code net.tn}, the network type library: the address and network families, {@code hostname} and {@code host},
 * in a library a schema imports when it wants them, so a schema importing the other libraries alone may declare
 * those names itself. Characters beyond ASCII are escapes.
 */
class NetSchemaTest {

    private static final String ID = "https://example.test/net-hosts.tn";

    /** {@code bücher.example}. */
    private static final String BUCHER = "bücher.example";

    private static final String SCHEMA = """
            !!id:"%s"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !!import:"https://tson.io/2027/41/m/net.tn"
            !schema {
              listener => { host: host  port: uint16 }
              site => { name: hostname }
              ascii_name => !hostname ^ { refuse_idn: true }
              ascii_site => { name: ascii_name }
            }
            """.formatted(ID);

    private static Tson tson() {
        Tson tson = BundledTson.of();
        tson.resolve(SCHEMA);
        return tson;
    }

    private static List<Diagnostic> validate(String body) {
        return tson().validate("!!import:\"" + ID + "\"\n" + body);
    }

    /** One string-class type, so none of the three spellings of a host needs a tag. */
    @Test
    void aHostIsAHostNameOrAnAddressUntagged() {
        assertEquals(List.of(), validate("!listener { host: localhost  port: 443 }"));
        assertEquals(List.of(), validate("!listener { host: \"127.0.0.1\"  port: 443 }"));
        assertEquals(List.of(), validate("!listener { host: \"::1\"  port: 443 }"));
        assertEquals(List.of(), validate("!listener { host: \"[::1]\"  port: 443 }"));
    }

    @Test
    void aHostReadsToItsMemberWrittenCanonically() {
        Tson tson = tson();
        assertEquals("::1", tson.treeReader()
                .read("!!import:\"" + ID + "\"\n!listener { host: \"[0:0:0:0:0:0:0:1]\"  port: 443 }")
                .get("host").as(Host.class).orElseThrow().text());
    }

    @Test
    void aZoneIdentifierIsNotAHost() {
        List<Diagnostic> problems = validate("!listener { host: \"fe80::1%eth0\"  port: 443 }");
        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Diagnostic.Code.ATOM_FORM_INVALID, problems.getFirst().code());
    }

    /** A dotted-quad's last label starts with a digit, so it is an address and never a host name. */
    @Test
    void aDottedQuadIsNotAHostName() {
        List<Diagnostic> problems = validate("!site { name: \"192.0.2.1\" }");
        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Diagnostic.Code.ATOM_FORM_INVALID, problems.getFirst().code());
    }

    @Test
    void aHostNameIsOneValueInEitherLabelForm() {
        Tson tson = tson();
        HostName unicode = tson.treeReader().read("!!import:\"" + ID + "\"\n!site { name: \"" + BUCHER + "\" }")
                .get("name").as(HostName.class).orElseThrow();
        HostName ascii = tson.treeReader().read("!!import:\"" + ID + "\"\n!site { name: XN--BCHER-KVA.example }")
                .get("name").as(HostName.class).orElseThrow();
        assertEquals(unicode, ascii);
        assertEquals(BUCHER, ascii.unicode());
    }

    @Test
    void uppercaseBeyondAsciiIsRefusedWithItsFix() {
        List<Diagnostic> problems = validate("!site { name: \"BÜCHER.example\" }");
        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.getFirst().message().contains("write \"" + BUCHER + "\""), problems.toString());
    }

    /** {@code refuse_idn: true} refuses the name in either spelling: it is a constraint, not a grammar. */
    @Test
    void refuseIdnRefusesAnInternationalizedName() {
        assertEquals(List.of(), validate("!ascii_site { name: example.com }"));
        for (String name : List.of("\"" + BUCHER + "\"", "xn--bcher-kva.example")) {
            List<Diagnostic> problems = validate("!ascii_site { name: " + name + " }");
            assertEquals(1, problems.size(), problems.toString());
            assertEquals(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, problems.getFirst().code());
        }
    }

    @Test
    void refuseIdnIsSetButNeverCleared() {
        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> BundledTson.of().resolve("""
                        !!id:"https://example.test/regrant.tn"
                        !!import:"https://tson.io/2027/41/m/meta.tn"
                        !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                        !!import:"https://tson.io/2027/41/m/net.tn"
                        !schema {
                          ascii => !hostname ^ { refuse_idn: true }
                          again => !ascii ^ { refuse_idn: false }
                        }
                        """));
        assertTrue(thrown.getMessage().contains("refuse_idn re-enables what the source forbids"), thrown.getMessage());
    }

    @Test
    void theWithdrawnPermissionNamesAreUnknownFields() {
        for (String facet : List.of("allow_idn", "allow_relative", "allow_fragment")) {
            String declaration = facet.equals("allow_idn") ? "h => !hostname ^ { allow_idn: false }"
                    : "u => !uri_reference ^ { " + facet + ": false }";
            List<Diagnostic> reported = BundledTson.of().validateSchema("""
                    !!id:"https://example.test/old-net-names.tn"
                    !!import:"https://tson.io/2027/41/m/meta.tn"
                    !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                    !!import:"https://tson.io/2027/41/m/net.tn"
                    !schema { %s }
                    """.formatted(declaration));
            assertEquals(List.of(Diagnostic.Code.SCHEMA_ERROR), reported.stream().map(Diagnostic::code).toList(),
                    reported::toString);
            assertTrue(reported.getFirst().message().contains("unknown field '" + facet + "'"), reported.toString());
        }
    }

    /** Core claims none of the network names, so a schema importing it alone may declare them. */
    @Test
    void aSchemaImportingTheOtherLibrariesMayDeclareTheNetworkNames() {
        Tson tson = BundledTson.of();
        tson.resolve("""
                !!id:"https://example.test/own-mac.tn"
                !!import:"https://tson.io/2027/41/m/numeric.tn"
                !!import:"https://tson.io/2027/41/m/temporal.tn"
                !schema {
                  mac => { vendor: text  model: text }
                  hostname => text
                  host => text
                }
                """);
        assertEquals(List.of(), tson.validate("""
                !!import:"https://example.test/own-mac.tn"
                !mac { vendor: acme  model: m1 }"""));
    }

    @Test
    void aSchemaImportingTheOtherLibrariesDoesNotSeeTheNetworkTypes() {
        assertThrows(SchemaValidationException.class, () -> BundledTson.of().resolve("""
                !!id:"https://example.test/no-net.tn"
                !!import:"https://tson.io/2027/41/m/numeric.tn"
                !!import:"https://tson.io/2027/41/m/temporal.tn"
                !schema { server => { address: ipv4 } }
                """));
    }

    /**
     * The schemaless {@code !hostname} and {@code !host} ([TSON-DATA] §5.5) read by net.tn's own bodies, or a
     * document's meaning would change as it moves under a schema importing net.tn.
     */
    @Test
    void theSchemalessNamesAreNetTnsOwn() {
        var net = BundledTson.of().bindRegistry().core().resolveLinked(TsonInternet.ID).asSchemaValue();
        assertEquals(HostnameType.UNCONSTRAINED, net.get("hostname"));
        assertEquals(HostType.UNCONSTRAINED, net.get("host"));
        assertEquals(HostnameType.UNCONSTRAINED,
                BundledLibraries.VOCABULARY.instance("hostname").orElseThrow().definition());
        assertEquals(HostType.UNCONSTRAINED, BundledLibraries.VOCABULARY.instance("host").orElseThrow().definition());
    }

    @Test
    void aSchemalessHostNameIsChecked() {
        assertEquals(List.of(), BundledTson.of().validate("{ host: !hostname Api.Example.COM }"));
        assertEquals(List.of(), BundledTson.of().validate("{ host: !hostname \"" + BUCHER + "\" }"));
        assertEquals(List.of(), BundledTson.of().validate("{ host: !host \"[::1]\" }"));
        assertEquals(1, BundledTson.of().validate("{ host: !hostname \"-bad-.example\" }").size());
    }
}
