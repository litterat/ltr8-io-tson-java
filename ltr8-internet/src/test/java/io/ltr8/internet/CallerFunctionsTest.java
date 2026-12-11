package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * A parse with the caller's functions: with the value's own factory and the format's {@code throwing()} refusal it is
 * the parse that throws, to the exception's message; a refusal of text alone is a lambda whose constraint refusal
 * throws as {@code throwing()} does; and a function of the other family is refused where it is bound.
 * {@link AdmitOracleTest} holds what each function is handed.
 */
class CallerFunctionsTest {

    private static final InternetAddressParser<?, ?> V4 = InternetAddress.ipv4Parser()
            .within(List.of(CidrInet4Network.parse("192.0.2.0/24"))).build();
    private static final InternetAddressParser<?, ?> V6 = InternetAddress.ipv6Parser()
            .excluding(List.of(CidrInet6Network.parse("2001:db8::/32"))).build();
    private static final CidrNetworkParser<?> NET4 = CidrInet4Network.parser().maxPrefix(24).build();
    private static final CidrNetworkParser<?> NET6 = CidrInet6Network.parser().minPrefix(16).build();

    @Test
    void withTheFactoryAndTheThrowingRefusalItIsParse() {
        for (String text : List.of("192.0.2.1", "198.51.100.1", "192.0.2.256", "1.2.3")) {
            same(() -> V4.parse(text), () -> V4.parse(text, InternetAddress::inet4Address,
                    Inet4AddressRefusal.throwing()));
            same(() -> V4.parse(text), () -> V4.reader(InternetAddress::inet4Address, Inet4AddressRefusal.throwing())
                    .read(text));
        }
        for (String text : List.of("::1", "2001:db8::1", "::ffff:192.0.2.1", "1::2::3", "::g")) {
            same(() -> V6.parse(text), () -> V6.parse(text, InternetAddress::inet6Address,
                    Inet6AddressRefusal.throwing()));
            byte[] octets = text.getBytes(StandardCharsets.US_ASCII);
            same(() -> V6.parse(text), () -> V6.reader(InternetAddress::inet6Address, Inet6AddressRefusal.throwing())
                    .read(octets, 0, octets.length));
        }
        for (String text : List.of("10.0.0.0/8", "10.0.0.0/25", "10.0.0.1/8", "10.0.0.0/33", "10.0.0.0")) {
            same(() -> NET4.parse(text), () -> NET4.parse(text, CidrInet4Network::of,
                    CidrInet4NetworkRefusal.throwing()));
        }
        for (String text : List.of("2001:db8::/32", "2001::/8", "2001:db8::1/32", "::/129", "::/1/2")) {
            same(() -> NET6.parse(text), () -> NET6.parse(text, CidrInet6Network::of,
                    CidrInet6NetworkRefusal.throwing()));
        }
        for (String text : List.of("00:00:5e:00:53:01", "00-00-5E-00-53-0G", "00:00:5e:00:53")) {
            same(() -> MacAddress.parseEui48(text), () -> MacAddress.parseEui48(text, address ->
                    Networks.octets(0, address, 6), MacAddressRefusal.throwing()));
            same(() -> MacAddress.parseEui64(text + ":00:00"), () -> MacAddress.eui64Reader(address ->
                    Networks.octets(0, address, 8), MacAddressRefusal.throwing()).read(text + ":00:00"));
        }
    }

    @Test
    void aRefusalOfTextAloneIsALambdaAndItsConstraintRefusalThrowsAsThrowingDoes() {
        Inet4AddressRefusal<Object> v4 = (text, from, to, reason, index) -> reason;
        assertEquals(InternetAddressSyntaxException.Reason.LEADING_ZERO, V4.parse("01.2.3.4", address -> address,
                v4));
        same(() -> V4.parse("198.51.100.1"), () -> V4.parse("198.51.100.1", address -> address, v4));
        CidrInet6NetworkRefusal<Object> net6 = (text, from, to, reason, index) -> reason;
        same(() -> NET6.parse("2001::/8"), () -> NET6.parse("2001::/8", (high, low, prefixLength) -> high, net6));
    }

    @Test
    void aFunctionOfTheOtherFamilyIsRefusedWhereItIsBound() {
        assertThrows(IllegalArgumentException.class, () -> V4.reader((high, low) -> high,
                (text, from, to, reason, index) -> 0L));
        assertThrows(IllegalArgumentException.class, () -> V6.parse("::1", address -> address,
                (text, from, to, reason, index) -> 0));
        assertThrows(IllegalArgumentException.class, () -> NET4.reader((high, low, prefixLength) -> high,
                (text, from, to, reason, index) -> 0L));
        assertThrows(IllegalArgumentException.class, () -> NET6.parse("::/0", (address, prefixLength) -> address,
                (text, from, to, reason, index) -> 0));
    }

    @Test
    void aNullFunctionIsRefusedWhenItIsBound() {
        assertThrows(NullPointerException.class, () -> V4.reader((Inet4AddressValue<Object>) null,
                (text, from, to, reason, index) -> 0));
        assertThrows(NullPointerException.class, () -> V4.reader(address -> address, null));
        assertThrows(NullPointerException.class, () -> NET6.reader((high, low, prefixLength) -> high, null));
        assertThrows(NullPointerException.class, () -> MacAddress.eui48Reader(null,
                (text, from, to, bits, reason, index) -> 0L));
    }

    @Test
    void theThrowingRefusalIsOneInstanceForEveryValue() {
        assertSame(Inet4AddressRefusal.<String>throwing(), Inet4AddressRefusal.<Integer>throwing());
        assertSame(CidrInet6NetworkRefusal.<String>throwing(), CidrInet6NetworkRefusal.<Integer>throwing());
        assertSame(MacAddressRefusal.<String>throwing(), MacAddressRefusal.<Integer>throwing());
    }

    /** The two come to the same: an equal value, or exceptions of one type and message. */
    private static void same(Supplier<Object> expected, Supplier<Object> actual) {
        assertEquals(outcome(expected), outcome(actual));
    }

    private static String outcome(Supplier<Object> parse) {
        try {
            Object value = parse.get();
            return value instanceof byte[] octets ? "octets " + java.util.Arrays.toString(octets) : "value " + value;
        } catch (RuntimeException e) {
            return e.getClass().getSimpleName() + ": " + e.getMessage() + " cause " + (e.getCause() == null ? null
                    : e.getCause().getMessage());
        }
    }
}
