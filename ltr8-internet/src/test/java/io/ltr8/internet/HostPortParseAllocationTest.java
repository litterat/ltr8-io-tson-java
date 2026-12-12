package io.ltr8.internet;

import static io.ltr8.internet.AllocationProbe.sink;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a parse of a host and port allocates: on success, beyond the value it returns; on a refusal, by the throwing
 * form and by the forms that do not throw. The README's table states these figures, and this test holds each.
 */
class HostPortParseAllocationTest {

    private static final String NAME = "example.com:8080";
    private static final String IPV6 = "[2001:db8::1]:443";
    private static final String REFUSED = "example.com:8a";
    private static final String HOST_REFUSED = "exa mple.com:80";
    private static final String LITERAL_REFUSED = "[v1.x]:80";
    private static final byte[] BYTES = NAME.getBytes(StandardCharsets.US_ASCII);
    private static final HostPortParser BOUNDED = HostPort.parser().allowIdn(false).allowNoPort(false).minPort(1024)
            .build();
    private static final HostPortValue<Object> NOTHING = new HostPortValue<>() {
        @Override
        public Object name(CharSequence text, int from, int to, boolean idn, int port) {
            return Boolean.TRUE;
        }

        @Override
        public Object ipv4(int address, int port) {
            return Boolean.TRUE;
        }

        @Override
        public Object ipv6(long high, long low, int port) {
            return Boolean.TRUE;
        }
    };
    private static final HostPortReader<Object> READER = BOUNDED.reader(NOTHING, new HostPortRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, HostPortSyntaxException.Reason reason, int index) {
            return Boolean.FALSE;
        }

        @Override
        public Object constraint(CharSequence text, int from, int to,
                HostPortConstraintException.Constraint constraint) {
            return Boolean.FALSE;
        }
    });

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @BeforeAll
    static void theValueIsBuiltAsTheParseBuildsIt() {
        assertEquals(HostPort.parse(NAME), name());
        assertEquals(HostPort.parse(IPV6), ipv6());
    }

    private static HostPort name() {
        return HostPort.build(HostName.build(NAME, 0, 11, false), 8080);
    }

    private static HostPort ipv6() {
        return HostPort.build(HostValues.HOST.ipv6(0x20010db800000000L, 1), 443);
    }

    @Test
    void hostPort() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("HostPort");
        ledger.noneBeyond("HostPort.parse \"" + NAME + "\"", () -> sink = HostPort.parse(NAME), () -> sink = name());
        ledger.noneBeyond("HostPort.parse \"" + IPV6 + "\"", () -> sink = HostPort.parse(IPV6), () -> sink = ipv6());
        ledger.beyondAtMost("HostPort.tryParse \"" + NAME + "\"", () -> sink = HostPort.tryParse(NAME),
                () -> sink = name(), 20);
        ledger.beyondAtMost("HostPort.tryParse \"" + IPV6 + "\"", () -> sink = HostPort.tryParse(IPV6),
                () -> sink = ipv6(), 20);
        ledger.none("HostPort.isValid \"" + NAME + "\"", () -> sink = HostPort.isValid(NAME));
        ledger.none("HostPort.isValid \"" + IPV6 + "\"", () -> sink = HostPort.isValid(IPV6));
        ledger.throwsAtMost("HostPort.parse refused \"" + REFUSED + "\"", HostPortSyntaxException.class,
                () -> sink = HostPort.parse(REFUSED), 4100);
        ledger.throwsAtMost("HostPort.parse refused \"" + HOST_REFUSED + "\"", HostPortSyntaxException.class,
                () -> sink = HostPort.parse(HOST_REFUSED), 8890);
        ledger.none("HostPort.tryParse refused \"" + REFUSED + "\"", () -> sink = HostPort.tryParse(REFUSED));
        ledger.none("HostPort.isValid refused \"" + HOST_REFUSED + "\"", () -> sink = HostPort.isValid(HOST_REFUSED));
        ledger.none("HostPort.isValid refused \"" + LITERAL_REFUSED + "\"",
                () -> sink = HostPort.isValid(LITERAL_REFUSED));
        ledger.none("a bounded parser's reader, .read", () -> sink = READER.read(NAME));
        ledger.none("a bounded parser's reader, .read \"" + IPV6 + "\"", () -> sink = READER.read(IPV6));
        ledger.none("a bounded parser's reader, .read refused by an option", () -> sink = READER.read("a.example:80"));
        ledger.none("a bounded parser's reader, .read refused \"" + LITERAL_REFUSED + "\"",
                () -> sink = READER.read(LITERAL_REFUSED));
        ledger.atMost("a bounded parser's reader, .read of octets", () -> sink = READER.read(BYTES, 0, BYTES.length),
                20);
    }
}
