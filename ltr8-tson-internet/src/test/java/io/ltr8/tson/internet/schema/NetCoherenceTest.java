package io.ltr8.tson.internet.schema;

import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.unicode.identifier.Normalization;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Atom#coherenceCheck} over net.tn's families -- does a single declared body's own facets contradict each
 * other? Every test asserts the coherent case too, since a check that fires on a valid body rejects schemas that were
 * always fine.
 */
class NetCoherenceTest {

    private static Optional<Long> some(long value) {
        return Optional.of(value);
    }

    private static final Optional<Long> NONE = Optional.empty();

    private static void assertCoherent(Atom atom) {
        assertEquals(List.of(), atom.coherenceCheck(), atom + " should be coherent");
    }

    private static void assertViolation(Atom atom, String fragment) {
        List<String> violations = atom.coherenceCheck();
        assertTrue(violations.stream().anyMatch(v -> v.contains(fragment)),
                () -> "expected a violation containing '" + fragment + "', got " + violations);
    }

    /** An incoherence needs two present facets, so every unconstrained instance is coherent by construction. */
    @Test
    void everyUnconstrainedInstanceIsCoherent() {
        assertCoherent(UriType.REFERENCE);
        assertCoherent(EmailType.UNCONSTRAINED);
        assertCoherent(Cidr4Type.UNCONSTRAINED);
        assertCoherent(Cidr6Type.UNCONSTRAINED);
        assertCoherent(Ipv4Type.UNCONSTRAINED);
        assertCoherent(Ipv6Type.UNCONSTRAINED);
        assertCoherent(MacType.UNCONSTRAINED);
        assertCoherent(HostPortType.UNCONSTRAINED);
        assertCoherent(UriTemplateType.UNCONSTRAINED);
    }

    /** A port bound lies among the ports there are, and the lower is not above the upper: the format's own rule. */
    @Test
    void aHostPortsBoundsLieInThePortRangeAndInOrder() {
        assertCoherent(new HostPortType(HostPortType.SPEC, false, false, some(0), some(65535)));
        assertCoherent(new HostPortType(HostPortType.SPEC, false, true, some(443), some(443)));
        assertViolation(new HostPortType(HostPortType.SPEC, false, false, NONE, some(70000)),
                "max_port 70000 is outside the family range 0-65535");
        assertViolation(new HostPortType(HostPortType.SPEC, false, false, some(65536), NONE),
                "min_port 65536 is outside the family range 0-65535");
        assertViolation(new HostPortType(HostPortType.SPEC, false, false, some(8080), some(80)),
                "min_port 8080 is above max_port 80");
    }

    @Test
    void aUriTemplatesLevelIsOneOfRfc6570sAndItsLengthsAreATexts() {
        for (long level = 1; level <= 4; level++) {
            assertCoherent(template(NONE, NONE, some(level)));
        }
        assertViolation(template(NONE, NONE, some(0)), "max_level 0 is outside the family range 1-4");
        assertViolation(template(NONE, NONE, some(5)), "max_level 5 is outside the family range 1-4");
        assertViolation(template(some(10), some(3), NONE), "min_length 10 is above max_length 3");
    }

    private static UriTemplateType template(Optional<Long> minLength, Optional<Long> maxLength,
            Optional<Long> maxLevel) {
        return new UriTemplateType(UriTemplateType.SPEC, minLength, maxLength, NONE, Optional.empty(),
                Optional.empty(), maxLevel, Normalization.NONE);
    }

    /** One end alone is a half-open range, which is the normal way to write a floor or a ceiling. */
    @Test
    void oneBoundAloneIsNeverIncoherent() {
        assertCoherent(new Cidr4Type("s", some(8), NONE, Optional.empty(), List.of()));
    }

    /** The families composing {@code text_type}'s facets delegate rather than restating the rule. */
    @Test
    void theTextComposingFamiliesInheritTheSameLengthRule() {
        assertViolation(new UriType("s", some(10), some(3), NONE, Optional.empty(), Optional.empty(),
                        Optional.empty(), true, true, Normalization.NONE),
                "min_length 10 is above max_length 3");
        assertViolation(new EmailType("s", some(10), some(3), NONE, Optional.empty(), Optional.empty(),
                        Normalization.NONE),
                "min_length 10 is above max_length 3");
    }

