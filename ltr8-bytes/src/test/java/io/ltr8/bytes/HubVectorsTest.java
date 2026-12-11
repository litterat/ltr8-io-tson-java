package io.ltr8.bytes;

import io.ltr8.bytes.BytesSyntaxException.Reason;
import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Format;
import java.nio.CharBuffer;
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
 * characters or more hands to {@code java.util.Base64}, and as a {@code CharBuffer}, which the library always scans.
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
        for (Read read : reads) {
            read.judge(c, text, encoding, differences);
        }
        boolean accepts = c.accepted() != null;
        quiet("parser.tryParse", parser.tryParse(text), accepts, c, differences);
        quiet("parser.tryParse(from, to)", parser.tryParse(buffer, from, to), accepts, c, differences);
        same("parser.isValid", parser.isValid(text), accepts, differences);
        same("parser.isValid(from, to)", parser.isValid(buffer, from, to), accepts, differences);
        if (c.options() == null) {
            quiet("encoding.tryParse", encoding.tryParse(text), accepts, c, differences);
            same("encoding.isValid", encoding.isValid(text), accepts, differences);
            same("encoding.isValid(from, to)", encoding.isValid(buffer, from, to), accepts, differences);
        }
        if (accepts) {
            byte[] octets = HexFormat.of().parseHex((String) c.accepted());
            if (parser.violation(octets).isPresent()) {
                differences.add("parser.violation answered " + parser.violation(octets).get());
            }
            written(encoding, octets, c.written(), differences);
        } else if (c.refused().constraint() != null) {
            byte[] octets = encoding.parse(text);
            Optional<BytesConstraintException.Constraint> broken = parser.violation(octets);
            if (broken.map(b -> !constraintName(b).equals(c.refused().constraint())).orElse(true)) {
                differences.add(HubSuite.differs("parser.violation", c.refused().constraint(), broken));
            }
        }
        return differences;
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
                if (c.refused() == null || !constraintName(e.constraint()).equals(c.refused().constraint())) {
                    differences.add(name + " refused the constraint " + constraintName(e.constraint()) + ", expected "
                            + answer(c));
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

    private static String constraintName(BytesConstraintException.Constraint constraint) {
        return constraint.name().toLowerCase(Locale.ROOT);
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
