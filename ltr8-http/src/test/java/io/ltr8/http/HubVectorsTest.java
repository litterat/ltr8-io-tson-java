package io.ltr8.http;

import io.ltr8.http.MediaTypeConstraintException.Constraint;
import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Format;
import java.nio.CharBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The hub's conformance suite ({@code ltr8-http/conformance/cases/}), every case judged through each entry point of
 * {@link MediaType} and {@link MediaTypeParser}: whole and over a range, through the caller's functions and a bound
 * {@link MediaTypeReader}, and the value read held to the case field by field and by its canonical text.
 */
class HubVectorsTest {

    private static final Set<String> OPTIONS = Set.of("allow_parameters", "types", "suffixes");
    private static final Map<String, Format> FORMATS = Map.of(
            "media-type", new Format(OPTIONS, reasons(), OPTIONS),
            "restricted-name", new Format(Set.of(), Map.of("LENGTH", false, "CHARACTER", true), Set.of()));

    // Text about a range, so that a refusal's index is seen to count from the start of the caller's buffer.
    private static final String BEFORE = "a/b;";
    private static final String AFTER = ";x";

    private static Map<String, Boolean> reasons() {
        Map<String, Boolean> indexed = new LinkedHashMap<>();
        for (MediaTypeSyntaxException.Reason reason : MediaTypeSyntaxException.Reason.values()) {
            indexed.put(reason.name(), reason != MediaTypeSyntaxException.Reason.NO_SLASH);
        }
        return indexed;
    }

    @TestFactory
    List<DynamicTest> everyCaseOfTheHubsSuiteHolds() {
        return HubSuite.tests("ltr8-http", FORMATS, Set.of(), HubVectorsTest::judge);
    }

    private static List<String> judge(Case c) {
        return c.format().equals("restricted-name") ? name(c) : mediaType(c);
    }

    /**
     * The verdict by {@link MediaType#isRestrictedName}, which answers no reason; the reason and the index by the
     * name read as a media type's type, which the README states they are, where the name holds nothing that would
     * end the type sooner or make a media range.
     */
    private static List<String> name(Case c) {
        List<String> differences = new ArrayList<>();
        String text = c.input();
        boolean accepts = c.accepted() != null;
        if (MediaType.isRestrictedName(text) != accepts) {
            differences.add("isRestrictedName answered " + !accepts);
        }
        if (text.indexOf('/') >= 0 || text.equals("*")) {
            return differences;
        }
        try {
            MediaType.parse(text + "/x");
            if (!accepts) {
                differences.add("as a type it was accepted, expected " + HubSuite.expected(c.refused()));
            }
        } catch (MediaTypeSyntaxException e) {
            String reason = switch (e.reason()) {
                case TYPE_LENGTH -> "LENGTH";
                case TYPE_CHARACTER -> "CHARACTER";
                default -> e.reason().name();
            };
            Integer index = reason.equals("LENGTH") ? null : Case.codePoints(text, e.index());
            if (accepts || !reason.equals(c.refused().reason()) || !Objects.equals(index, c.refused().index())) {
                differences.add("as a type it was refused " + reason + (index == null ? "" : " at " + index)
                        + ", expected " + (accepts ? "a name" : HubSuite.expected(c.refused())));
            }
        }
        return differences;
    }

