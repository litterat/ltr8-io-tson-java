package io.ltr8.bytes;

import io.ltr8.bytes.BytesSyntaxException.Reason;
import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Format;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The hub's conformance suite ({@code ltr8-bytes/conformance/cases/}), every case judged through each entry point of
 * {@link BytesEncoding} and {@link BytesParser}: whole and over a range, as a {@code String}, which base64 of 24
 * characters or more hands to {@code java.util.Base64}, and as a {@code CharBuffer}, which the library always scans;
 * through the caller's refusal function; and as octets where the text is ASCII.
 *
 * <p>The hub's formats read no octets, so its README says nothing of a length counted in octets; the library's octet
 * read counts its length in octets, and an ASCII text is the one whose octets and characters are the same count.
 */
class HubVectorsTest {

    private static final Set<String> LENGTHS = Set.of("length", "min_length", "max_length");
    private static final Map<String, Format> FORMATS = Map.of(
            "base64", format("LENGTH", "CHARACTER", "PADDING", "TRAILING"),
            "base64url", format("LENGTH", "CHARACTER", "PADDING", "TRAILING"),
            "base32", format("LENGTH", "CHARACTER", "PADDING"),
            "base16", format("LENGTH", "CHARACTER"));

    // Text about a range, so that a refusal's index is seen to count from the start of the caller's buffer.
    private static final String BEFORE = "xyz";
    private static final String AFTER = "TWFu";

    private static Format format(String... reasons) {
        Map<String, Boolean> indexed = new HashMap<>();
        for (String reason : reasons) {
            indexed.put(reason, !reason.equals("LENGTH"));
        }
        return new Format(LENGTHS, indexed, LENGTHS);
    }

    @TestFactory
    List<DynamicTest> everyCaseOfTheHubsSuiteHolds() {
        return HubSuite.tests("ltr8-bytes", FORMATS, Set.of(), HubVectorsTest::judge);
    }

