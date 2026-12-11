package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.internet.CidrConstraintException.Constraint;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/** The configurable parsers: their options, the order they are judged in, and the forms that do not throw. */
class ConfigurableParserTest {

    /** Every text the agreement test runs each parser over: each kind of refusal and each kind of acceptance. */
    private static final List<String> TEXTS = List.of("10.2.3.4", "172.16.0.1", "10.1.2.3", "192.168.1.1", "10.0.0",
            "0177.0.0.1", "", "2001:db8::1", "2001:db8:1::5", "fe80::1", "::ffff:10.0.0.1", "1::2::3",
            "10.2.0.0/16", "10.2.0.1/16", "10.0.0.0/8", "10.2.0.0/25", "172.16.0.0/16", "10.1.0.0/16", "10.1.2.0/24",
            "10.0.0.0/33", "10.0.0/8", "2001:db8::/32", "2001:db8:1::/48", "2001:db8:2::/48", "fe80::/10",
            "2001:db8::1/32");

    private static List<CidrInet4Network> v4(String... networks) {
        return Arrays.stream(networks).map(CidrInet4Network::parse).toList();
    }

    private static List<CidrInet6Network> v6(String... networks) {
        return Arrays.stream(networks).map(CidrInet6Network::parse).toList();
    }

    private static final InternetAddressParser<Inet4Address, CidrInet4Network> PRIVATE_V4 = InternetAddress.ipv4Parser()
            .within(v4("10.0.0.0/8", "192.168.0.0/16")).excluding(v4("10.1.0.0/16")).build();

    private static final InternetAddressParser<Inet6Address, CidrInet6Network> DOCUMENTATION_V6 =
            InternetAddress.ipv6Parser().within(v6("2001:db8::/32")).excluding(v6("2001:db8:1::/48")).build();

    private static final CidrNetworkParser<CidrInet4Network> SUBNET_V4 = CidrInet4Network.parser()
            .minPrefix(16).maxPrefix(24).within(v4("10.0.0.0/8")).excluding(v4("10.1.0.0/16")).build();

    private static final CidrNetworkParser<CidrInet6Network> SUBNET_V6 = CidrInet6Network.parser()
            .minPrefix(32).maxPrefix(64).within(v6("2001:db8::/32")).excluding(v6("2001:db8:1::/48")).build();

    @Test
    void anAddressLiesWithinAndOutsideItsNetworks() {
        assertEquals(InternetAddress.parseIpv4("10.2.3.4"), PRIVATE_V4.parse("10.2.3.4"));
        assertEquals(InternetAddress.parseIpv4("192.168.1.1"), PRIVATE_V4.parse("192.168.1.1"));
        assertEquals(InternetAddressConstraintException.Constraint.WITHIN, assertThrows(
                InternetAddressConstraintException.class, () -> PRIVATE_V4.parse("172.16.0.1")).constraint());
        assertEquals(InternetAddressConstraintException.Constraint.EXCLUDING, assertThrows(
                InternetAddressConstraintException.class, () -> PRIVATE_V4.parse("10.1.2.3")).constraint());
        assertEquals(InternetAddressSyntaxException.Reason.UNEXPECTED_END,
                assertThrows(InternetAddressSyntaxException.class, () -> PRIVATE_V4.parse("10.0.0")).reason());

        assertEquals(InternetAddress.parseIpv6("2001:db8::1"), DOCUMENTATION_V6.parse("2001:db8::1"));
        assertEquals(InternetAddressConstraintException.Constraint.WITHIN, assertThrows(
                InternetAddressConstraintException.class, () -> DOCUMENTATION_V6.parse("fe80::1")).constraint());
        assertEquals(InternetAddressConstraintException.Constraint.EXCLUDING, assertThrows(
                InternetAddressConstraintException.class, () -> DOCUMENTATION_V6.parse("2001:db8:1::5")).constraint());
    }

    @Test
    void withinIsJudgedBeforeExcluding() {
        InternetAddressParser<Inet4Address, CidrInet4Network> parser =
                InternetAddress.ipv4Parser().within(v4("192.168.0.0/16")).excluding(v4("10.0.0.0/8")).build();
        assertEquals(Optional.of(InternetAddressConstraintException.Constraint.WITHIN),
                parser.violation(InternetAddress.parseIpv4("10.0.0.1")));
    }

    @Test
    void anUnsetWithinAdmitsEveryAddress() {
        InternetAddressParser<Inet4Address, CidrInet4Network> parser =
                InternetAddress.ipv4Parser().excluding(v4("10.0.0.0/8")).build();
        assertTrue(parser.isValid("203.0.113.1"));
        assertFalse(parser.isValid("10.9.9.9"));
        assertTrue(InternetAddress.ipv6Parser().build().isValid("::"));
        assertEquals(List.of(), parser.within());
        assertEquals(v4("10.0.0.0/8"), parser.excluding());
    }

