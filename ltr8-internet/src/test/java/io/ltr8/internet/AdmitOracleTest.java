package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import java.net.InetAddress;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Every read agrees with the scan of one character at a time that judges every refusal: the same value as numbers,
 * the same refusal with the same reason, index, sequence and range, and the same constraint as the networks' own
 * containment gives, over valid texts, every single-character change of them, texts of the wrong length, random texts
 * near the form, ranges inside larger buffers, and every kind of input. Octets are held against the scan of the same
 * octets read as Latin-1, where each is a character at its own index, and against the scan of the characters they
 * encode, whose verdict and reason are the same and whose index moves only by what the text before the range encodes
 * to.
 */
class AdmitOracleTest {

    /** Characters other than ASCII, some with a digit, a separator or a hexadecimal digit in their low bits. */
    private static final String OTHERS = "\u00B0\u00AE\u00BA\u00E1\u0130\u0131\u0141\u012E\u012F\u2010\u2011\uFF10"
            + "\uFF41\uFF1A\u0660\uD835\uDFCF\u00E9\uFFFF";

    /** Text before the range and after it: characters that would continue a form, and ones not ASCII. */
    private static final List<List<String>> PADDING = List.of(List.of("", ""), List.of("1", "1"),
            List.of("a:", ":f"), List.of("\u00E9", "\u00E9"), List.of("[", "/8]"), List.of("-", "-0"));

    private static final List<InternetAddressParser<?, ?>> V4_PARSERS = List.of(InternetAddressParser.IPV4,
            InternetAddress.ipv4Parser().within(List.of(CidrInet4Network.parse("192.0.2.0/24"),
                    CidrInet4Network.parse("10.0.0.0/8"))).excluding(List.of(CidrInet4Network.parse("10.128.0.0/9"),
                    CidrInet4Network.parse("192.0.2.7/32"))).build());
    private static final List<InternetAddressParser<?, ?>> V6_PARSERS = List.of(InternetAddressParser.IPV6,
            InternetAddress.ipv6Parser().within(List.of(CidrInet6Network.parse("2001:db8::/32"),
                    CidrInet6Network.parse("::/96"))).excluding(List.of(CidrInet6Network.parse("2001:db8:8000::/33"),
                    CidrInet6Network.parse("::1/128"))).build());
    private static final List<CidrNetworkParser<?>> NET4_PARSERS = List.of(CidrNetworkParser.IPV4,
            CidrNetworkParser.WELL_FORMED_IPV4, CidrInet4Network.parser().minPrefix(4).maxPrefix(28)
                    .within(List.of(CidrInet4Network.parse("10.0.0.0/8"), CidrInet4Network.parse("128.0.0.0/1")))
                    .excluding(List.of(CidrInet4Network.parse("10.16.0.0/12"))).build());
    private static final List<CidrNetworkParser<?>> NET6_PARSERS = List.of(CidrNetworkParser.IPV6,
            CidrNetworkParser.WELL_FORMED_IPV6, CidrInet6Network.parser().minPrefix(16).maxPrefix(120)
                    .within(List.of(CidrInet6Network.parse("2001:db8::/32"), CidrInet6Network.parse("8000::/1")))
                    .excluding(List.of(CidrInet6Network.parse("2001:db8:ff00::/40"))).build());

    @Test
    void ipv4() {
        Random random = new Random(3986);
        List<String> valid = new ArrayList<>(List.of("0.0.0.0", "255.255.255.255", "192.0.2.7", "10.200.3.4",
                "9.99.100.249"));
        for (int i = 0; i < 6; i++) {
            valid.add((random.nextInt(256)) + "." + random.nextInt(256) + "." + random.nextInt(256) + "."
                    + random.nextInt(256));
        }
        every(valid, random, "0123456789.:/ a", text -> {
            for (InternetAddressParser<?, ?> parser : V4_PARSERS) {
                for (List<String> padding : PADDING) {
                    agree(text, padding, sequence -> ipv4Judge(parser, sequence),
                            (input, from, to, recording) -> input instanceof byte[] octets
                                    ? parser.parse(octets, from, to, (Inet4AddressValue<String>) recording, recording)
                                    : parser.parse((CharSequence) input, from, to,
                                            (Inet4AddressValue<String>) recording, recording),
                            whole -> outcome(() -> {
                                byte[] octets = parser.parse(whole).getAddress();
                                return "value " + (int) Networks.low(octets);
                            }), (sequence, from, to) -> parser.isValid(sequence, from, to));
                }
            }
        });
    }

