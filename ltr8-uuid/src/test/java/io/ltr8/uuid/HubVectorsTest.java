package io.ltr8.uuid;

import io.ltr8.uuid.UuidConstraintException.Constraint;
import io.ltr8.uuid.UuidSyntaxException.Reason;
import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Format;
import java.math.BigInteger;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

/**
 * The hub's conformance suite ({@code ltr8-uuid/conformance/cases/}), every case judged through each entry point of
 * {@link Uuids} and {@link UuidParser}: text whole and over a range, as a {@code String} and as a {@code CharBuffer},
 * its UTF-8 octets over a range of a {@code byte[]}, the caller's functions, and every function over the value read.
 */
class HubVectorsTest {

    private static final Map<String, Format> FORMATS = Map.of("uuid", new Format(Set.of("variants", "versions"),
            Map.of("LENGTH", true, "SEPARATOR", true, "DIGIT", true), Set.of("variants", "versions")));

    // Text about a range, so that a refusal's index is seen to count from the start of the caller's buffer.
    private static final String BEFORE = "xyz";
    private static final String AFTER = "0-0";

    /** A syntax refusal as a caller's function receives it, so that the functions are judged as the exception is. */
    private record Syntax(Reason reason, int index) {
    }

    /** Every UUID the suite accepts, for the order, which no single case states. */
    private final List<UUID> accepted = Collections.synchronizedList(new ArrayList<>());

    @TestFactory
    List<DynamicTest> everyCaseOfTheHubsSuiteHolds() {
        List<DynamicTest> tests = new ArrayList<>(HubSuite.tests("ltr8-uuid", FORMATS, Set.of(), this::judge));
        tests.add(dynamicTest("the order of the UUIDs the suite accepts", this::order));
        return tests;
    }

    /** The README's order: by the 16 octets as unsigned numbers, which is the order of the lower-case text. */
    private void order() {
        List<UUID> byOctets = new ArrayList<>(accepted);
        byOctets.sort(Uuids.OCTET_ORDER);
        List<UUID> byText = new ArrayList<>(accepted);
        byText.sort(Comparator.comparing(UUID::toString));
        if (!byOctets.equals(byText)) {
            fail("Uuids.OCTET_ORDER does not order " + accepted.size() + " UUIDs as their lower-case text");
        }
        for (int i = 1; i < byOctets.size(); i++) {
            UUID a = byOctets.get(i - 1);
            UUID b = byOctets.get(i);
            int expected = new BigInteger(1, Uuids.toBytes(a)).compareTo(new BigInteger(1, Uuids.toBytes(b)));
            if (Integer.signum(Uuids.OCTET_ORDER.compare(a, b)) != expected) {
                fail("Uuids.OCTET_ORDER orders " + a + " and " + b + " otherwise than their octets");
            }
        }
    }