    private static List<String> judge(Case c) {
        BytesEncoding encoding = BytesEncoding.valueOf(c.format().toUpperCase(Locale.ROOT));
        BytesParser.Builder builder = encoding.parser();
        if (c.option("length") != null) {
            builder.length(HubSuite.longValue(c.option("length")));
        }
        if (c.option("min_length") != null) {
            builder.minLength(HubSuite.longValue(c.option("min_length")));
        }
        if (c.option("max_length") != null) {
            builder.maxLength(HubSuite.longValue(c.option("max_length")));
        }
        BytesParser parser;
        try {
            parser = builder.build();
        } catch (IllegalArgumentException e) {
            return c.refused() != null && c.refused().options() ? List.of()
                    : List.of("building the parser was refused: " + e.getMessage());
        }
        if (c.refused() != null && c.refused().options()) {
            return List.of("the parser was built, and the case refuses its options");
        }
        List<String> differences = new ArrayList<>();
        if (c.value() != null) {
            byte[] octets = HexFormat.of().parseHex((String) c.value());
            written(encoding, octets, c.written(), differences);
            return differences;
        }
        String text = c.input();
        String buffer = BEFORE + text + AFTER;
        int from = BEFORE.length();
        int to = from + text.length();
        List<Read> reads = new ArrayList<>(List.of(
                new Read("parser.parse(String)", true, () -> parser.parse(text), 0),
                new Read("parser.parse(CharBuffer)", false, () -> parser.parse(CharBuffer.wrap(text)), 0),
                new Read("parser.parse(String, from, to)", true, () -> parser.parse(buffer, from, to), from),
                new Read("parser.parse(CharBuffer, from, to)", false,
                        () -> parser.parse(CharBuffer.wrap(buffer), from, to), from)));
        if (c.options() == null) {
            reads.add(new Read("encoding.parse(String)", true, () -> encoding.parse(text), 0));
            reads.add(new Read("encoding.parse(StringBuilder)", true,
                    () -> encoding.parse(new StringBuilder(text)), 0));
            reads.add(new Read("encoding.parse(CharBuffer, from, to)", false,
                    () -> encoding.parse(CharBuffer.wrap(buffer), from, to), from));
        }
        boolean ascii = text.chars().allMatch(ch -> ch < 0x80);
        byte[] octetBuffer = buffer.getBytes(StandardCharsets.US_ASCII);
        if (ascii) {
            reads.add(new Read("parser.parse(byte[], from, to)", true,
                    () -> parser.parse(octetBuffer, from, to), from));
        }
        for (Read read : reads) {
            read.judge(c, text, encoding, differences);
        }
        refusing("parser.parse(String, from, to, destination, offset, refusal)", c, encoding, text, from,
                (destination, refusal) -> parser.parse(buffer, from, to, destination, 1, refusal), differences);
        if (ascii) {
            refusing("parser.parse(byte[], from, to, destination, offset, refusal)", c, encoding, text, from,
                    (destination, refusal) -> parser.parse(octetBuffer, from, to, destination, 1, refusal),
                    differences);
        }
        boolean accepts = c.accepted() != null;
        quiet("parser.tryParse", parser.tryParse(text), accepts, c, differences);
        quiet("parser.tryParse(from, to)", parser.tryParse(buffer, from, to), accepts, c, differences);
        same("parser.isValid", parser.isValid(text), accepts, differences);
        same("parser.isValid(from, to)", parser.isValid(buffer, from, to), accepts, differences);
        if (ascii) {
            quiet("parser.tryParse(byte[], from, to)", parser.tryParse(octetBuffer, from, to), accepts, c,
                    differences);
            same("parser.isValid(byte[], from, to)", parser.isValid(octetBuffer, from, to), accepts, differences);
        }
        if (c.options() == null) {
            quiet("encoding.tryParse", encoding.tryParse(text), accepts, c, differences);
            same("encoding.isValid", encoding.isValid(text), accepts, differences);
            same("encoding.isValid(from, to)", encoding.isValid(buffer, from, to), accepts, differences);
        }
        if (accepts) {
            byte[] read = HexFormat.of().parseHex((String) c.accepted());
            if (parser.violation(read).isPresent()) {
                differences.add("parser.violation answered " + parser.violation(read).get());
            }
            written(encoding, read, c.written(), differences);
        } else if (c.refused().constraint() != null) {
            Optional<BytesConstraintException.Constraint> broken = parser.violation(encoding.parse(text));
            if (broken.map(b -> !names(b, c.refused().constraint())).orElse(true)) {
                differences.add(HubSuite.differs("parser.violation", c.refused().constraint(), broken));
            }
        }
        return differences;
    }

    /** A read into the caller's array that answers a refusal through the caller's function. */
    @FunctionalInterface
    private interface Into {
        int parse(byte[] destination, BytesRefusal refusal);
    }

    /**
     * Asks {@code into} with a refusal function that records what it is handed, and holds the record to the case: the
     * reason and index a syntax refusal names, counted from the start of the caller's text, or the option broken.
     */
    private static void refusing(String name, Case c, BytesEncoding encoding, String text, int offset, Into into,
                                 List<String> differences) {
        String[] answered = {null};
        BytesRefusal refusal = new BytesRefusal() {
            @Override
            public int syntax(CharSequence buffer, int from, int to, BytesEncoding read, Reason reason,
                              int index) {
                answered[0] = reason + (index < 0 ? "" : " at " + Case.codePoints(text, index - offset));
                return -1;
            }

            @Override
            public int constraint(CharSequence buffer, int from, int to, BytesConstraintException.Constraint broken,
                                  int count, long limit) {
                answered[0] = "the constraint " + broken.name();
                return -1;
            }
        };
        byte[] destination = new byte[text.length() + 2];
        int end;
        try {
            end = into.parse(destination, refusal);
        } catch (RuntimeException e) {
            differences.add(name + " raised " + e + ", expected " + answer(c));
            return;
        }
        if (c.accepted() != null) {
            String read = end < 0 ? null : HexFormat.of().formatHex(destination, 1, end);
            if (answered[0] != null || !c.accepted().equals(read)) {
                differences.add(name + " answered " + (answered[0] != null ? answered[0] : read) + ", expected "
                        + answer(c));
            }
            return;
        }
        HubSuite.Refusal expected = c.refused();
        String wanted = expected.constraint() != null ? "the constraint " + expected.constraint().toUpperCase(Locale.ROOT)
                : expected.reason() + (expected.index() == null ? "" : " at " + expected.index());
        // The README's allowance: a text the JDK's decoder judged is refused for DECODER, naming no position.
        boolean decoder = Reason.DECODER.name().equals(answered[0]) && encoding.quantum == 4 && text.length() >= 24;
        if (end != -1 || answered[0] == null || !answered[0].equals(wanted) && !decoder) {
            differences.add(name + " answered " + (answered[0] != null ? answered[0] : "the end " + end)
                    + ", expected " + answer(c));
        }
    }

