package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.internet.HostPortConstraintException.Constraint;
import io.ltr8.internet.HostPortSyntaxException.Reason;
import java.net.Inet6Address;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/** {@link HostPort} and {@link HostPortParser}: the host language, the port, each refusal and each option. */
class HostPortTest {

    /** A host name of 255 octets, each label within 63: refused as too long, an index naming nothing. */
    private static final String LONG_NAME = ("a".repeat(63) + ".").repeat(4) + "abc";

    @Test
    void aHostAndPortIsReadToItsHostAndNumber() {
        HostPort read = HostPort.parse("example.com:8080");
        assertEquals(HostName.parse("example.com"), read.host());
        assertEquals(OptionalInt.of(8080), read.port());
        assertEquals("example.com:8080", read.text());
        assertEquals(OptionalInt.empty(), HostPort.parse("example.com").port());
        assertEquals(HostPort.of(Host.parse("192.0.2.1"), 80), HostPort.parse("192.0.2.1:80"));
        HostPort v6 = HostPort.parse("[2001:DB8:0::1]:443");
        assertInstanceOf(Inet6Address.class, ((Host.Address) v6.host()).address());
        assertEquals("[2001:db8::1]:443", v6.text());
        assertEquals("[::1]", HostPort.parse("[::1]").toString());
        assertEquals("[::ffff:192.0.2.1]:1", HostPort.parse("[::ffff:192.0.2.1]:1").text());
    }

    @Test
    void aHostIsEqualAsHostEquatesIt() {
        assertEquals(HostPort.parse("B\u00FCcher.example:80"), HostPort.parse("xn--bcher-kva.example:80"));
        assertEquals("b\u00FCcher.example:80", HostPort.parse("xn--bcher-kva.EXAMPLE:80").text());
        assertEquals(HostPort.parse("[0:0:0:0:0:0:0:1]:5"), HostPort.parse("[::1]:5"));
        assertFalse(HostPort.parse("[::ffff:127.0.0.1]").equals(HostPort.parse("127.0.0.1")));
        assertFalse(HostPort.parse("example.com:80").equals(HostPort.parse("example.com")));
    }

    @Test
    void anEmptyPortIsNoPort() {
        assertEquals(HostPort.parse("example.com"), HostPort.parse("example.com:"));
        assertEquals(HostPort.parse("[::1]"), HostPort.parse("[::1]:"));
        assertEquals("example.com", HostPort.parse("example.com:").text());
    }

    @Test
    void aPortIsZeroTo65535AndLeadingZerosReadAsTheNumber() {
        assertEquals(OptionalInt.of(80), HostPort.parse("example.com:0080").port());
        assertEquals(OptionalInt.of(0), HostPort.parse("example.com:0").port());
        assertEquals(OptionalInt.of(65535), HostPort.parse("example.com:65535").port());
        assertEquals(OptionalInt.of(65535), HostPort.parse("example.com:0000000000000065535").port());
        assertEquals(HostPort.parse("a.example:80"), HostPort.parse("a.example:000080"));
        assertRefused("example.com:65536", Reason.PORT_RANGE, 12);
        assertRefused("example.com:99999999999999999999", Reason.PORT_RANGE, 12);
        assertThrows(IllegalArgumentException.class, () -> HostPort.of(HostName.parse("a.example"), 65536));
        assertThrows(IllegalArgumentException.class, () -> new HostPort(HostName.parse("a.example"),
                OptionalInt.of(-1)));
    }

    @Test
    void eachRefusalNamesItsReasonAndIndex() {
        assertRefused("::1", Reason.UNBRACKETED_IPV6, 1);
        assertRefused("2001:db8::1:443", Reason.UNBRACKETED_IPV6, 8);
        assertRefused("fe80::1%eth0", Reason.UNBRACKETED_IPV6, 5);
        assertRefused("example.com:80:90", Reason.UNBRACKETED_IPV6, 14);
        assertRefused("[::1", Reason.UNCLOSED_IP_LITERAL, 0);
        assertRefused("[::1]x", Reason.AFTER_IP_LITERAL, 5);
        assertRefused("[::1]]:80", Reason.AFTER_IP_LITERAL, 5);
        assertRefused("[zz]x", Reason.AFTER_IP_LITERAL, 4);
        assertRefused("example.com:8a", Reason.PORT, 13);
        assertRefused("example.com: 80", Reason.PORT, 12);
        assertRefused("example.com:+80", Reason.PORT, 12);
        assertRefused("example.com:99999x", Reason.PORT, 17);
        assertRefused("example.com:\u0663", Reason.PORT, 12);
        assertRefused("[::1]:x", Reason.PORT, 6);
    }

