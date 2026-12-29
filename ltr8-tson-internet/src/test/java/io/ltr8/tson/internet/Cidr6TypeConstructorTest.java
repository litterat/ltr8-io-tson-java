package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.internet.Ipv6NetworkFormat;
import io.ltr8.tson.internet.CallerRegistration.Held;
import io.ltr8.tson.internet.Cidr6TypeConstructor.Cidr6Atom;
import io.ltr8.tson.internet.schema.Cidr6Type;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class Cidr6TypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();

    private static final Cidr6Atom UNCONSTRAINED = (Cidr6Atom) ATOMS.instance("cidr6");

    private static final Cidr6Type AT_LEAST_32 = facets(32L, null, null, List.of());
    private static final Cidr6Type AT_MOST_64 = facets(null, 64L, null, List.of());
    private static final Cidr6Type DOCUMENTATION = facets(null, null, List.of("2001:db8::/32"), List.of());
    private static final Cidr6Type NOT_LINK_LOCAL = facets(null, null, null, List.of("fe80::/10"));

    private static Cidr6Type facets(Long minPrefix, Long maxPrefix, List<String> within, List<String> excluding) {
        return new Cidr6Type("https://www.rfc-editor.org/rfc/rfc4291", Optional.ofNullable(minPrefix),
                Optional.ofNullable(maxPrefix), Optional.ofNullable(within).map(Cidr6TypeConstructorTest::networks),
                networks(excluding));
    }

    private static List<CidrInet6Network> networks(List<String> texts) {
        return texts.stream().map(Cidr6TypeConstructorTest::network).toList();
    }

    private static CidrInet6Network network(String text) {
        return Ipv6NetworkFormat.STANDARD.readCidrInet6Network(text);
    }

    private static Cidr6Atom atom(Cidr6Type definition) {
        return (Cidr6Atom) ATOMS.construct(definition);
    }

    private static <T extends Throwable> T readRefusal(Class<T> type, Cidr6Type definition, String text) {
        return assertThrows(type, () -> atom(definition).read(text), text);
    }

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    @Test
    void cidr6IsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(Cidr6Atom.class, ATOMS.instance("cidr6").getClass());
        assertSame(Cidr6Type.UNCONSTRAINED, UNCONSTRAINED.definition());
        assertSame(Cidr6Type.class, Cidr6TypeConstructor.builder().build().definitionClass());
    }

    @Test
    void theNaturalReadIsTheNetworkAndTheWriteItsText() {
        Cidr6Atom cidr6 = UNCONSTRAINED;
        Map<String, String> written = Map.of("2001:DB8::/32", "2001:db8::/32", "::/0", "::/0",
                "2001:db8:0:0:0:0:0:0/48", "2001:db8::/48", "::ffff:0.0.0.0/96", "::ffff:0.0.0.0/96",
                "fe80::/10", "fe80::/10", "::1/128", "::1/128",
                "2001:0DB8:0000:0000:0000:0000:0000:0000/32", "2001:db8::/32");
        written.forEach((text, rfc5952) -> {
            CidrInet6Network read = cidr6.read(text);
            assertEquals(network(text), read);
            StringBuilder sink = new StringBuilder();
            cidr6.write(sink, read);
            assertEquals(rfc5952, sink.toString(), text);
        });
        StringBuilder sink = new StringBuilder("n=");
        cidr6.write(sink, network("2001:DB8:0:0:0:0:0:0/32"));
        assertEquals("n=2001:db8::/32", sink.toString());
        assertSame(CidrInet6Network.class, cidr6.naturalType());
    }

    @Test
    void aNetworkReadsToItsTextAsWritten() {
        for (String text : List.of("2001:db8:abcd:1234:5678:9abc:def0:1/128", "::ffff:192.0.2.0/120")) {
            assertEquals(text, UNCONSTRAINED.read(text).text());
        }
        assertEquals("2001:db8::/32", atom(facets(32L, 48L, null, List.of())).read("2001:db8::/32").text());
    }

    @Test
    void aNetworkPositionAndAnObjectPositionBindTheNaturalReadAndWrite() throws Throwable {
        Cidr6Atom cidr6 = UNCONSTRAINED;
        MethodHandle read = TextReads.bind(cidr6, CidrInet6Network.class);
        assertEquals(MethodType.methodType(CidrInet6Network.class, CharSequence.class), read.type());
        assertEquals(network("2001:db8::/32"), (CidrInet6Network) read.invokeExact((CharSequence) "2001:db8::/32"));
        assertEquals(network("2001:db8::/32"),
                (Object) TextReads.bind(cidr6, Object.class).invokeExact((CharSequence) "2001:DB8::/32"));
        StringBuilder sink = new StringBuilder();
        cidr6.bindWriterTo(CidrInet6Network.class).invokeExact(sink, network("2001:db8::/32"));
        cidr6.bindWriterTo(Object.class).invokeExact(sink, (Object) network("::/0"));
        assertEquals("2001:db8::/32::/0", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, String.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        String held = (String) read.invokeExact((CharSequence) "2001:DB8:0::/32");
        assertEquals("2001:DB8:0::/32", held);
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, held);
        assertEquals("2001:DB8:0::/32", sink.toString());
        StringBuilder refused = new StringBuilder("n=");
        assertThrows(AtomValidationException.class, () -> { write.invokeExact(refused, "2001:db8::1/32"); });
        assertThrows(AtomParseException.class, () -> { write.invokeExact(refused, "2001:db8::"); });
        assertEquals("n=", refused.toString());
    }

    @Test
    void aRefusedTextIsRefusedOnTheTextWriteAsOnRead() throws Throwable {
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        Map<String, Class<? extends AtomTypeException>> texts = Map.of("2001:db8::", AtomParseException.class,
                "1::2::3/129", AtomParseException.class, "2001:db8::/129", AtomValidationException.class,
                "2001:db8::1/32", AtomValidationException.class, "2001:db8::/032", AtomParseException.class,
                "fe80::%eth0/64", AtomParseException.class, "", AtomParseException.class);
        texts.forEach((text, kind) -> {
            AtomTypeException read = readRefusal(kind, Cidr6Type.UNCONSTRAINED, text);
            assertSameRefusal(read, assertThrows(kind, () -> { write.invokeExact(new StringBuilder(), text); }));
        });
    }

    @Test
    void aTokenNotInCidrNotationIsAParseError() {
        for (String text : List.of("2001:db8::/", "/32", "2001:db8::/32/48", "2001:db8::/thirty", "2001:db8:::/32",
                "10.0.0.0/8", "10.0.0.0/129")) {
            readRefusal(AtomParseException.class, Cidr6Type.UNCONSTRAINED, text);
        }
    }

    /** [TSON-DATA] §5.5: a prefix length outside the family's range, and nonzero host bits, are validation errors. */
    @Test
    void aPrefixOutsideTheFamilyAndHostBitsAreValidationErrors() {
        for (String text : List.of("2001:db8::/129", "2001:db8::/999")) {
            assertEquals(">= 0 and <= 128",
                    readRefusal(AtomValidationException.class, Cidr6Type.UNCONSTRAINED, text).expected());
        }
        for (String text : List.of("2001:db8:1::/32", "fe80:0040::/10", "::1/0")) {
            assertEquals("zero host bits beyond the prefix",
                    readRefusal(AtomValidationException.class, Cidr6Type.UNCONSTRAINED, text).expected());
        }
        Cidr6Type between32And48 = facets(32L, 48L, null, List.of());
        assertEquals(">= 32", readRefusal(AtomValidationException.class, between32And48, "2000::/16").expected());
        assertEquals("<= 48",
                readRefusal(AtomValidationException.class, between32And48, "2001:db8:0:1::/64").expected());
    }

    @Test
    void aNetworkWithHostBitsIsRefusedOnWriteInTheWordsOfARead() {
        CidrInet6Network hostBits = CidrInet6Network.parse("2001:db8::1/32");
        AtomValidationException read = readRefusal(AtomValidationException.class, Cidr6Type.UNCONSTRAINED,
                "2001:db8::1/32");
        StringBuilder sink = new StringBuilder("n=");
        assertSameRefusal(read, assertThrows(AtomValidationException.class,
                () -> UNCONSTRAINED.write(sink, hostBits)));
        assertEquals("n=", sink.toString());
        assertSameRefusal(read, assertThrows(AtomValidationException.class,
                () -> UNCONSTRAINED.validate(hostBits)));
        assertFalse(UNCONSTRAINED.contains(hostBits));
    }

    @Test
    void eachFacetIsRefusedAlikeOnReadWriteAndValidate() throws Throwable {
        Map<Cidr6Type, String> refused = Map.of(AT_LEAST_32, "2001::/16", AT_MOST_64, "2001:db8::/96",
                DOCUMENTATION, "2001:db9::/48", NOT_LINK_LOCAL, "fe80::/64");
        for (Map.Entry<Cidr6Type, String> each : refused.entrySet()) {
            Cidr6Atom cidr6 = atom(each.getKey());
            String text = each.getValue();
            AtomValidationException read = readRefusal(AtomValidationException.class, each.getKey(), text);
            StringBuilder sink = new StringBuilder("n=");
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> cidr6.write(sink, network(text))));
            MethodHandle write = cidr6.bindWriterTo(String.class);
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> { write.invokeExact(sink, text); }));
            assertEquals("n=", sink.toString());
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> cidr6.validate(network(text))));
        }
        assertEquals(network("2001:db8::/48"), atom(AT_LEAST_32).read("2001:db8::/48"));
        assertEquals(network("2001:db8:1::/48"), atom(DOCUMENTATION).read("2001:db8:1::/48"));
    }

    @Test
    void aRefusedValueWrittenIsQuotedByItsCanonicalText() {
        Cidr6Atom cidr6 = atom(AT_MOST_64);
        AtomValidationException read = readRefusal(AtomValidationException.class, AT_MOST_64, "2001:db8::/96");
        assertSameRefusal(read, assertThrows(AtomValidationException.class,
                () -> cidr6.write(new StringBuilder(), network("2001:DB8:0:0::/96"))));
    }

    @Test
    void anIncoherentFacetIsAnInvariantBroken() {
        assertThrows(IllegalStateException.class, () -> atom(facets(130L, null, null, List.of())));
        assertThrows(IllegalStateException.class, () -> atom(facets(64L, 32L, null, List.of())));
        assertThrows(IllegalStateException.class, () -> atom(facets(null, null, List.of(), List.of())));
    }

    @Test
    void oneNetworkReadTwiceIsOneValue() {
        Cidr6Atom cidr6 = UNCONSTRAINED;
        assertEquals(cidr6.identity(cidr6.read("2001:DB8::/32")), cidr6.identity(network("2001:db8:0::/32")));
        assertEquals(cidr6.identity(cidr6.read("2001:db8::/32")), cidr6.identity(network("2001:db8::/32")));
        assertNotEquals(cidr6.identity(cidr6.read("2001:db8::/32")), cidr6.identity(cidr6.read("2001:db8::/33")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        Cidr6Atom cidr6 = UNCONSTRAINED;
        assertEquals(Set.of(CidrInet6Network.class, String.class), cidr6.readTypes());
        assertEquals(Set.of(CidrInet6Network.class, String.class), cidr6.writeTypes());
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(cidr6, Integer.class)).getMessage();
        assertTrue(refusal.contains("io.ltr8.internet.CidrInet6Network") && refusal.contains("java.lang.String"),
                refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        Cidr6Atom cidr6 = UNCONSTRAINED;
        assertEquals(AtomCarriage.STRING, cidr6.carriage());
    }

    @Test
    void aCallersTypeIsBoundOnTheBuiltLibrarysNamedAtomAlone() throws Throwable {
        CallerRegistration.registers(Cidr6TypeConstructor.class,
                (atom, text, begin, end) -> new Held(atom.format().readString(text, begin, end)),
                (atom, sink, held) -> atom.format().write(sink, held.text()), "cidr6", Cidr6Type.UNCONSTRAINED,
                "2001:DB8::/32", "2001:db8::1/32");
    }
}