    private List<String> judge(Case c) {
        UuidParser.Builder builder = Uuids.parser();
        if (c.option("variants") instanceof List<?> names) {
            builder.variants(names.stream().map(n -> UuidVariant.valueOf((String) n)).toList());
        }
        if (c.option("versions") instanceof List<?> numbers) {
            builder.versions(numbers.stream().mapToLong(HubSuite::longValue).toArray());
        }
        List<String> violations = new ArrayList<>();
        builder.validate((option, violation, other, value) -> violations.add(option + " " + violation));
        UuidParser parser;
        try {
            parser = builder.build();
        } catch (IllegalArgumentException e) {
            if (c.refused() != null && c.refused().options()) {
                return violations.isEmpty() ? List.of("build refused, and validate reported nothing") : List.of();
            }
            return List.of("building the parser was refused: " + e.getMessage());
        }
        if (c.refused() != null && c.refused().options()) {
            return List.of("the parser was built, and the case refuses its options");
        }
        if (!violations.isEmpty()) {
            return List.of("validate reported " + violations + " for options a parser was built with");
        }
        List<String> differences = new ArrayList<>();
        if (c.value() != null) {
            Map<?, ?> value = (Map<?, ?>) c.value();
            UUID uuid = uuidOf(value);
            written(uuid.getMostSignificantBits(), uuid.getLeastSignificantBits(), c.written(), differences);
            return differences;
        }
        boolean defaults = c.options() == null;
        List<Read> reads = new ArrayList<>();
        if (c.input() != null) {
            String text = c.input();
            String buffer = BEFORE + text + AFTER;
            int from = BEFORE.length();
            int to = from + text.length();
            reads.add(new Read("parser.parse(String)", text, 0, false, () -> parser.parse(text)));
            reads.add(new Read("parser.parse(CharBuffer)", text, 0, false,
                    () -> parser.parse(CharBuffer.wrap(text))));
            reads.add(new Read("parser.parse(String, from, to)", text, from, false,
                    () -> parser.parse(buffer, from, to)));
            reads.add(new Read("parser.reader(...).read(String)", text, 0, false,
                    () -> parser.reader(UUID::new, UuidRefusal.throwing()).read(text)));
            if (defaults) {
                reads.add(new Read("Uuids.parse(String)", text, 0, false, () -> Uuids.parse(text)));
                reads.add(new Read("Uuids.parse(StringBuilder, from, to)", text, from, false,
                        () -> Uuids.parse(new StringBuilder(buffer), from, to)));
            }
            same("parser.isValid", parser.isValid(text), c.accepted() != null, differences);
            same("parser.isValid(from, to)", parser.isValid(buffer, from, to), c.accepted() != null, differences);
            present("parser.tryParse", parser.tryParse(text), c, differences);
            present("parser.tryParse(from, to)", parser.tryParse(buffer, from, to), c, differences);
            functions("parser.parse(text, value, refusal)", c, text, 0, false,
                    (value, refusal) -> parser.parse(text, value, refusal), differences);
            if (defaults) {
                same("Uuids.isValid", Uuids.isValid(text), c.accepted() != null, differences);
                present("Uuids.tryParse", Uuids.tryParse(text), c, differences);
            }
            if (!lone(text)) {
                octets("UTF-8", text.getBytes(StandardCharsets.UTF_8), text, parser, defaults, c, reads,
                        differences);
            }
        } else {
            octets("octets", c.octets(), null, parser, defaults, c, reads, differences);
        }
        for (Read read : reads) {
            read.judge(c, differences);
        }
        if (c.accepted() != null) {
            values(c, differences);
        } else if (c.refused().constraint() != null) {
            UUID uuid = Uuids.parse(c.input() != null ? c.input() : new String(c.octets(), StandardCharsets.UTF_8));
            Optional<Constraint> broken = parser.violation(uuid);
            if (broken.map(b -> !named(b, c)).orElse(true)) {
                differences.add(HubSuite.differs("parser.violation", c.refused().constraint(), broken));
            }
        }
        return differences;
    }

    /** The octets read over a range of a larger array; an index of the case counts octets of them. */
    private static void octets(String kind, byte[] octets, String text, UuidParser parser, boolean defaults, Case c,
                               List<Read> reads, List<String> differences) {
        byte[] buffer = new byte[octets.length + 5];
        buffer[0] = 'x';
        buffer[1] = 'y';
        System.arraycopy(octets, 0, buffer, 2, octets.length);
        buffer[buffer.length - 3] = '0';
        buffer[buffer.length - 2] = '-';
        buffer[buffer.length - 1] = '0';
        int from = 2;
        int to = from + octets.length;
        reads.add(new Read("parser.parse(byte[] " + kind + ", from, to)", text, from, true,
                () -> parser.parse(buffer, from, to)));
        if (defaults) {
            reads.add(new Read("Uuids.parse(byte[] " + kind + ", from, to)", text, from, true,
                    () -> Uuids.parse(buffer, from, to)));
            same("Uuids.isValid(byte[] " + kind + ")", Uuids.isValid(buffer, from, to), c.accepted() != null,
                    differences);
        }
        same("parser.isValid(byte[] " + kind + ")", parser.isValid(buffer, from, to), c.accepted() != null,
                differences);
        present("parser.tryParse(byte[] " + kind + ")", parser.tryParse(buffer, from, to), c, differences);
        functions("parser.parse(byte[] " + kind + ", value, refusal)", c, text, from, true,
                (value, refusal) -> parser.parse(buffer, from, to, value, refusal), differences);
    }

    /**
     * One raising entry point. {@code text} is the text the case reads, whose code-point index the port's is turned
     * into, or null where the read is of octets, whose index the case states as it is.
     */
    private record Read(String name, String text, int offset, boolean octets, Supplier<UUID> call) {

        void judge(Case c, List<String> differences) {
            UUID uuid;
            try {
                uuid = call.get();
            } catch (UuidSyntaxException e) {
                Syntax refused = new Syntax(e.reason(), e.index());
                String answered = answered(c, text, offset, octets, refused);
                if (answered != null) {
                    differences.add(name + " refused " + answered + ", expected " + expected(c));
                }
                return;
            } catch (UuidConstraintException e) {
                if (!named(e.constraint(), c)) {
                    differences.add(name + " refused the constraint " + e.constraint() + ", expected " + expected(c));
                }
                return;
            } catch (RuntimeException e) {
                differences.add(name + " raised " + e + ", expected " + expected(c));
                return;
            }
            if (c.accepted() == null) {
                differences.add(name + " accepted " + uuid + ", expected " + expected(c));
            } else if (!uuid.equals(uuidOf((Map<?, ?>) c.accepted()))) {
                differences.add(HubSuite.differs(name + " read", expectedUuid(c), uuid.toString()));
            }
        }
    }