    @Test
    void aHostIsRefusedAsHostRefusesIt() {
        for (String text : List.of(":8080", "", "exa mple.com:1", "300.1.1.1:80", "example.com.:80", "[v1.x]:80",
                "[fe80::1%25eth0]:80", "[]", "[192.0.2.1]", "-a.example", "a_b:x", "[::1%eth0]", "B\u00DCCHER.de")) {
            HostPortSyntaxException e = assertThrows(HostPortSyntaxException.class, () -> HostPort.parse(text), text);
            assertEquals(Reason.HOST, e.reason(), text);
            HostSyntaxException cause = assertInstanceOf(HostSyntaxException.class, e.getCause(), text);
            String host = cause.text();
            assertTrue(text.startsWith(host), text);
            HostSyntaxException direct = assertThrows(HostSyntaxException.class, () -> Host.parse(host), text);
            assertEquals(direct.reason(), cause.reason(), text);
            assertEquals(direct.index(), cause.index(), text);
            assertEquals(direct.index(), e.index(), text);
            assertEquals(e.detail(), HostPortSyntaxException.detail(text, 0, text.length(), Reason.HOST, e.index()));
        }
        assertEquals(HostSyntaxException.Reason.EMPTY, ((HostSyntaxException) assertThrows(
                HostPortSyntaxException.class, () -> HostPort.parse(":8080")).getCause()).reason());
        assertEquals(HostSyntaxException.Reason.NOT_IPV6, ((HostSyntaxException) assertThrows(
                HostPortSyntaxException.class, () -> HostPort.parse("[v1.x]")).getCause()).reason());
    }

    @Test
    void aNameTooLongIsHostTooLongWithNoIndexAndTheHostsRefusalItsCause() {
        for (String text : List.of(LONG_NAME, LONG_NAME + ":1", LONG_NAME + ":")) {
            assertRefused(text, Reason.HOST_TOO_LONG, -1);
            HostPortSyntaxException e = assertThrows(HostPortSyntaxException.class, () -> HostPort.parse(text), text);
            HostSyntaxException cause = assertInstanceOf(HostSyntaxException.class, e.getCause(), text);
            assertEquals(HostSyntaxException.Reason.NAME_TOO_LONG, cause.reason(), text);
            assertEquals(LONG_NAME, cause.text(), text);
            assertEquals(e.detail(), HostPortSyntaxException.detail(text, 0, text.length(), Reason.HOST_TOO_LONG, -1));
        }
        assertRefused(LONG_NAME + ":x", Reason.HOST_TOO_LONG, -1);
        String longest = ("a".repeat(63) + ".").repeat(3) + "a".repeat(61);
        assertEquals(longest + ":1", HostPort.parse(longest + ":1").text());
        assertRefused(longest + "a:1", Reason.HOST_TOO_LONG, -1);
    }

    @Test
    void theDelimitersAreJudgedBeforeTheHostAndTheHostBeforeThePort() {
        assertRefused("a_b:1:2", Reason.UNBRACKETED_IPV6, 5);
        assertRefused("[v1.x]x", Reason.AFTER_IP_LITERAL, 6);
        assertRefused("a_b:x", Reason.HOST, 1);
        assertRefused("example.com:99999x", Reason.PORT, 17);
    }