    private static List<String> mediaType(Case c) {
        MediaTypeParser.Builder builder = MediaType.parser();
        if (c.option("allow_parameters") != null) {
            builder.allowParameters((Boolean) c.option("allow_parameters"));
        }
        if (c.option("types") != null) {
            builder.types(strings(c.option("types")));
        }
        if (c.option("suffixes") != null) {
            builder.suffixes(strings(c.option("suffixes")));
        }
        MediaTypeParser parser;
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
        String text = c.input();
        String buffer = BEFORE + text + AFTER;
        int from = BEFORE.length();
        int to = from + text.length();
        MediaTypeReader<MediaType> reader = parser.reader(MediaType::of, MediaTypeRefusal.throwing());
        List<Read> reads = new ArrayList<>(List.of(
                new Read("parser.parse", () -> parser.parse(text), 0),
                new Read("parser.parse(CharBuffer)", () -> parser.parse(CharBuffer.wrap(text)), 0),
                new Read("parser.parse(from, to, value, refusal)",
                        () -> parser.parse(buffer, from, to, MediaType::of, MediaTypeRefusal.throwing()), from),
                new Read("reader.read", () -> reader.read(text), 0),
                new Read("reader.read(from, to)", () -> reader.read(new StringBuilder(buffer), from, to), from)));
        if (c.options() == null) {
            reads.add(new Read("MediaType.parse", () -> MediaType.parse(text), 0));
        }
        for (Read read : reads) {
            read.judge(c, text, differences);
        }
        boolean accepts = c.accepted() != null;
        quiet("parser.tryParse", parser.tryParse(text), accepts, c, differences);
        same("parser.isValid", parser.isValid(text), accepts, differences);
        if (c.options() == null) {
            quiet("MediaType.tryParse", MediaType.tryParse(text), accepts, c, differences);
            same("MediaType.isValid", MediaType.isValid(text), accepts, differences);
        }
        if (accepts) {
            MediaType read = MediaType.parse(text);
            parser.violation(read).ifPresent(broken -> differences.add("parser.violation answered " + broken));
            if (!read.toString().equals(c.written())) {
                differences.add(HubSuite.differs("toString", c.written(), read.toString()));
            }
            MediaType again = MediaType.tryParse(read.toString()).orElse(null);
            if (!read.equals(again)) {
                differences.add("the canonical text reads to " + again);
            }
        } else if (c.refused().constraint() != null) {
            Optional<Constraint> broken = parser.violation(MediaType.parse(text));
            if (broken.map(b -> !option(b).equals(c.refused().constraint())).orElse(true)) {
                differences.add(HubSuite.differs("parser.violation", c.refused().constraint(), broken));
            }
        }
        return differences;
    }

    /** One raising entry point, and where in its sequence the text begins. */
    private record Read(String name, Supplier<MediaType> call, int offset) {

        void judge(Case c, String text, List<String> differences) {
            MediaType read;
            try {
                read = call.get();
            } catch (MediaTypeSyntaxException e) {
                Integer index = e.index() < 0 ? null : Case.codePoints(text, e.index() - offset);
                HubSuite.Refusal expected = c.refused();
                if (expected == null || !e.reason().name().equals(expected.reason())
                        || !Objects.equals(index, expected.index())) {
                    differences.add(name + " refused " + e.reason() + (index == null ? "" : " at " + index)
                            + ", expected " + answer(c));
                }
                return;
            } catch (MediaTypeConstraintException e) {
                if (c.refused() == null || !option(e.constraint()).equals(c.refused().constraint())) {
                    differences.add(name + " refused the constraint " + option(e.constraint()) + ", expected "
                            + answer(c));
                }
                return;
            } catch (RuntimeException e) {
                differences.add(name + " raised " + e + ", expected " + answer(c));
                return;
            }
            if (c.accepted() == null) {
                differences.add(name + " accepted " + read + ", expected " + answer(c));
            } else {
                value(name, read, c, differences);
            }
        }
    }

    private static void value(String name, MediaType read, Case c, List<String> differences) {
        Map<?, ?> expected = (Map<?, ?>) c.accepted();
        Map<String, Object> actual = new LinkedHashMap<>();
        actual.put("parameters", read.parameters());
        actual.put("subtype", read.subtype());
        read.suffix().ifPresent(suffix -> actual.put("suffix", suffix));
        actual.put("type", read.type());
        if (!actual.equals(expected)) {
            differences.add(HubSuite.differs(name + " read", expected, actual));
        }
    }

    private static String answer(Case c) {
        return c.accepted() != null ? "the media type " + c.written() : HubSuite.expected(c.refused());
    }

    /** The option a constraint names, as the case names it. */
    private static String option(Constraint constraint) {
        return switch (constraint) {
            case PARAMETERS -> "allow_parameters";
            case TYPE -> "types";
            case SUFFIX -> "suffixes";
        };
    }

    private static List<String> strings(Object value) {
        return ((List<?>) value).stream().map(String.class::cast).toList();
    }

    private static void quiet(String name, Optional<MediaType> read, boolean accepts, Case c,
                              List<String> differences) {
        if (read.isPresent() != accepts) {
            differences.add(name + (accepts ? " refused" : " accepted") + ", expected " + answer(c));
        } else if (accepts) {
            value(name, read.get(), c, differences);
        }
    }

    private static void same(String name, boolean answered, boolean expected, List<String> differences) {
        if (answered != expected) {
            differences.add(name + " answered " + answered);
        }
    }
}