    /**
     * The refusal worded for a report where it is not the case's, else null. A read of characters is held to the case's
     * code-point index; a read of octets to the octet index of it, which for a case of {@code octets} is the case's.
     */
    private static String answered(Case c, String text, int offset, boolean octets, Syntax refused) {
        HubSuite.Refusal expected = c.refused();
        int at = refused.index() - offset;
        int index = octets ? at : Case.codePoints(text, at);
        Integer wanted = expected == null || expected.index() == null ? null
                : octets && text != null ? Integer.valueOf(Case.utf8(text, expected.index())) : expected.index();
        if (expected != null && refused.reason().name().equals(expected.reason()) && Objects.equals(index, wanted)) {
            return null;
        }
        return refused.reason() + " at " + (octets ? "octet " : "") + index;
    }

    /** The caller's functions, which receive what the exception would carry, and build nothing for a refusal. */
    private static void functions(String name, Case c, String text, int offset, boolean octets,
                                  Functions call, List<String> differences) {
        Object[] got = new Object[1];
        UuidRefusal<UUID> refusal = new UuidRefusal<>() {
            @Override
            public UUID syntax(CharSequence t, int from, int to, Reason reason, int index) {
                got[0] = new Syntax(reason, index);
                return null;
            }

            @Override
            public UUID constraint(CharSequence t, int from, int to, Constraint constraint, long most, long least) {
                got[0] = constraint;
                return new UUID(most, least);
            }
        };
        UUID read = call.parse(UUID::new, refusal);
        if (got[0] instanceof Syntax syntax) {
            String answered = answered(c, text, offset, octets, syntax);
            if (answered != null) {
                differences.add(name + " refused " + answered + ", expected " + expected(c));
            }
        } else if (got[0] instanceof Constraint constraint) {
            if (!named(constraint, c)) {
                differences.add(name + " refused the constraint " + constraint + ", expected " + expected(c));
            }
        } else if (c.accepted() == null) {
            differences.add(name + " accepted " + read + ", expected " + expected(c));
        } else if (!Objects.equals(read, uuidOf((Map<?, ?>) c.accepted()))) {
            differences.add(HubSuite.differs(name + " read", expectedUuid(c), String.valueOf(read)));
        }
    }

    @FunctionalInterface
    private interface Functions {
        UUID parse(UuidValue<UUID> value, UuidRefusal<UUID> refusal);
    }

    /** Whether the constraint is the case's: a port names it as its option, in the port's own casing. */
    private static boolean named(Constraint constraint, Case c) {
        return c.refused() != null && c.refused().constraint() != null
                && constraint.name().equals(c.refused().constraint().toUpperCase(Locale.ROOT));
    }