    @Test
    void theDetailNamesTheFixAndIsRecoveredFromTheReasonAndIndex() {
        HostPortSyntaxException e = assertThrows(HostPortSyntaxException.class, () -> HostPort.parse("::1"));
        assertTrue(e.detail().contains("brackets"), e.detail());
        assertEquals("\"::1\" " + e.detail(), e.getMessage());
        assertEquals("::1", e.text());
        e = assertThrows(HostPortSyntaxException.class, () -> HostPort.parse("example.com.:80"));
        assertTrue(e.detail().startsWith("has the host \"example.com.\", which ends with a dot"), e.detail());
        assertTrue(e.detail().contains("write \"example.com\""), e.detail());
        assertEquals("has no host before its ':'", assertThrows(HostPortSyntaxException.class,
                () -> HostPort.parse(":80")).detail());
        for (String text : List.of("[::1", "[::1]x", "::1", "a:8a", "a:70000", "[v1.x]")) {
            HostPortSyntaxException refused = assertThrows(HostPortSyntaxException.class, () -> HostPort.parse(text));
            assertEquals(refused.detail(), HostPortSyntaxException.detail(new StringBuilder(text), 0, text.length(),
                    refused.reason(), refused.index()), text);
        }
        assertThrows(IllegalArgumentException.class, () -> HostPortSyntaxException.detail("a:8a", 0, 4, Reason.PORT,
                2));
        assertThrows(IllegalArgumentException.class, () -> HostPortSyntaxException.detail("a:80", 0, 4, Reason.PORT,
                3));
    }

    @Test
    void anOptionRefusesAsAConstraintInTheOrderDeclared() {
        HostPortParser ascii = HostPort.parser().allowIdn(false).build();
        assertEquals(Constraint.ALLOW_IDN, assertThrows(HostPortConstraintException.class,
                () -> ascii.parse("b\u00FCcher.example:80")).constraint());
        assertEquals(Constraint.ALLOW_IDN, assertThrows(HostPortConstraintException.class,
                () -> ascii.parse("xn--bcher-kva.example")).constraint());
        assertEquals(HostPort.parse("example.com:80"), ascii.parse("example.com:80"));

        HostPortParser ported = HostPort.parser().allowNoPort(false).build();
        for (String text : List.of("example.com", "example.com:", "[::1]", "192.0.2.1:")) {
            HostPortConstraintException e = assertThrows(HostPortConstraintException.class, () -> ported.parse(text));
            assertEquals(Constraint.ALLOW_NO_PORT, e.constraint());
            assertEquals(HostPort.parse(text), e.hostPort());
        }
        assertEquals(OptionalInt.of(0), ported.parse("example.com:0").port());

        HostPortParser bounded = HostPort.parser().allowIdn(false).minPort(1024).maxPort(2048).build();
        assertEquals(Constraint.MIN_PORT, assertThrows(HostPortConstraintException.class,
                () -> bounded.parse("a.example:80")).constraint());
        assertEquals(Constraint.MAX_PORT, assertThrows(HostPortConstraintException.class,
                () -> bounded.parse("a.example:3000")).constraint());
        assertEquals(Constraint.ALLOW_IDN, assertThrows(HostPortConstraintException.class,
                () -> bounded.parse("b\u00FCcher.example:80")).constraint());
        assertEquals(OptionalInt.of(1024), bounded.parse("a.example:1024").port());
        assertEquals(OptionalInt.of(2048), bounded.parse("[::1]:2048").port());
        assertEquals(OptionalInt.empty(), bounded.parse("a.example").port());
        assertFalse(bounded.isValid("a.example:80"));
        assertEquals(Optional.empty(), bounded.tryParse("a.example:3000"));
        assertEquals(Optional.of(Constraint.MAX_PORT), bounded.violation(HostPort.parse("a.example:3000")));
        assertEquals(Optional.empty(), bounded.violation(HostPort.parse("a.example:1500")));
        assertEquals(OptionalInt.of(1024), bounded.minPort());
        assertEquals(OptionalInt.of(2048), bounded.maxPort());
        assertFalse(bounded.allowIdn());
        assertTrue(bounded.allowNoPort());
        assertEquals(OptionalInt.empty(), HostPortParser.ANY.minPort());
        assertTrue(assertThrows(HostPortSyntaxException.class, () -> bounded.parse("a.example:x")).getMessage()
                .contains("port"));
    }