    @Test
    void ipv6() {
        Random random = new Random(4291);
        List<String> valid = new ArrayList<>(List.of("::", "::1", "1::", "2001:db8::7", "::ffff:192.0.2.7",
                "1:2:3:4:5:6:7:8", "1:2:3:4:5:6:1.2.3.4", "::1.2.3.4", "1::2:3:4:5:6:7", "ABCD:EF01::2345:6789",
                "fe80:0000:0000:0000:0204:61ff:fe9d:f156", "2001:DB8:0:0:8:800:200C:417A", "8000::"));
        for (int i = 0; i < 6; i++) {
            byte[] octets = new byte[16];
            random.nextBytes(octets);
            for (int g = random.nextInt(8), end = Math.min(8, g + random.nextInt(6)); g < end; g++) {
                octets[2 * g] = 0;
                octets[2 * g + 1] = 0;
            }
            valid.add(InternetAddress.ipv6Text(octets));
        }
        every(valid, random, "0123456789abcdefABCDEF:.:/ g", text -> {
            for (InternetAddressParser<?, ?> parser : V6_PARSERS) {
                for (List<String> padding : PADDING) {
                    agree(text, padding, sequence -> ipv6Judge(parser, sequence),
                            (input, from, to, recording) -> input instanceof byte[] octets
                                    ? parser.parse(octets, from, to, (Inet6AddressValue<String>) recording, recording)
                                    : parser.parse((CharSequence) input, from, to,
                                            (Inet6AddressValue<String>) recording, recording),
                            whole -> outcome(() -> {
                                byte[] octets = parser.parse(whole).getAddress();
                                return "value " + Networks.high(octets) + " " + Networks.low(octets);
                            }), (sequence, from, to) -> parser.isValid(sequence, from, to));
                }
            }
        });
    }

    @Test
    void cidr() {
        Random random = new Random(4632);
        List<String> valid4 = new ArrayList<>(List.of("0.0.0.0/0", "10.0.0.0/8", "10.16.0.0/12", "10.1.2.3/32",
                "192.0.2.128/25", "128.0.0.0/1", "10.0.0.0/08"));
        List<String> valid6 = new ArrayList<>(List.of("::/0", "2001:db8::/32", "2001:db8:ff00::/40", "::1/128",
                "2001:db8::1/64", "8000::/1", "::ffff:10.0.0.0/104", "1:2:3:4:5:6:7:8/127"));
        for (int i = 0; i < 4; i++) {
            valid4.add(random.nextInt(256) + "." + random.nextInt(256) + ".0.0/" + random.nextInt(33));
            byte[] octets = new byte[16];
            random.nextBytes(octets);
            valid6.add(InternetAddress.ipv6Text(octets) + "/" + random.nextInt(129));
        }
        every(valid4, random, "0123456789./:a ", text -> {
            for (CidrNetworkParser<?> parser : NET4_PARSERS) {
                for (List<String> padding : PADDING) {
                    agree(text, padding, sequence -> cidrJudge(parser, AddressFamily.IPV4, sequence),
                            (input, from, to, recording) -> input instanceof byte[] octets
                                    ? parser.parse(octets, from, to, (CidrInet4NetworkValue<String>) recording,
                                            recording)
                                    : parser.parse((CharSequence) input, from, to,
                                            (CidrInet4NetworkValue<String>) recording, recording),
                            whole -> outcome(() -> {
                                CidrNetwork network = parser.parse(whole);
                                return "value " + (int) Networks.low(network.prefix()) + " " + network.prefixLength();
                            }), (sequence, from, to) -> parser.isValid(sequence, from, to));
                }
            }
        });
        every(valid6, random, "0123456789abcdef:./ g", text -> {
            for (CidrNetworkParser<?> parser : NET6_PARSERS) {
                for (List<String> padding : PADDING) {
                    agree(text, padding, sequence -> cidrJudge(parser, AddressFamily.IPV6, sequence),
                            (input, from, to, recording) -> input instanceof byte[] octets
                                    ? parser.parse(octets, from, to, (CidrInet6NetworkValue<String>) recording,
                                            recording)
                                    : parser.parse((CharSequence) input, from, to,
                                            (CidrInet6NetworkValue<String>) recording, recording),
                            whole -> outcome(() -> {
                                CidrNetwork network = parser.parse(whole);
                                return "value " + Networks.high(network.prefix()) + " "
                                        + Networks.low(network.prefix()) + " " + network.prefixLength();
                            }), (sequence, from, to) -> parser.isValid(sequence, from, to));
                }
            }
        });
    }