    /** Every function over the value read: the variant, version and time, the octets both ways, the text written. */
    private void values(Case c, List<String> differences) {
        Map<?, ?> value = (Map<?, ?>) c.accepted();
        UUID uuid = uuidOf(value);
        accepted.add(uuid);
        if (!Uuids.variant(uuid).name().equals(value.get("variant"))) {
            differences.add(HubSuite.differs("Uuids.variant", value.get("variant"), Uuids.variant(uuid).name()));
        }
        OptionalInt version = Uuids.version(uuid);
        OptionalInt expectedVersion = value.containsKey("version") ? OptionalInt.of(HubSuite.integer(
                value.get("version"))) : OptionalInt.empty();
        if (!version.equals(expectedVersion)) {
            differences.add(HubSuite.differs("Uuids.version", expectedVersion, version));
        }
        OptionalLong field = Uuids.timestampField(uuid);
        OptionalLong expectedField = value.containsKey("timestamp")
                ? OptionalLong.of(Long.parseLong((String) value.get("timestamp"))) : OptionalLong.empty();
        if (!field.equals(expectedField)) {
            differences.add(HubSuite.differs("Uuids.timestampField", expectedField, field));
        }
        OptionalLong millis = Uuids.unixMillis(uuid);
        OptionalLong expectedMillis = value.containsKey("unix_millis")
                ? OptionalLong.of(HubSuite.longValue(value.get("unix_millis"))) : OptionalLong.empty();
        if (!millis.equals(expectedMillis)) {
            differences.add(HubSuite.differs("Uuids.unixMillis", expectedMillis, millis));
        }
        Optional<Instant> instant = Uuids.timestampInstant(uuid);
        Optional<Instant> expectedInstant = value.get("instant") instanceof String nanos
                ? Optional.of(instant(new BigInteger(nanos))) : Optional.empty();
        if (!instant.equals(expectedInstant)) {
            differences.add(HubSuite.differs("Uuids.timestampInstant", expectedInstant, instant));
        }
        byte[] octets = HexFormat.of().parseHex((String) value.get("octets"));
        if (!Arrays.equals(Uuids.toBytes(uuid), octets)) {
            differences.add(HubSuite.differs("Uuids.toBytes", HexFormat.of().formatHex(octets),
                    HexFormat.of().formatHex(Uuids.toBytes(uuid))));
        }
        byte[] into = new byte[20];
        if (Uuids.toBytes(uuid, into, 3) != 19 || !Arrays.equals(Arrays.copyOfRange(into, 3, 19), octets)) {
            differences.add("Uuids.toBytes(uuid, destination, 3) wrote " + HexFormat.of().formatHex(into));
        }
        if (!Uuids.ofBytes(octets).equals(uuid) || !Uuids.ofBytes(into, 3).equals(uuid)) {
            differences.add("Uuids.ofBytes did not read " + HexFormat.of().formatHex(octets) + " as " + uuid);
        }
        written(uuid.getMostSignificantBits(), uuid.getLeastSignificantBits(), c.written(), differences);
    }

    private static void written(long most, long least, String expected, List<String> differences) {
        byte[] destination = new byte[40];
        int end = Uuids.writeText(most, least, destination, 2);
        String inArray = new String(destination, 2, end - 2, StandardCharsets.US_ASCII);
        if (end != 38 || !inArray.equals(expected)) {
            differences.add(HubSuite.differs("Uuids.writeText(byte[])", expected, inArray));
        }
        StringBuilder builder = new StringBuilder("ab");
        Uuids.writeText(most, least, builder);
        if (!builder.toString().equals("ab" + expected)) {
            differences.add(HubSuite.differs("Uuids.writeText(StringBuilder)", "ab" + expected, builder.toString()));
        }
        if (!new UUID(most, least).toString().equals(expected)) {
            differences.add(HubSuite.differs("UUID.toString", expected, new UUID(most, least).toString()));
        }
    }

    private static String expectedUuid(Case c) {
        return uuidOf((Map<?, ?>) c.accepted()).toString();
    }

    /** The UUID of a value's {@code octets}, read here by the JDK so that the module's own conversion is judged. */
    private static UUID uuidOf(Map<?, ?> value) {
        String octets = (String) value.get("octets");
        return new UUID(Long.parseUnsignedLong(octets.substring(0, 16), 16),
                Long.parseUnsignedLong(octets.substring(16), 16));
    }

    /** The instant of a count of nanoseconds since 1970, which for versions 1 and 6 can be more than a long holds. */
    private static Instant instant(BigInteger nanos) {
        BigInteger[] split = nanos.divideAndRemainder(BigInteger.valueOf(1_000_000_000));
        if (split[1].signum() < 0) {
            split[0] = split[0].subtract(BigInteger.ONE);
            split[1] = split[1].add(BigInteger.valueOf(1_000_000_000));
        }
        return Instant.ofEpochSecond(split[0].longValueExact(), split[1].longValueExact());
    }

    private static String expected(Case c) {
        return c.accepted() != null ? "the UUID " + c.written() : HubSuite.expected(c.refused());
    }

    private static void present(String name, Optional<UUID> read, Case c, List<String> differences) {
        if (read.isPresent() != (c.accepted() != null)) {
            differences.add(name + (read.isPresent() ? " accepted" : " refused") + ", expected " + expected(c));
        } else if (read.isPresent() && !read.get().equals(uuidOf((Map<?, ?>) c.accepted()))) {
            differences.add(HubSuite.differs(name + " read", expectedUuid(c), read.get().toString()));
        }
    }

    private static void same(String name, boolean answered, boolean expected, List<String> differences) {
        if (answered != expected) {
            differences.add(name + " answered " + answered);
        }
    }

    /** Whether the text holds a lone surrogate, which no UTF-8 encodes. */
    private static boolean lone(String text) {
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (Character.isHighSurrogate(ch) && i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1))) {
                i++;
            } else if (Character.isSurrogate(ch)) {
                return true;
            }
        }
        return false;
    }
}