    @Test
    void buildRefusesABoundOutsideThePortsOrInverted() {
        assertTrue(assertThrows(IllegalArgumentException.class, () -> HostPort.parser().minPort(-1).build())
                .getMessage().startsWith("minPort -1"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> HostPort.parser().maxPort(65536).build())
                .getMessage().startsWith("maxPort 65536"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> HostPort.parser().minPort(2).maxPort(1)
                .build()).getMessage().startsWith("minPort 2"));
        assertEquals(OptionalInt.of(7), HostPort.parser().minPort(7).maxPort(7).build().parse("a.example:7").port());
    }

    @Test
    void theCallersFunctionsReceiveTheHostOnceAndThePort() {
        List<String> calls = new ArrayList<>();
        HostPortValue<String> value = new HostPortValue<>() {
            @Override
            public String name(CharSequence text, int from, int to, boolean idn, int port) {
                return "name " + text.subSequence(from, to) + " " + idn + " " + port;
            }

            @Override
            public String ipv4(int address, int port) {
                return "ipv4 " + Integer.toHexString(address) + " " + port;
            }

            @Override
            public String ipv6(long high, long low, int port) {
                return "ipv6 " + Long.toHexString(high) + " " + Long.toHexString(low) + " " + port;
            }
        };
        HostPortRefusal<String> refusal = (text, from, to, reason, index) -> {
            calls.add(text.subSequence(from, to) + " " + reason + " " + index);
            return null;
        };
        HostPortParser parser = HostPortParser.ANY;
        assertEquals("name xn--bcher-kva.example true 8080", parser.parse("xn--bcher-kva.example:8080", value,
                refusal));
        assertEquals("name a.example false -1", parser.parse("a.example:", value, refusal));
        assertEquals("ipv4 c0000201 -1", parser.parse("192.0.2.1", value, refusal));
        assertEquals("ipv6 20010db800000000 1 443", parser.parse("[2001:db8::1]:443", value, refusal));
        assertEquals("name a.example false 9", parser.parse("<a.example:9>", 1, 12, value, refusal));
        assertNull(parser.parse("<a.example:9x>", 1, 13, value, refusal));
        assertEquals(List.of("a.example:9x PORT 12"), calls);

        byte[] octets = "[b\u00FCcher.example:8x]".getBytes(StandardCharsets.UTF_8);
        assertNull(parser.parse(octets, 1, octets.length - 1, value, refusal));
        assertEquals("b\u00C3\u00BCcher.example:8x PORT 18", calls.get(1));
        byte[] good = "b\u00FCcher.example:80".getBytes(StandardCharsets.UTF_8);
        HostPortReader<String> reader = parser.reader(value, refusal);
        assertEquals(parser, reader.parser());
        assertEquals("name b\u00C3\u00BCcher.example true 80", reader.read(good, 0, good.length));
        assertEquals(HostPort.parse("b\u00FCcher.example:80"), parser.parse(good, 0, good.length, HostPort.value(),
                HostPortRefusal.throwing()));

        HostPortParser bounded = HostPort.parser().minPort(100).build();
        HostPortRefusal<String> constraint = new HostPortRefusal<>() {
            @Override
            public String syntax(CharSequence text, int from, int to, Reason reason, int index) {
                return "syntax";
            }

            @Override
            public String constraint(CharSequence text, int from, int to, Constraint constraint) {
                return "constraint " + constraint + " " + text.subSequence(from, to);
            }
        };
        assertEquals("constraint MIN_PORT [::1]:99", bounded.parse("[::1]:99", value, constraint));
        HostPortRefusal<String> syntaxOnly = (text, from, to, reason, index) -> "syntax";
        assertThrows(HostPortConstraintException.class, () -> bounded.parse("a.example:1", value, syntaxOnly));
    }