    @Test
    void eui() {
        Random random = new Random(9542);
        for (int octets : new int[] {6, 8}) {
            List<String> valid = new ArrayList<>(List.of(octets == 6 ? "00:00:5e:00:53:01" : "02-00-5E-10-00-00-00-01",
                    octets == 6 ? "FF-FF-FF-FF-FF-FF" : "ff:ff:ff:ff:ff:ff:ff:ff"));
            for (int i = 0; i < 6; i++) {
                byte[] bytes = new byte[octets];
                random.nextBytes(bytes);
                String text = HexFormat.ofDelimiter(i % 2 == 0 ? ":" : "-").formatHex(bytes);
                valid.add(i % 3 == 0 ? text.toUpperCase() : text);
            }
            every(valid, random, "0123456789abcdefABCDEF:-- g", text -> {
                for (List<String> padding : PADDING) {
                    agree(text, padding, sequence -> macJudge(octets, sequence),
                            (input, from, to, recording) -> input instanceof byte[] bytes
                                    ? octets == 6 ? MacAddress.parseEui48(bytes, from, to, recording, recording)
                                            : MacAddress.parseEui64(bytes, from, to, recording, recording)
                                    : octets == 6 ? MacAddress.parseEui48((CharSequence) input, from, to, recording,
                                            recording)
                                            : MacAddress.parseEui64((CharSequence) input, from, to, recording,
                                                    recording),
                            whole -> outcome(() -> "value " + number(octets == 6
                                    ? MacAddress.parseEui48(whole) : MacAddress.parseEui64(whole)))
                                    .replace("syntax ", "syntax " + octets * 8 + " "),
                            (sequence, from, to) -> octets == 6 ? MacAddress.isEui48(sequence, from, to)
                                    : MacAddress.isEui64(sequence, from, to));
                }
            });
        }
    }

    /** Valid texts, every single-character change, wrong lengths, and random texts near them. */
    private static void every(List<String> valid, Random random, String alphabet, java.util.function.Consumer<String>
            check) {
        for (String text : valid) {
            check.accept(text);
            for (int at = 0; at < text.length(); at++) {
                for (char c = 0; c < 0x80; c++) {
                    check.accept(text.substring(0, at) + c + text.substring(at + 1));
                }
                for (int i = 0; i < OTHERS.length(); i++) {
                    check.accept(text.substring(0, at) + OTHERS.charAt(i) + text.substring(at + 1));
                }
                check.accept(text.substring(0, at) + text.substring(at + 1));
                for (String inserted : List.of("0", "1", "f", ":", ".", "-", "/", "::", " ", "\u00E9")) {
                    check.accept(text.substring(0, at) + inserted + text.substring(at));
                }
                check.accept(text.substring(0, at));
                check.accept(text.substring(at));
            }
            for (String extra : List.of("0", ":", ".", "/", "-", " ", "::", "\u00E9", "%eth0", "/24")) {
                check.accept(text + extra);
                check.accept(extra + text);
            }
        }
        for (int n = 0; n < 4_000; n++) {
            StringBuilder text = new StringBuilder(valid.get(random.nextInt(valid.size())));
            for (int changes = 1 + random.nextInt(3); changes > 0 && text.length() > 0; changes--) {
                int at = random.nextInt(text.length());
                char c = alphabet.charAt(random.nextInt(alphabet.length()));
                switch (random.nextInt(3)) {
                    case 0 -> text.setCharAt(at, c);
                    case 1 -> text.insert(at, c);
                    default -> text.deleteCharAt(at);
                }
            }
            check.accept(text.toString());
        }
    }

