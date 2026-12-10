package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.fail;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The host name and host judgement, a refusal a value, accepts exactly what {@link LegacyHostName} -- the same rules,
 * throwing at each -- accepts, reads the same value, and refuses with the same message: over the texts
 * the other host tests use and seeded fuzzed texts assembled from the fragments a name and a host are made of.
 * Characters beyond ASCII are escapes.
 */
class HostEquivalenceTest {

    private static final String[] FRAGMENTS = {"a", "b", "z", "Z", "0", "1", "9", "-", "--", ".", "..", "_", "%",
        " ", "xn--", "XN--", "xn--bcher-kva", "xn--wca", "xn--abc", "xn--example-", "b\u00FCcher", "bu\u0308cher",
        "\u00DC", "\u00DF", "\u03C2", "\u200D", "\u200C", "\u094D", "\u0915", "\u0645\u062B\u0627\u0644", "\u05D0",
        "\u0660", "\u06F0", "\uFF45", "\u0308", "\u0378", "example", "com", "192", "0.2", "256", "1.2.3", ":", "::",
        "::1", "[", "]", "fe80", "%25eth0", "ffff", "127.0.0.1", "a".repeat(40), "a".repeat(63)};

    private static final List<String> KNOWN = List.of("Api.Example.COM", "api.example.com", "b\u00FCcher.example",
            "xn--bcher-kva.example", "XN--BCHER-KVA.Example", "\u0e15\u0e31\u0e27\u0e2d\u0e22\u0e48\u0e32\u0e07.\u0e44"
                    + "\u0e17\u0e22", "\u0645\u062B\u0627\u0644.example", "1abc.\u0645\u062B\u0627\u0644",
            "B\u00DCCHER.example", "\uFF45xample.com", "bu\u0308cher.example", "example.com.", "b%C3%BCcher.example",
            "192.0.2.1", "_dmarc.example.com", "example-.com", "ab--cd.example", "a..b", "", "a".repeat(64)
                    + ".example", "a".repeat(63) + ".example", ("a".repeat(63) + ".").repeat(3) + "a".repeat(61),
            ("a".repeat(63) + ".").repeat(3) + "a".repeat(62), "xn--abc.example", "xn--example-.example",
            "\u0915\u094D\u200D\u0937.example", "a\u200Db.example", "3com.example", "localhost", "127.0.0.1", "::1",
            "0:0:0:0:0:0:0:1", "[::1]", "::ffff:127.0.0.1", "fe80::1%eth0", "[fe80::1%25eth0]", "[::1", "1::2::3",
            "256.0.0.1", "_bad.example", "[::1]x", "::1]", "[]", "[", ".", "-");

    @Test
    void theTextsTheHostTestsUse() {
        KNOWN.forEach(HostEquivalenceTest::agree);
    }

    @Test
    void fuzzedTextsOfNameFragments() {
        Random random = new Random(1260);
        for (int n = 0; n < 100_000; n++) {
            StringBuilder text = new StringBuilder();
            int parts = 1 + random.nextInt(8);
            for (int i = 0; i < parts; i++) {
                text.append(FRAGMENTS[random.nextInt(FRAGMENTS.length)]);
                if (random.nextInt(3) == 0) {
                    text.append('.');
                }
            }
            agree(text.toString());
        }
    }

    private static void agree(String text) {
        agreeName(text);
        agreeHost(text);
    }

    private static void agreeName(String text) {
        LegacyHostName.Name expected;
        try {
            expected = LegacyHostName.parse(text);
        } catch (LegacyHostName.Refused refused) {
            HostSyntaxException thrown = refusal(text, () -> HostName.parse(text));
            assertEquals(refused.getMessage(), thrown.getMessage(), text);
            assertEquals(false, HostName.isValid(text), text);
            return;
        }
        HostName name = HostName.parse(text);
        assertEquals(List.of(expected.unicode(), expected.ascii(), expected.idn()),
                List.of(name.unicode(), name.ascii(), name.isIdn()), text);
        assertEquals(name, HostName.tryParse(text).orElseThrow(), text);
    }

    private static void agreeHost(String text) {
        Object expected;
        try {
            expected = LegacyHostName.parseHost(text);
        } catch (LegacyHostName.Refused refused) {
            HostSyntaxException thrown = refusal(text, () -> Host.parse(text));
            assertEquals(refused.getMessage(), thrown.getMessage(), text);
            assertEquals(false, Host.isValid(text), text);
            return;
        }
        Host host = Host.parse(text);
        if (expected instanceof InetAddress address) {
            assertEquals(new Host.Address(address), host, text);
        } else {
            LegacyHostName.Name name = (LegacyHostName.Name) expected;
            assertEquals(name.ascii(), assertInstanceOf(HostName.class, host, text).ascii(), text);
        }
        assertEquals(host, Host.tryParse(text).orElseThrow(), text);
    }

    private static HostSyntaxException refusal(String text, Runnable parse) {
        try {
            parse.run();
        } catch (HostSyntaxException thrown) {
            return thrown;
        }
        return fail("accepted, and the oracle refuses: " + text);
    }

    /** Every fragment once, so a failure names the smallest text. */
    @Test
    void eachFragmentAlone() {
        List<String> texts = new ArrayList<>();
        for (String fragment : FRAGMENTS) {
            texts.add(fragment);
            texts.add(fragment + ".example");
            texts.add("example." + fragment);
        }
        texts.forEach(HostEquivalenceTest::agree);
    }
}