    /** A family with no orderable facet, and a {@code within} that admits values, have nothing to contradict. */
    @Test
    void familiesWithNothingOrderableHaveNothingToContradict() {
        assertCoherent(new MacType("s", MacType.Width.EUI_48));
        assertCoherent(new Ipv4Type("s", Optional.of(v4("10.0.0.0/8")), v4("10.1.0.0/16")));
    }

    /**
     * net.tn's own {@code @doc} states this rule outright -- prefix bounds narrow "within the family
     * range 0-32" and "bounds outside that range are invalid at the schema level" -- so {@code 40} is
     * reported twice over: outside the family's own width, and above its own ceiling.
     */
    @Test
    void cidr4RejectsAPrefixOutsideTheFamilyRangeAndOutOfOrder() {
        Cidr4Type both = new Cidr4Type("s", some(40), some(8), Optional.empty(), List.of());
        assertViolation(both, "min_prefix 40 is outside the family range 0-32");
        assertViolation(both, "min_prefix 40 is above max_prefix 8");
        assertViolation(new Cidr4Type("s", NONE, some(-1), Optional.empty(), List.of()), "outside the family range 0-32");
        assertCoherent(new Cidr4Type("s", some(8), some(32), Optional.empty(), List.of()));
    }

    @Test
    void cidr6UsesItsOwnWiderFamilyRange() {
        assertCoherent(new Cidr6Type("s", some(40), some(64), Optional.empty(), List.of()));
        assertViolation(new Cidr6Type("s", NONE, some(129), Optional.empty(), List.of()),
                "max_prefix 129 is outside the family range 0-128");
    }

    /**
     * The pair an author reaches by editing rather than by trying: a {@code within} entry and the identical
     * {@code excluding} entry. {@code { min: 10 max: 3 }}'s exact twin, and the reason this rule is worth
     * having where the {@code pattern}-emptiness one was not -- that one needed {@code [^\p{L}\P{L}]}.
     */
    @Test
    void anExclusionCoveringItsOwnWithinEntryAdmitsNothing() {
        assertViolation(new Ipv4Type("s", Optional.of(v4("10.0.0.0/8")), v4("10.0.0.0/8")),
                "excluding covers every network within permits");
        assertViolation(new Cidr4Type("s", NONE, NONE, Optional.of(v4("10.0.0.0/8")), v4("10.0.0.0/8")),
                "excluding covers every network within permits");
    }

    @Test
    void anExclusionWiderThanItsWithinEntryAdmitsNothing() {
        assertViolation(new Ipv4Type("s", Optional.of(v4("10.1.0.0/16")), v4("10.0.0.0/8")),
                "excluding covers every network within permits");
    }

    /**
     * <b>Partial cover is the case the arithmetic exists for.</b> Neither exclusion covers the {@code within}
     * entry, and between them they tile it exactly -- which is a counting question over a prefix tree, not a
     * search: two halves of a /8 are two /9s, and their sizes sum to it.
     */
    @Test
    void exclusionsThatTileAWithinEntryBetweenThemAdmitNothing() {
        assertViolation(new Ipv4Type("s", Optional.of(v4("10.0.0.0/8")), v4("10.0.0.0/9", "10.128.0.0/9")),
                "excluding covers every network within permits");
    }

    @Test
    void exclusionsThatLeaveOneTileUncoveredAreCoherent() {
        assertCoherent(new Ipv4Type("s", Optional.of(v4("10.0.0.0/8")), v4("10.0.0.0/9")));
        // A /10, a /10 and a /9 do tile a /8, so this pair leaves exactly the third quarter and no more.
        assertCoherent(new Ipv4Type("s", Optional.of(v4("10.0.0.0/8")), v4("10.0.0.0/10", "10.128.0.0/9")));
    }