    @Test
    void violationJudgesAnAddressValue() {
        assertEquals(Optional.empty(), PRIVATE_V4.violation(InternetAddress.parseIpv4("10.2.3.4")));
        assertEquals(Optional.of(InternetAddressConstraintException.Constraint.WITHIN),
                PRIVATE_V4.violation(InternetAddress.parseIpv4("8.8.8.8")));
        assertEquals(Optional.of(InternetAddressConstraintException.Constraint.EXCLUDING),
                PRIVATE_V4.violation(InternetAddress.parseIpv4("10.1.0.0")));
        assertEquals(Optional.of(InternetAddressConstraintException.Constraint.WITHIN),
                DOCUMENTATION_V6.violation(InternetAddress.parseIpv6("::ffff:10.0.0.1")));
    }

    @Test
    void aNetworkIsJudgedInOrder() {
        assertEquals(CidrInet4Network.parse("10.2.0.0/16"), SUBNET_V4.parse("10.2.0.0/16"));
        assertRefused(SUBNET_V4, "10.2.0.1/16", Constraint.ZERO_HOST_BITS);
        assertRefused(SUBNET_V4, "10.0.0.1/8", Constraint.ZERO_HOST_BITS); // and below minPrefix
        assertRefused(SUBNET_V4, "10.0.0.0/8", Constraint.MIN_PREFIX); // and overlapping 10.1.0.0/16
        assertRefused(SUBNET_V4, "10.2.0.0/25", Constraint.MAX_PREFIX);
        assertRefused(SUBNET_V4, "172.16.0.0/16", Constraint.WITHIN);
        assertRefused(SUBNET_V4, "10.1.0.0/16", Constraint.EXCLUDING);
        assertRefused(SUBNET_V4, "10.1.2.0/24", Constraint.EXCLUDING);
        assertRefused(SUBNET_V6, "2001:db8::1/32", Constraint.ZERO_HOST_BITS);
        assertRefused(SUBNET_V6, "2001::/16", Constraint.MIN_PREFIX);
        assertRefused(SUBNET_V6, "2001:db8::/96", Constraint.MAX_PREFIX);
        assertRefused(SUBNET_V6, "fe80::/32", Constraint.WITHIN);
        assertRefused(SUBNET_V6, "2001:db8:1::/48", Constraint.EXCLUDING);
    }

    /** A network wider than an excluded one holds it, so it overlaps it. */
    @Test
    void excludingRefusesOverlapNotOnlyContainment() {
        CidrNetworkParser<CidrInet4Network> parser = CidrInet4Network.parser().excluding(v4("10.1.0.0/16")).build();
        assertRefused(parser, "10.0.0.0/8", Constraint.EXCLUDING);
        assertTrue(parser.isValid("10.2.0.0/16"));
    }

    @Test
    void aConstraintRefusalCarriesTheValueRefused() {
        assertEquals(InternetAddress.parseIpv4("172.16.0.1"), assertThrows(
                InternetAddressConstraintException.class, () -> PRIVATE_V4.parse("172.16.0.1")).address());
        assertEquals(CidrInet4Network.parse("10.1.0.0/8"), assertThrows(
                CidrConstraintException.class, () -> CidrNetworkParser.IPV4.parse("10.1.0.0/8")).network());
    }

    @Test
    void aParserOfNoOptionsIsReadyToUse() {
        assertEquals(InternetAddress.parseIpv4("192.0.2.1"), InternetAddressParser.IPV4.parse("192.0.2.1"));
        assertEquals(InternetAddress.parseIpv6("::ffff:192.0.2.1"), InternetAddressParser.IPV6.parse("::ffff:192.0.2.1"));
        assertEquals(CidrInet4Network.parse("10.0.0.0/8"), CidrNetworkParser.IPV4.parse("10.0.0.0/8"));
        assertEquals(CidrInet6Network.parse("2001:db8::/32"), CidrNetworkParser.IPV6.parse("2001:db8::/32"));
        assertEquals(List.of(), InternetAddressParser.IPV4.within());
        assertEquals(List.of(), InternetAddressParser.IPV6.excluding());
        assertEquals(OptionalInt.empty(), CidrNetworkParser.IPV6.maxPrefix());
        assertRefused(CidrNetworkParser.IPV6, "2001:db8::1/32", Constraint.ZERO_HOST_BITS);
    }

    @Test
    void hostBitsAreAlwaysJudged() {
        CidrNetworkParser<CidrInet4Network> unconstrained = CidrInet4Network.parser().build();
        assertRefused(unconstrained, "10.1.0.0/8", Constraint.ZERO_HOST_BITS);
        assertTrue(CidrInet4Network.isWellFormed("10.1.0.0/8"));
        assertEquals(OptionalInt.empty(), unconstrained.minPrefix());
        assertEquals(OptionalInt.empty(), unconstrained.maxPrefix());
        assertEquals(List.of(), unconstrained.within());
        assertEquals(OptionalInt.of(16), SUBNET_V4.minPrefix());
        assertEquals(OptionalInt.of(24), SUBNET_V4.maxPrefix());
    }

