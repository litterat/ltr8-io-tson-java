package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.Ipv4NetworkFormat;
import io.ltr8.tson.internet.CallerRegistration.Held;
import io.ltr8.tson.internet.Cidr4TypeConstructor.Cidr4Atom;
import io.ltr8.tson.internet.schema.Cidr4Type;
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

class Cidr4TypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();

    private static final Cidr4Atom UNCONSTRAINED = (Cidr4Atom) ATOMS.instance("cidr4");

    private static final Cidr4Type AT_LEAST_16 = facets(16L, null, null, List.of());
    private static final Cidr4Type AT_MOST_24 = facets(null, 24L, null, List.of());
    private static final Cidr4Type PRIVATE = facets(null, null, List.of("10.0.0.0/8"), List.of());
    private static final Cidr4Type NOT_LOOPBACK = facets(null, null, null, List.of("127.0.0.0/8"));

    private static Cidr4Type facets(Long minPrefix, Long maxPrefix, List<String> within, List<String> excluding) {
        return new Cidr4Type("https://www.rfc-editor.org/rfc/rfc4632", Optional.ofNullable(minPrefix),
                Optional.ofNullable(maxPrefix), Optional.ofNullable(within).map(Cidr4TypeConstructorTest::networks),
                networks(excluding));
    }

    private static List<CidrInet4Network> networks(List<String> texts) {
        return texts.stream().map(Cidr4TypeConstructorTest::network).toList();
    }

    private static CidrInet4Network network(String text) {
        return Ipv4NetworkFormat.STANDARD.readCidrInet4Network(text);
    }

    private static Cidr4Atom atom(Cidr4Type definition) {
        return (Cidr4Atom) ATOMS.construct(definition);
    }

    private static <T extends Throwable> T readRefusal(Class<T> type, Cidr4Type definition, String text) {
        return assertThrows(type, () -> atom(definition).read(text), text);
    }

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    @Test
    void cidr4IsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(Cidr4Atom.class, ATOMS.instance("cidr4").getClass());
        assertSame(Cidr4Type.UNCONSTRAINED, UNCONSTRAINED.definition());
        assertSame(Cidr4Type.class, Cidr4TypeConstructor.builder().build().definitionClass());
    }

    @Test
    void theNaturalReadIsTheNetworkAndTheWriteItsText() {
        CidrInet4Network read = UNCONSTRAINED.read("10.0.0.0/8");
        assertEquals(network("10.0.0.0/8"), read);
        assertSame(CidrInet4Network.class, UNCONSTRAINED.naturalType());
        StringBuilder sink = new StringBuilder("n=");
        UNCONSTRAINED.write(sink, read);
        assertEquals("n=10.0.0.0/8", sink.toString());
    }

    @Test
    void aNetworkReadsToItsTextAsWritten() {
        assertEquals("192.0.2.128/25", UNCONSTRAINED.read("192.0.2.128/25").text());
        assertEquals("192.168.0.0/16", atom(AT_LEAST_16).read("192.168.0.0/16").text());
        assertEquals("192.0.2.0/24", atom(AT_MOST_24).read("192.0.2.0/24").text());
    }

    @Test
    void aNetworkPositionAndAnObjectPositionBindTheNaturalReadAndWrite() throws Throwable {
        Cidr4Atom cidr4 = UNCONSTRAINED;
        MethodHandle read = TextReads.bind(cidr4, CidrInet4Network.class);
        assertEquals(MethodType.methodType(CidrInet4Network.class, CharSequence.class), read.type());
        assertEquals(network("192.168.0.0/16"), (CidrInet4Network) read.invokeExact((CharSequence) "192.168.0.0/16"));
        assertEquals(network("192.168.0.0/16"),
                (Object) TextReads.bind(cidr4, Object.class).invokeExact((CharSequence) "192.168.0.0/16"));
        StringBuilder sink = new StringBuilder();
        cidr4.bindWriterTo(CidrInet4Network.class).invokeExact(sink, network("192.168.0.0/16"));
        cidr4.bindWriterTo(Object.class).invokeExact(sink, (Object) network("0.0.0.0/0"));
        assertEquals("192.168.0.0/160.0.0.0/0", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, String.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        String held = (String) read.invokeExact((CharSequence) "10.0.0.0/8");
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, held);
        assertEquals("10.0.0.0/8", sink.toString());
        StringBuilder refused = new StringBuilder("n=");
        assertThrows(AtomValidationException.class, () -> { write.invokeExact(refused, "10.0.0.1/8"); });
        assertThrows(AtomParseException.class, () -> { write.invokeExact(refused, "10.0.0.0"); });
        assertEquals("n=", refused.toString());
    }

    @Test
    void aRefusedTextIsRefusedOnTheTextWriteAsOnRead() throws Throwable {
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        Map<String, Class<? extends AtomTypeException>> texts = Map.of("10.0.0.0", AtomParseException.class,
                "999.0.0.0/33", AtomParseException.class, "10.0.0.0/33", AtomValidationException.class,
                "10.0.0.1/8", AtomValidationException.class, "10.0.0.0/08", AtomParseException.class);
        texts.forEach((text, kind) -> {
            AtomTypeException read = readRefusal(kind, Cidr4Type.UNCONSTRAINED, text);
            assertSameRefusal(read, assertThrows(kind, () -> { write.invokeExact(new StringBuilder(), text); }));
        });
    }

    @Test
    void aTokenNotInCidrNotationIsAParseError() {
        for (String text : List.of("10.0.0.0/", "/8", "10.0.0.0/8/16", "10.0.0.0/+8", "10.0.0.0/ 8", "10.0.0.0/eight",
                "10.0.0.0/1000", "10.0.0/33", "0177.0.0.0/8", "10.0.0/8", "2001:db8::/32", "")) {
            readRefusal(AtomParseException.class, Cidr4Type.UNCONSTRAINED, text);
        }
    }

    /** [TSON-DATA] §5.5: a prefix length outside the family's range, and nonzero host bits, are validation errors. */
    @Test
    void aPrefixOutsideTheFamilyAndHostBitsAreValidationErrors() {
        for (String text : List.of("10.0.0.0/33", "10.0.0.0/128")) {
            assertEquals(">= 0 and <= 32",
                    readRefusal(AtomValidationException.class, Cidr4Type.UNCONSTRAINED, text).expected());
        }
        for (String text : List.of("192.0.2.1/24", "192.0.2.129/25", "10.0.0.1/0")) {
            assertEquals("zero host bits beyond the prefix",
                    readRefusal(AtomValidationException.class, Cidr4Type.UNCONSTRAINED, text).expected());
        }
        assertEquals(">= 16", readRefusal(AtomValidationException.class, AT_LEAST_16, "10.0.0.0/8").expected());
        assertEquals("<= 24", readRefusal(AtomValidationException.class, AT_MOST_24, "192.0.2.128/25").expected());
    }

    @Test
    void aNetworkWithHostBitsIsRefusedOnWriteInTheWordsOfARead() {
        CidrInet4Network hostBits = CidrInet4Network.parse("10.0.0.1/8");
        AtomValidationException read = readRefusal(AtomValidationException.class, Cidr4Type.UNCONSTRAINED,
                "10.0.0.1/8");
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
        Map<Cidr4Type, String> refused = Map.of(AT_LEAST_16, "10.0.0.0/8", AT_MOST_24, "10.0.0.0/25",
                PRIVATE, "192.168.0.0/16", NOT_LOOPBACK, "127.0.0.0/16");
        for (Map.Entry<Cidr4Type, String> each : refused.entrySet()) {
            Cidr4Atom cidr4 = atom(each.getKey());
            String text = each.getValue();
            AtomValidationException read = readRefusal(AtomValidationException.class, each.getKey(), text);
            StringBuilder sink = new StringBuilder("n=");
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> cidr4.write(sink, network(text))));
            MethodHandle write = cidr4.bindWriterTo(String.class);
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> { write.invokeExact(sink, text); }));
            assertEquals("n=", sink.toString());
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> cidr4.validate(network(text))));
        }
        assertEquals(network("10.1.0.0/16"), atom(AT_LEAST_16).read("10.1.0.0/16"));
        assertEquals(network("10.1.0.0/16"), atom(PRIVATE).read("10.1.0.0/16"));
    }

    @Test
    void anIncoherentFacetIsAnInvariantBroken() {
        assertThrows(IllegalStateException.class, () -> atom(facets(40L, null, null, List.of())));
        assertThrows(IllegalStateException.class, () -> atom(facets(null, 64L, null, List.of())));
        assertThrows(IllegalStateException.class, () -> atom(facets(24L, 16L, null, List.of())));
        assertThrows(IllegalStateException.class, () -> atom(facets(null, null, List.of(), List.of())));
    }

    @Test
    void oneNetworkReadTwiceIsOneValue() {
        Cidr4Atom cidr4 = UNCONSTRAINED;
        assertEquals(cidr4.identity(cidr4.read("10.0.0.0/8")), cidr4.identity(network("10.0.0.0/8")));
        assertNotEquals(cidr4.identity(cidr4.read("10.0.0.0/8")), cidr4.identity(cidr4.read("10.0.0.0/9")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        Cidr4Atom cidr4 = UNCONSTRAINED;
        assertEquals(Set.of(CidrInet4Network.class, String.class), cidr4.readTypes());
        assertEquals(Set.of(CidrInet4Network.class, String.class), cidr4.writeTypes());
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(cidr4, Integer.class)).getMessage();
        assertTrue(refusal.contains("io.ltr8.internet.CidrInet4Network") && refusal.contains("java.lang.String"),
                refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        Cidr4Atom cidr4 = UNCONSTRAINED;
        assertEquals(AtomCarriage.STRING, cidr4.carriage());
    }

    @Test
    void aCallersTypeIsBoundOnTheBuiltLibrarysNamedAtomAlone() throws Throwable {
        CallerRegistration.registers(Cidr4TypeConstructor.class,
                (atom, text, begin, end) -> new Held(atom.format().readString(text, begin, end)),
                (atom, sink, held) -> atom.format().write(sink, held.text()), "cidr4", Cidr4Type.UNCONSTRAINED,
                "10.0.0.0/8", "10.0.0.1/8");
    }
}