    interface Read {
        String apply(Object input, int from, int to, Recording recording);
    }

    interface Test3 {
        boolean apply(CharSequence text, int from, int to);
    }

    /** Holds the read to the judge for {@code text} in one padding, over every kind of input. */
    private static void agree(String text, List<String> padding, Function<Ranged, String> judge, Read read,
            Function<String, String> throwing, Test3 isValid) {
        String buffer = padding.get(0) + text + padding.get(1);
        int from = padding.get(0).length();
        int to = from + text.length();
        String expected = judge.apply(new Ranged(buffer, from, to));
        Supplier<String> where = () -> "\"" + text + "\" in \"" + buffer + "\"";
        for (CharSequence sequence : List.of(buffer, new StringBuilder(buffer),
                CharBuffer.wrap(buffer.toCharArray()))) {
            Recording recording = new Recording(sequence, from, to);
            assertEquals(expected, read.apply(sequence, from, to, recording),
                    () -> where.get() + " as " + sequence.getClass().getSimpleName());
        }
        assertEquals(expected.startsWith("value"), isValid.apply(buffer, from, to), where);
        if (from == 0 && to == buffer.length()) {
            assertEquals(expected, throwing.apply(buffer), where);
        }
        for (Charset charset : List.of(StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1)) {
            if (!charset.newEncoder().canEncode(buffer)) {
                continue;
            }
            byte[] octets = buffer.getBytes(charset);
            int octetFrom = padding.get(0).getBytes(charset).length;
            int octetTo = octetFrom + text.getBytes(charset).length;
            String expectedOfOctets = judge.apply(new Ranged(new String(octets, StandardCharsets.ISO_8859_1),
                    octetFrom, octetTo));
            Recording recording = new Recording(octets, octetFrom, octetTo);
            assertEquals(expectedOfOctets, read.apply(octets, octetFrom, octetTo, recording), where);
            assertEquals(octetIndexed(expected, buffer, charset), expectedOfOctets, where);
        }
    }

    record Ranged(String text, int from, int to) {
    }

    /** A syntax refusal's index as the octets count it: the characters before it, encoded. */
    private static String octetIndexed(String outcome, String buffer, Charset charset) {
        if (!outcome.startsWith("syntax")) {
            return outcome;
        }
        int at = outcome.lastIndexOf(' ');
        int index = Integer.parseInt(outcome.substring(at + 1));
        return outcome.substring(0, at + 1) + buffer.substring(0, index).getBytes(charset).length;
    }

    private static String outcome(Supplier<String> parse) {
        try {
            return parse.get();
        } catch (InternetAddressSyntaxException e) {
            return "syntax " + e.reason() + " at " + e.index();
        } catch (CidrSyntaxException e) {
            return "syntax " + e.reason() + " at " + e.index();
        } catch (MacAddressSyntaxException e) {
            return "syntax " + e.reason() + " at " + e.index();
        } catch (InternetAddressConstraintException e) {
            byte[] octets = e.address().getAddress();
            return "constraint " + e.constraint() + " " + (octets.length == 4 ? "" + (int) Networks.low(octets)
                    : Networks.high(octets) + " " + Networks.low(octets));
        } catch (CidrConstraintException e) {
            byte[] octets = e.network().prefix();
            return "constraint " + e.constraint() + " " + (octets.length == 4 ? "" + (int) Networks.low(octets)
                    : Networks.high(octets) + " " + Networks.low(octets)) + " " + e.network().prefixLength();
        }
    }

