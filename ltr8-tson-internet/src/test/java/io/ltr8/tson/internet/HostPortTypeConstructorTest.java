package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.internet.Host;
import io.ltr8.internet.HostName;
import io.ltr8.internet.HostPort;
import io.ltr8.internet.HostPortFormat;
import io.ltr8.internet.Ipv6AddressFormat;
import io.ltr8.tson.internet.CallerRegistration.Held;
import io.ltr8.tson.internet.HostPortTypeConstructor.HostPortAtom;
import io.ltr8.tson.internet.schema.HostPortType;
import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.net.Inet6Address;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HostPortTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();

    private static final HostPortAtom UNCONSTRAINED = (HostPortAtom) ATOMS.instance("host_port");

    private static final String BUCHER = "b\u00FCcher.example";

    private static HostPortType facets(boolean refuseIdn, boolean refuseNoPort, Long minPort, Long maxPort) {
        return new HostPortType(HostPortType.SPEC, refuseIdn, refuseNoPort, Optional.ofNullable(minPort),
                Optional.ofNullable(maxPort));
    }

    private static HostPortAtom atom(HostPortType definition) {
        return (HostPortAtom) ATOMS.construct(definition);
    }

    private static HostPort hostPort(String text) {
        return HostPortFormat.STANDARD.readHostPort(text);
    }

    private static <T extends Throwable> T readRefusal(Class<T> type, HostPortType definition, String text) {
        return assertThrows(type, () -> atom(definition).read(text), text);
    }

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    @Test
    void hostPortIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(HostPortAtom.class, ATOMS.instance("host_port").getClass());
        assertSame(HostPortType.UNCONSTRAINED, UNCONSTRAINED.definition());
        assertSame(HostPortType.class, HostPortTypeConstructor.builder().build().definitionClass());
        assertSame(HostPort.class, UNCONSTRAINED.naturalType());
        assertEquals(AtomCarriage.STRING, UNCONSTRAINED.carriage());
    }

    @Test
    void theNaturalReadIsTheHostAndPortAndTheWriteItsCanonicalText() {
        Map<String, String> written = Map.of("Example.COM:8080", "example.com:8080", "example.com", "example.com",
                "example.com:", "example.com", "xn--bcher-kva.example:080", BUCHER + ":80",
                "192.0.2.1:443", "192.0.2.1:443", "[2001:DB8::1]:443", "[2001:db8::1]:443", "[::1]", "[::1]",
                "localhost:0", "localhost:0");
        written.forEach((text, canonical) -> {
            HostPort read = UNCONSTRAINED.read(text);
            assertEquals(hostPort(text), read, text);
            StringBuilder sink = new StringBuilder();
            UNCONSTRAINED.write(sink, read);
            assertEquals(canonical, sink.toString(), text);
        });
        HostPort read = UNCONSTRAINED.read("[::1]:80");
        assertInstanceOf(Host.Address.class, read.host());
        assertEquals(80, read.port().orElseThrow());
        assertInstanceOf(HostName.class, UNCONSTRAINED.read("example.com").host());
        assertTrue(UNCONSTRAINED.read("example.com").port().isEmpty());
    }

    @Test
    void twoSpellingsOfOneHostAndPortAreOneValue() {
        assertEquals(UNCONSTRAINED.read(BUCHER + ":080"), UNCONSTRAINED.read("XN--BCHER-KVA.example:80"));
        assertEquals(UNCONSTRAINED.identity(UNCONSTRAINED.read(BUCHER + ":080")),
                UNCONSTRAINED.identity(UNCONSTRAINED.read("XN--BCHER-KVA.example:80")));
        assertEquals(UNCONSTRAINED.read("[0:0::1]:443"), UNCONSTRAINED.read("[::1]:0443"));
        assertEquals(UNCONSTRAINED.read("example.com:"), UNCONSTRAINED.read("example.com"));
        assertNotEquals(UNCONSTRAINED.read("example.com:80"), UNCONSTRAINED.read("example.com"));
        assertNotEquals(UNCONSTRAINED.read("127.0.0.1:80"), UNCONSTRAINED.read("[::ffff:127.0.0.1]:80"));
    }

    @Test
    void aHostPortPositionAndAnObjectPositionBindTheNaturalReadAndWrite() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, HostPort.class);
        assertEquals(MethodType.methodType(HostPort.class, CharSequence.class), read.type());
        assertEquals(hostPort("a.example:1"), (HostPort) read.invokeExact((CharSequence) "A.example:01"));
        assertEquals(hostPort("a.example:1"),
                (Object) TextReads.bind(UNCONSTRAINED, Object.class).invokeExact((CharSequence) "A.example:1"));
        StringBuilder sink = new StringBuilder();
        UNCONSTRAINED.bindWriterTo(HostPort.class).invokeExact(sink, hostPort("A.example:01"));
        UNCONSTRAINED.bindWriterTo(Object.class).invokeExact(sink, (Object) hostPort("[::2]"));
        assertEquals("a.example:1[::2]", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, String.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        for (String text : List.of("[::1]:080", "Example.COM", "xn--bcher-kva.example:", "192.0.2.1:65535")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
        StringBuilder refused = new StringBuilder("h=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(refused, "::1:80"); });
        assertEquals("h=", refused.toString());
    }

    @Test
    void aMalformedTextIsAParseErrorOnReadAndOnTheTextWrite() throws Throwable {
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        for (String text : List.of("", ":80", "::1", "[::1", "[::1]x", "a..b:80", "example.com:8o", "example.com:65536",
                "[fe80::1%25eth0]:80", "fe80::1%eth0")) {
            AtomParseException read = readRefusal(AtomParseException.class, HostPortType.UNCONSTRAINED, text);
            assertEquals("a host and an optional port", read.expected());
            assertTrue(read.getMessage().contains("is not a host and port: it "), read.getMessage());
            assertSameRefusal(read, assertThrows(AtomParseException.class,
                    () -> { write.invokeExact(new StringBuilder(), text); }));
        }
        assertEquals("\"example.com:65536\" is not a host and port: it has a port at index 12 above 65535 (RFC 6335 "
                + "\u00A76)", readRefusal(AtomParseException.class, HostPortType.UNCONSTRAINED, "example.com:65536")
                .getMessage());
    }

    @Test
    void eachFacetAdmitsWhatItShouldAndRefusesTheRest() {
        HostPortType ascii = facets(true, false, null, null);
        assertEquals(hostPort("example.com:80"), atom(ascii).read("example.com:80"));
        assertEquals(hostPort("[::1]"), atom(ascii).read("[::1]"));
        for (String idn : List.of(BUCHER + ":80", "xn--bcher-kva.example")) {
            AtomValidationException refused = readRefusal(AtomValidationException.class, ascii, idn);
            assertTrue(refused.getMessage().contains("(refuse_idn: true)"), refused.getMessage());
        }

        HostPortType ported = facets(false, true, null, null);
        assertEquals(hostPort("example.com:0"), atom(ported).read("example.com:0"));
        for (String portless : List.of("example.com", "example.com:", "[::1]")) {
            AtomValidationException refused = readRefusal(AtomValidationException.class, ported, portless);
            assertEquals("a host and a port", refused.expected());
            assertTrue(refused.getMessage().contains("has no port, and this type requires one (refuse_no_port: true)"),
                    refused.getMessage());
        }

        HostPortType registered = facets(false, false, 1024L, 49151L);
        assertEquals(hostPort("a.example:1024"), atom(registered).read("a.example:1024"));
        assertEquals(hostPort("a.example:49151"), atom(registered).read("a.example:49151"));
        assertEquals(hostPort("a.example"), atom(registered).read("a.example"), "a bound judges a port that is there");
        assertEquals("\"a.example:1023\" has port 1023, less than the minimum 1024",
                readRefusal(AtomValidationException.class, registered, "a.example:1023").getMessage());
        assertEquals("\"a.example:49152\" has port 49152, more than the maximum 49151",
                readRefusal(AtomValidationException.class, registered, "a.example:49152").getMessage());
    }

    @Test
    void eachFacetIsRefusedAlikeOnReadWriteAndValidate() throws Throwable {
        Map<HostPortType, String> refused = Map.of(facets(true, false, null, null), BUCHER + ":80",
                facets(false, true, null, null), "example.com", facets(false, false, 1024L, null), "example.com:80",
                facets(false, false, null, 1024L), "example.com:8080");
        for (Map.Entry<HostPortType, String> each : refused.entrySet()) {
            HostPortAtom hostPort = atom(each.getKey());
            String text = each.getValue();
            HostPort value = hostPort(text);
            String canonical = value.text();
            AtomValidationException read = readRefusal(AtomValidationException.class, each.getKey(), canonical);
            StringBuilder sink = new StringBuilder("h=");
            assertSameRefusal(read, assertThrows(AtomValidationException.class, () -> hostPort.write(sink, value)));
            MethodHandle write = hostPort.bindWriterTo(String.class);
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> { write.invokeExact(sink, canonical); }));
            assertEquals("h=", sink.toString());
            assertSameRefusal(read, assertThrows(AtomValidationException.class, () -> hostPort.validate(value)));
            assertFalse(hostPort.contains(value));
        }
    }

    @Test
    void aScopedHostIsRefusedAsAParseErrorNamingItsZone() throws Exception {
        HostPort scoped = HostPort.of(new Host.Address(Inet6Address.getByAddress(null,
                Ipv6AddressFormat.STANDARD.readInet6Address("fe80::1").getAddress(), 3)), 80);
        StringBuilder sink = new StringBuilder("h=");
        AtomParseException refused = assertThrows(AtomParseException.class, () -> UNCONSTRAINED.write(sink, scoped));
        assertEquals("the value is not a host and port: its host carries a zone identifier, which is local to one "
                + "machine and not part of a host", refused.getMessage());
        assertEquals("h=", sink.toString());
        assertFalse(UNCONSTRAINED.contains(scoped));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        assertEquals(Set.of(HostPort.class, String.class), UNCONSTRAINED.readTypes());
        assertEquals(Set.of(HostPort.class, String.class), UNCONSTRAINED.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(UNCONSTRAINED, Host.class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(UNCONSTRAINED, Integer.class))
                .getMessage();
        assertTrue(refusal.contains("io.ltr8.internet.HostPort") && refusal.contains("java.lang.String"), refusal);
    }

    /** A bound past what a port is reaches no reader: coherence refuses it at the schema first. */
    @Test
    void anIncoherentBoundIsABrokenInvariantAtConstruction() {
        for (HostPortType incoherent : List.of(facets(false, false, 70_000L, null),
                facets(false, false, 8080L, 80L), facets(false, false, null, (long) Integer.MAX_VALUE + 1))) {
            assertThrows(IllegalStateException.class, () -> atom(incoherent));
        }
    }

    @Test
    void aCallersTypeIsBoundOnTheBuiltLibrarysNamedAtomAlone() throws Throwable {
        CallerRegistration.registers(HostPortTypeConstructor.class,
                (atom, text, begin, end) -> new Held(atom.format().readString(text, begin, end)),
                (atom, sink, held) -> atom.format().write(sink, held.text()), "host_port", HostPortType.UNCONSTRAINED,
                "Example.COM:080", "a..b:80");
    }
}