    @Test
    void violationJudgesANetworkValue() {
        assertEquals(Optional.empty(), SUBNET_V4.violation(CidrInet4Network.parse("10.2.3.0/24")));
        assertEquals(Optional.of(Constraint.ZERO_HOST_BITS), SUBNET_V4.violation(CidrInet4Network.parse("10.2.3.1/24")));
        assertEquals(Optional.of(Constraint.WITHIN), SUBNET_V6.violation(CidrInet6Network.parse("fd00::/48")));
    }

    @Test
    void syntaxIsJudgedBeforeTheOptions() {
        assertEquals(CidrSyntaxException.Reason.PREFIX_ABOVE_WIDTH,
                assertThrows(CidrSyntaxException.class, () -> SUBNET_V4.parse("10.0.0.0/33")).reason());
        assertEquals(CidrSyntaxException.Reason.ADDRESS,
                assertThrows(CidrSyntaxException.class, () -> SUBNET_V4.parse("10.0.0/8")).reason());
    }

    @Test
    void buildRefusesIncoherentOptions() {
        assertBuildRefused("minPrefix", () -> CidrInet4Network.parser().minPrefix(-1).build());
        assertBuildRefused("maxPrefix", () -> CidrInet4Network.parser().maxPrefix(33).build());
        assertBuildRefused("maxPrefix", () -> CidrInet6Network.parser().maxPrefix(129).build());
        assertBuildRefused("minPrefix", () -> CidrInet4Network.parser().minPrefix(20).maxPrefix(10).build());
        assertEquals(OptionalInt.of(128), CidrInet6Network.parser().minPrefix(0).maxPrefix(128).build().maxPrefix());
        assertEquals(OptionalInt.of(7), CidrInet4Network.parser().minPrefix(7).maxPrefix(7).build().minPrefix());
    }

    @Test
    void anEmptyWithinAdmitsNothingAndBuildsNoParserWhereAnEmptyExcludingExcludesNothing() {
        assertBuildRefused("within is empty", () -> InternetAddress.ipv4Parser().within(List.of()).build());
        assertBuildRefused("within is empty", () -> InternetAddress.ipv6Parser().within(List.of()).build());
        assertBuildRefused("within is empty", () -> CidrInet4Network.parser().within(List.of()).build());
        assertBuildRefused("within is empty", () -> CidrInet6Network.parser().within(List.of()).build());
        assertTrue(InternetAddress.ipv4Parser().excluding(List.of()).build().isValid("10.0.0.1"));
        assertTrue(CidrInet6Network.parser().excluding(List.of()).build().isValid("2001:db8::/32"));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void buildRefusesANetworkOfTheOtherFamily() {
        CidrNetworkParser.Builder raw = CidrInet4Network.parser();
        assertBuildRefused("within", () -> raw.within(v6("::/0")).build());
        InternetAddressParser.Builder rawAddress = InternetAddress.ipv6Parser();
        assertBuildRefused("excluding", () -> rawAddress.excluding(v4("10.0.0.0/8")).build());
    }

    @Test
    void theNonThrowingFormsAgreeWithParse() {
        for (String text : TEXTS) {
            agree(text, PRIVATE_V4::parse, PRIVATE_V4::tryParse, PRIVATE_V4::isValid);
            agree(text, DOCUMENTATION_V6::parse, DOCUMENTATION_V6::tryParse, DOCUMENTATION_V6::isValid);
            agree(text, SUBNET_V4::parse, SUBNET_V4::tryParse, SUBNET_V4::isValid);
            agree(text, SUBNET_V6::parse, SUBNET_V6::tryParse, SUBNET_V6::isValid);
            agree(text, InternetAddress::parseIpv4, InternetAddress::tryParseIpv4, InternetAddress::isIpv4);
            agree(text, InternetAddress::parseIpv6, InternetAddress::tryParseIpv6, InternetAddress::isIpv6);
            agree(text, CidrInet4Network::parse, CidrInet4Network::tryParse, CidrInet4Network::isWellFormed);
            agree(text, CidrInet6Network::parse, CidrInet6Network::tryParse, CidrInet6Network::isWellFormed);
        }
    }

    private static <T> void agree(String text, Function<String, T> parse, Function<String, Optional<T>> tryParse,
            Predicate<String> isValid) {
        T parsed;
        try {
            parsed = parse.apply(text);
        } catch (InternetAddressSyntaxException | InternetAddressConstraintException | CidrSyntaxException
                 | CidrConstraintException refused) {
            parsed = null;
        }
        assertEquals(Optional.ofNullable(parsed), tryParse.apply(text), text);
        assertEquals(parsed != null, isValid.test(text), text);
    }

    private static void assertRefused(CidrNetworkParser<?> parser, String text, Constraint constraint) {
        assertEquals(constraint, assertThrows(CidrConstraintException.class, () -> parser.parse(text)).constraint(),
                text);
        assertTrue(parser.tryParse(text).isEmpty(), text);
        assertFalse(parser.isValid(text), text);
    }

    private static void assertBuildRefused(String option, Runnable build) {
        String message = assertThrows(IllegalArgumentException.class, build::run).getMessage();
        assertTrue(message.startsWith(option), message);
    }
}