    @Test
    void aSecondWithinEntryTheExclusionsDoNotReachIsCoherent() {
        assertCoherent(new Ipv4Type("s", Optional.of(v4("10.0.0.0/8", "192.168.0.0/16")), v4("10.0.0.0/8")));
    }

    @Test
    void excludingTheWholeSpaceWithNoWithinAdmitsNothing() {
        assertViolation(new Ipv4Type("s", Optional.empty(), v4("0.0.0.0/0")),
                "excluding covers every network within permits");
        assertCoherent(new Ipv4Type("s", Optional.empty(), v4("10.0.0.0/8")));
    }

    @Test
    void anEmptyWithinAdmitsNothingAndAnEmptyExcludingExcludesNothing() {
        assertViolation(new Ipv4Type("s", Optional.of(List.of()), List.of()), "within is empty, so no address");
        assertViolation(new Ipv6Type("s", Optional.of(List.of()), List.of()), "within is empty, so no address");
        assertViolation(new Cidr4Type("s", NONE, NONE, Optional.of(List.of()), List.of()),
                "within is empty, so no network");
        assertViolation(new Cidr6Type("s", NONE, NONE, Optional.of(List.of()), List.of()),
                "within is empty, so no network");
        assertCoherent(new Ipv4Type("s", Optional.empty(), List.of()));
    }

    @Test
    void theV6FamiliesUseTheSameArithmetic() {
        assertViolation(new Ipv6Type("s", Optional.of(v6("2001:db8::/32")), v6("2001:db8::/32")),
                "excluding covers every network within permits");
        assertCoherent(new Ipv6Type("s", Optional.of(v6("2001:db8::/32")), v6("2001:db8:1::/48")));
    }

    /**
     * <b>The prefix bounds are folded in, and this is why.</b> A network family's value is a block, refused
     * for <em>overlapping</em> an exclusion rather than only for being covered by one. Every address here
     * survives but one, and the only block short enough for {@code max_prefix} is the {@code within} entry
     * itself, which contains that one -- so the body admits no network while admitting almost every address.
     * The message names the largest survivor ({@code 10.0.0.128/25}) rather than the rule, since that is the
     * number an author moves {@code max_prefix} to.
     */
    @Test
    void aSurvivingBlockTooSmallForMaxPrefixAdmitsNoNetwork() {
        assertViolation(new Cidr4Type("s", NONE, some(24), Optional.of(v4("10.0.0.0/24")), v4("10.0.0.5/32")),
                "the largest block they leave is a /25, and max_prefix is 24");
        // Lift the ceiling to the surviving block's own length and the same body is inhabited.
        assertCoherent(new Cidr4Type("s", NONE, some(32), Optional.of(v4("10.0.0.0/24")), v4("10.0.0.5/32")));
    }

    @Test
    void theAddressFamilyAdmitsWhatTheNetworkFamilyRefuses() {
        assertCoherent(new Ipv4Type("s", Optional.of(v4("10.0.0.0/24")), v4("10.0.0.5/32")));
    }

    /**
     * An inverted prefix pair is its own check's to report, and reporting the emptiness it causes on top would
     * name a consequence as a second cause.
     */
    @Test
    void anUnreadableFacetIsReportedOnceByTheCheckThatOwnsIt() {
        List<String> inverted =
                new Cidr4Type("s", some(24), some(8), Optional.of(v4("10.0.0.0/8")), v4("10.0.0.0/8")).coherenceCheck();
        assertEquals(1, inverted.size(), () -> "one cause, one message: " + inverted);
    }

    /** IPv4 networks from their CIDR text, as {@code cidr4}'s reader produces them. */
    private static List<CidrInet4Network> v4(String... networks) {
        return java.util.Arrays.stream(networks).map(CidrInet4Network::parse).toList();
    }

    /** IPv6 networks from their CIDR text, as {@code cidr6}'s reader produces them. */
    private static List<CidrInet6Network> v6(String... networks) {
        return java.util.Arrays.stream(networks).map(CidrInet6Network::parse).toList();
    }
}