    @Test
    void theLibrarysValueFunctionCalledDirectlyJudgesItsRangeAgain() {
        HostPortValue<HostPort> value = HostPort.value();
        assertEquals(HostPort.parse("a.example:5"), value.name("a.example", 0, 9, false, 5));
        assertThrows(IllegalArgumentException.class, () -> value.name("a..example", 0, 10, false, 5));
        assertThrows(IllegalArgumentException.class, () -> value.name("a.example", 0, 9, true, 5));
        assertThrows(IllegalArgumentException.class, () -> value.ipv4(1, -2));
        assertEquals(HostPort.parse("[::1]"), value.ipv6(0, 1, -1));
    }

    @Test
    void theNonThrowingFormsAnswerWithoutAnException() {
        assertTrue(HostPort.isValid("example.com:443"));
        assertFalse(HostPort.isValid("::1"));
        assertEquals(Optional.of(HostPort.parse("[::1]:1")), HostPort.tryParse("[::1]:1"));
        assertEquals(Optional.empty(), HostPort.tryParse("[::1"));
        assertTrue(HostPort.isValid("x[a.example:1]", 2, 13));
        assertEquals(Optional.of(HostPort.parse("a.example:1")), HostPort.tryParse("x[a.example:1]", 2, 13));
        assertEquals(HostPort.parse("a.example:1"), HostPort.parse("x[a.example:1]", 2, 13));
    }

    /** The packed judgement {@code HostPortParser} reads a host by agrees with {@link Host}'s reading. */
    @Test
    void hostGrammarsPackedJudgementIsHostsReading() {
        for (String text : List.of("example.com", "B\u00FCcher.example", "xn--bcher-kva.example", "-bad.com", "",
                "a..b", "example.com.", "1.2.3.4", "[::1]", "::1", "fe80::1%eth0", "300.1.1.1", "[::1", "[]",
                "[v1.x]", "[::1]x", "B\u00DCCHER.example", "ex%41mple.com", "1.2.3", "a." + "b".repeat(260))) {
            long judged = HostGrammar.judge(text, 0, text.length());
            Optional<Host> host = Host.tryParse(text);
            if (judged >= 0) {
                HostSyntaxException e = assertThrows(HostSyntaxException.class, () -> Host.parse(text), text);
                assertEquals(e.reason(), HostName.REASONS[HostName.reason(judged)], text);
                assertEquals(e.index(), HostName.index(judged), text);
            } else if (judged == HostGrammar.IPV6_ADDRESS) {
                assertInstanceOf(Inet6Address.class, ((Host.Address) host.orElseThrow()).address(), text);
            } else if (HostGrammar.isIpv4(judged)) {
                assertEquals(host.orElseThrow(), HostValues.HOST.ipv4((int) judged), text);
            } else {
                assertEquals(judged == HostName.IDN, ((HostName) host.orElseThrow()).isIdn(), text);
            }
        }
    }

    @Test
    void nullIsRefusedAtEntry() {
        assertThrows(NullPointerException.class, () -> HostPort.parse(null));
        assertThrows(NullPointerException.class, () -> HostPort.of(null, 1));
        assertThrows(NullPointerException.class, () -> new HostPort(HostName.parse("a.example"), null));
        assertThrows(NullPointerException.class, () -> HostPortParser.ANY.parse("a", null,
                HostPortRefusal.throwing()));
        assertThrows(NullPointerException.class, () -> HostPortParser.ANY.reader(HostPort.value(), null));
        assertThrows(NullPointerException.class, () -> HostPortParser.ANY.violation(null));
    }

    private static void assertRefused(String text, Reason reason, int index) {
        HostPortSyntaxException e = assertThrows(HostPortSyntaxException.class, () -> HostPort.parse(text), text);
        assertEquals(reason, e.reason(), text);
        assertEquals(index, e.index(), text);
        assertFalse(HostPort.isValid(text), text);
        assertEquals(Optional.empty(), HostPort.tryParse(text), text);
        List<Object> refused = new ArrayList<>();
        HostPortParser.ANY.parse(text, HostPortParser.ADMITTED, (t, from, to, r, i) -> {
            refused.add(r);
            refused.add(i);
            return Boolean.FALSE;
        });
        assertEquals(List.of(reason, index), refused, text);
    }
}