    /** One raising entry point, and whether it may hand the text to {@code java.util.Base64}. */
    private record Read(String name, boolean mayDecode, Supplier<byte[]> call, int offset) {

        void judge(Case c, String text, BytesEncoding encoding, List<String> differences) {
            byte[] octets;
            try {
                octets = call.get();
            } catch (BytesSyntaxException e) {
                refusal(c, text, encoding, e, differences);
                return;
            } catch (BytesConstraintException e) {
                if (c.refused() == null || c.refused().constraint() == null
                        || !names(e.constraint(), c.refused().constraint())) {
                    differences.add(name + " refused the constraint " + e.constraint() + ", expected " + answer(c));
                }
                return;
            } catch (RuntimeException e) {
                differences.add(name + " raised " + e + ", expected " + answer(c));
                return;
            }
            if (c.accepted() == null) {
                differences.add(name + " accepted " + HubSuite.describe(octets) + ", expected " + answer(c));
            } else if (!Arrays.equals(octets, HexFormat.of().parseHex((String) c.accepted()))) {
                differences.add(HubSuite.differs(name + " read", c.accepted(), HexFormat.of().formatHex(octets)));
            }
        }

        private void refusal(Case c, String text, BytesEncoding encoding, BytesSyntaxException e,
                             List<String> differences) {
            HubSuite.Refusal expected = c.refused();
            if (expected == null || expected.reason() == null) {
                differences.add(name + " refused " + e.reason() + " at " + e.index() + ", expected " + answer(c));
                return;
            }
            // The README's allowance: a text the JDK's decoder judged is refused for DECODER, naming no position.
            boolean decoder = e.reason() == Reason.DECODER;
            if (decoder && mayDecode && encoding.quantum == 4 && text.length() >= 24) {
                return;
            }
            Integer index = e.index() < 0 ? null : Case.codePoints(text, e.index() - offset);
            if (!e.reason().name().equals(expected.reason()) || !Objects.equals(index, expected.index())) {
                differences.add(name + " refused " + e.reason() + (index == null ? "" : " at " + index)
                        + ", expected " + answer(c));
            }
        }
    }

    private static String answer(Case c) {
        return c.accepted() != null ? "the octets " + c.accepted() : HubSuite.expected(c.refused());
    }

    /** Whether the constant names the option: a port names a constraint as its option, in its own casing. */
    private static boolean names(BytesConstraintException.Constraint constraint, String option) {
        return constraint.name().equals(option.toUpperCase(Locale.ROOT));
    }

    private static void quiet(String name, Optional<byte[]> read, boolean accepts, Case c, List<String> differences) {
        if (read.isPresent() != accepts) {
            differences.add(name + (accepts ? " refused" : " accepted") + ", expected " + answer(c));
        } else if (accepts && !HexFormat.of().formatHex(read.get()).equals(c.accepted())) {
            differences.add(HubSuite.differs(name + " read", c.accepted(), HexFormat.of().formatHex(read.get())));
        }
    }

    private static void same(String name, boolean answered, boolean expected, List<String> differences) {
        if (answered != expected) {
            differences.add(name + " answered " + answered);
        }
    }

    private static void written(BytesEncoding encoding, byte[] octets, String expected, List<String> differences) {
        String text = encoding.text(octets);
        if (!text.equals(expected)) {
            differences.add(HubSuite.differs("text", expected, text));
        }
        byte[] padded = new byte[octets.length + 4];
        System.arraycopy(octets, 0, padded, 2, octets.length);
        String ranged = encoding.text(padded, 2, 2 + octets.length);
        if (!ranged.equals(expected)) {
            differences.add(HubSuite.differs("text(from, to)", expected, ranged));
        }
    }
}
