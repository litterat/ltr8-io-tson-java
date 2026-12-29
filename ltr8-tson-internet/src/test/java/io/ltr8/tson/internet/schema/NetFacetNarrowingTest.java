package io.ltr8.tson.internet.schema;

import io.ltr8.internet.CidrInet4Network;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.unicode.identifier.Normalization;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [TSON-SCHEMA] §5.7 over net.tn's facets: the {@code within}/{@code excluding} pair, ordinary set facets that narrow
 * in opposite directions ({@code within} shrinks, {@code excluding} grows), and a {@code uri_type}'s schemes and
 * permissions.
 */
class NetFacetNarrowingTest {

    private static List<String> refine(Atom source, Atom refined) {
        return source.constraintsCheck(refined);
    }

    private static Ipv4Type ipv4(List<CidrInet4Network> within, List<CidrInet4Network> excluding) {
        return new Ipv4Type("", within.isEmpty() ? Optional.empty() : Optional.of(within), excluding);
    }

    /** {@code within} admits only what it names, so a refinement narrows by shrinking it. */
    @Test
    void withinMayShrinkAndMayNotGrow() {
        assertEquals(List.of(), refine(ipv4(v4("10.0.0.0/8", "192.168.0.0/16"), List.of()),
                ipv4(v4("10.0.0.0/8"), List.of())));
        assertFalse(refine(ipv4(v4("10.0.0.0/8"), List.of()),
                ipv4(v4("10.0.0.0/8", "192.168.0.0/16"), List.of())).isEmpty());
    }

    /** {@code excluding} removes values, so it narrows the other way: it may grow and may not shrink. */
    @Test
    void excludingMayGrowAndMayNotShrink() {
        assertEquals(List.of(), refine(ipv4(List.of(), v4("10.0.0.0/8")),
                ipv4(List.of(), v4("10.0.0.0/8", "127.0.0.0/8"))));
        List<String> violations = refine(ipv4(List.of(), v4("10.0.0.0/8", "127.0.0.0/8")),
                ipv4(List.of(), v4("10.0.0.0/8")));
        assertEquals(1, violations.size(), violations.toString());
        assertTrue(violations.getFirst().contains("may grow but never shrink"), violations.getFirst());
    }

    /** And the same pair on the CIDR families, where {@code within} was already checked and this was not. */
    @Test
    void theCidrFamiliesGetTheSameExcludingRule() {
        Cidr4Type source = new Cidr4Type("", Optional.empty(), Optional.empty(),
                Optional.empty(), v4("10.0.0.0/8"));
        Cidr4Type dropped = new Cidr4Type("", Optional.empty(), Optional.empty(), Optional.empty(), List.of());
        assertFalse(refine(source, dropped).isEmpty());
    }

    private static UriType uri(List<String> schemes, boolean refuseRelative, boolean refuseFragment) {
        return new UriType(UriType.SPEC, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), schemes.isEmpty() ? Optional.empty() : Optional.of(schemes), refuseRelative,
                refuseFragment, Normalization.NONE);
    }

    /** {@code schemes} only shrinks, compared without case, and each {@code refuse_} flag is set, never cleared. */
    @Test
    void aUriTypesSchemesOnlyShrinkAndItsRefusalsAreOnlySet() {
        UriType web = uri(List.of("https", "http"), false, false);
        assertEquals(List.of(), refine(web, uri(List.of("HTTPS"), true, true)));
        assertFalse(refine(web, uri(List.of("https", "ftp"), false, false)).isEmpty());
        assertEquals(List.of("refuse_relative re-enables what the source forbids"),
                refine(uri(List.of(), true, false), uri(List.of(), false, false)));
        assertEquals(List.of("refuse_fragment re-enables what the source forbids"),
                refine(uri(List.of(), false, true), uri(List.of(), false, false)));
    }

    @Test
    void aHostnameRefusesIdnOnceAndNeverAgainAdmitsIt() {
        HostnameType ascii = new HostnameType(HostnameType.SPEC, true);
        assertEquals(List.of(), refine(HostnameType.UNCONSTRAINED, ascii));
        assertEquals(List.of("refuse_idn re-enables what the source forbids"),
                refine(ascii, HostnameType.UNCONSTRAINED));
    }

    /** IPv4 networks from their CIDR text, as {@code cidr4}'s reader produces them. */
    private static List<CidrInet4Network> v4(String... networks) {
        return java.util.Arrays.stream(networks).map(CidrInet4Network::parse).toList();
    }
}