    private static long number(byte[] octets) {
        long number = 0;
        for (byte octet : octets) {
            number = number << 8 | octet & 0xFF;
        }
        return number;
    }

    /** The scan's verdict, and for an address it accepts, the constraint the networks' own containment gives. */
    private static String ipv4Judge(InternetAddressParser<?, ?> parser, Ranged ranged) {
        byte[] octets = new byte[4];
        long scanned = AddressGrammar.ipv4(ranged.text, ranged.from, ranged.to, octets, 0);
        if (scanned != AddressGrammar.ACCEPTED) {
            return "syntax " + InternetAddressSyntaxException.Reason.values()[AddressGrammar.reason(scanned)] + " at "
                    + AddressGrammar.index(scanned);
        }
        String constraint = constraint(parser, octets);
        return (constraint == null ? "value " : "constraint " + constraint + " ") + (int) Networks.low(octets);
    }

    private static String ipv6Judge(InternetAddressParser<?, ?> parser, Ranged ranged) {
        byte[] octets = new byte[16];
        long scanned = AddressGrammar.ipv6(ranged.text, ranged.from, ranged.to, octets);
        if (scanned != AddressGrammar.ACCEPTED) {
            return "syntax " + InternetAddressSyntaxException.Reason.values()[AddressGrammar.reason(scanned)] + " at "
                    + AddressGrammar.index(scanned);
        }
        String constraint = constraint(parser, octets);
        return (constraint == null ? "value " : "constraint " + constraint + " ") + Networks.high(octets) + " "
                + Networks.low(octets);
    }

    private static String constraint(InternetAddressParser<?, ?> parser, byte[] octets) {
        if (!parser.within().isEmpty() && parser.within().stream().noneMatch(n -> n.contains(octets))) {
            return "WITHIN";
        }
        return parser.excluding().stream().anyMatch(n -> n.contains(octets)) ? "EXCLUDING" : null;
    }

    private static String cidrJudge(CidrNetworkParser<?> parser, AddressFamily family, Ranged ranged) {
        long scanned = AddressGrammar.cidr(ranged.text, ranged.from, ranged.to, family);
        if (scanned < 0) {
            return "syntax " + AddressGrammar.cidrReason(scanned) + " at " + AddressGrammar.index(scanned);
        }
        byte[] octets = new byte[family.octets];
        family.scan(ranged.text, ranged.from, AddressGrammar.slash(ranged.text, ranged.from, ranged.to), octets);
        CidrNetwork network = CidrNetwork.of(octets, (int) scanned);
        String constraint = parser == CidrNetworkParser.WELL_FORMED_IPV4 || parser == CidrNetworkParser.WELL_FORMED_IPV6
                ? null : constraint(parser, network);
        return (constraint == null ? "value " : "constraint " + constraint + " ") + (family == AddressFamily.IPV4
                ? "" + (int) Networks.low(octets) : Networks.high(octets) + " " + Networks.low(octets)) + " "
                + scanned;
    }

    private static String constraint(CidrNetworkParser<?> parser, CidrNetwork network) {
        if (!network.hostBitsAreZero()) {
            return "ZERO_HOST_BITS";
        }
        if (parser.minPrefix().isPresent() && network.prefixLength() < parser.minPrefix().getAsInt()) {
            return "MIN_PREFIX";
        }
        if (parser.maxPrefix().isPresent() && network.prefixLength() > parser.maxPrefix().getAsInt()) {
            return "MAX_PREFIX";
        }
        if (!parser.within().isEmpty() && parser.within().stream().noneMatch(n -> n.contains(network))) {
            return "WITHIN";
        }
        return parser.excluding().stream().anyMatch(n -> n.overlaps(network)) ? "EXCLUDING" : null;
    }

    private static String macJudge(int octets, Ranged ranged) {
        long scanned = MacAddress.scan(ranged.text, ranged.from, ranged.to, octets);
        if (scanned != -1L) {
            return "syntax " + octets * 8 + " " + MacAddressSyntaxException.Reason.values()[(int) (scanned >>> 32)]
                    + " at " + (int) scanned;
        }
        String digits = ranged.text.substring(ranged.from, ranged.to).replace(":", "").replace("-", "");
        return "value " + HexFormat.fromHexDigitsToLong(digits);
    }

    /**
     * Every function, answering in words what each was given, and failing the test unless a refusal is handed the
     * caller's own sequence and range, or for octets a sequence whose every character is the octet of its value.
     */
    record Recording(Object expected, int from, int to) implements Inet4AddressValue<String>,
            Inet6AddressValue<String>, Inet4AddressRefusal<String>, Inet6AddressRefusal<String>,
            CidrInet4NetworkValue<String>, CidrInet6NetworkValue<String>, CidrInet4NetworkRefusal<String>,
            CidrInet6NetworkRefusal<String>, MacAddressValue<String>, MacAddressRefusal<String> {

        @Override
        public String of(int address) {
            return "value " + address;
        }

        @Override
        public String of(long high, long low) {
            return "value " + high + " " + low;
        }

        @Override
        public String of(int address, int prefixLength) {
            return "value " + address + " " + prefixLength;
        }

        @Override
        public String of(long high, long low, int prefixLength) {
            return "value " + high + " " + low + " " + prefixLength;
        }

        @Override
        public String of(long address) {
            return "value " + address;
        }

        @Override
        public String syntax(CharSequence text, int from, int to, InternetAddressSyntaxException.Reason reason,
                int index) {
            check(text, from, to);
            return "syntax " + reason + " at " + index;
        }

        @Override
        public String syntax(CharSequence text, int from, int to, CidrSyntaxException.Reason reason, int index) {
            check(text, from, to);
            return "syntax " + reason + " at " + index;
        }

        @Override
        public String syntax(CharSequence text, int from, int to, int bits, MacAddressSyntaxException.Reason reason,
                int index) {
            check(text, from, to);
            return "syntax " + bits + " " + reason + " at " + index;
        }

        @Override
        public String constraint(CharSequence text, int from, int to,
                InternetAddressConstraintException.Constraint constraint, int address) {
            check(text, from, to);
            return "constraint " + constraint + " " + address;
        }

        @Override
        public String constraint(CharSequence text, int from, int to,
                InternetAddressConstraintException.Constraint constraint, long high, long low) {
            check(text, from, to);
            return "constraint " + constraint + " " + high + " " + low;
        }

        @Override
        public String constraint(CharSequence text, int from, int to, CidrConstraintException.Constraint constraint,
                int address, int prefixLength) {
            check(text, from, to);
            return "constraint " + constraint + " " + address + " " + prefixLength;
        }

        @Override
        public String constraint(CharSequence text, int from, int to, CidrConstraintException.Constraint constraint,
                long high, long low, int prefixLength) {
            check(text, from, to);
            return "constraint " + constraint + " " + high + " " + low + " " + prefixLength;
        }

        private void check(CharSequence text, int from, int to) {
            if (from != this.from || to != this.to) {
                fail("the refusal was handed [" + from + ", " + to + ")");
            }
            if (expected instanceof byte[] octets) {
                assertEquals(octets.length, text.length());
                for (int i = 0; i < octets.length; i++) {
                    if (text.charAt(i) != (char) (octets[i] & 0xFF)) {
                        fail("the refusal's sequence holds another character at " + i);
                    }
                }
            } else if (text != expected) {
                fail("the refusal was handed another sequence");
            }
        }
    }
}
