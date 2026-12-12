package io.ltr8.http;

import io.ltr8.http.MediaTypeConstraintException.Constraint;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link MediaTypeParser}: its options, the order they are judged in, what each refuses, and the forms that do not
 * throw agreeing with {@link MediaTypeParser#parse}.
 */
class ConfigurableParserTest {

    private static final MediaTypeParser NO_PARAMETERS = MediaType.parser().allowParameters(false).build();
    private static final MediaTypeParser TEXT_OR_IMAGE = MediaType.parser().types("Text", "image").build();
    private static final MediaTypeParser JSON = MediaType.parser().suffixes("JSON").build();
    private static final MediaTypeParser ALL = MediaType.parser().allowParameters(false).types("application")
            .suffixes("json", "xml").build();

    static final List<String> MEDIA_TYPES = List.of("text/html", "text/html;charset=utf-8", "image/svg+xml",
            "application/json", "application/ld+json", "Application/LD+JSON", "application/jsonx", "application/xjson",
            "application/a+json+xml", "application/json+xml;q=1", "text/json");

    private static Constraint verdict(MediaTypeParser parser, String text) {
        try {
            parser.parse(text);
            return null;
        } catch (MediaTypeConstraintException e) {
            return e.constraint();
        }
    }

    private static void judges(MediaTypeParser parser, Constraint... verdicts) {
        List<String> expected = new ArrayList<>();
        List<String> actual = new ArrayList<>();
        for (int i = 0; i < MEDIA_TYPES.size(); i++) {
            expected.add(MEDIA_TYPES.get(i) + " " + verdicts[i]);
            actual.add(MEDIA_TYPES.get(i) + " " + verdict(parser, MEDIA_TYPES.get(i)));
        }
        assertEquals(expected, actual);
    }

    @Test
    void eachParserAdmitsAndRefusesAsWritten() {
        Constraint p = Constraint.ALLOW_PARAMETERS;
        Constraint t = Constraint.TYPES;
        Constraint s = Constraint.SUFFIXES;
        judges(MediaTypeParser.ANY, null, null, null, null, null, null, null, null, null, null, null);
        judges(NO_PARAMETERS, null, p, null, null, null, null, null, null, null, p, null);
        judges(TEXT_OR_IMAGE, null, null, null, t, t, t, t, t, t, t, null);
        judges(JSON, s, s, s, null, null, null, s, s, s, s, null);
        judges(ALL, t, p, t, null, null, null, s, s, null, p, t);
    }

    @Test
    void violationJudgesAValueAsParseJudgesItsText() {
        for (MediaTypeParser parser : List.of(MediaTypeParser.ANY, NO_PARAMETERS, TEXT_OR_IMAGE, JSON, ALL)) {
            for (String text : MEDIA_TYPES) {
                assertEquals(Optional.ofNullable(verdict(parser, text)), parser.violation(MediaType.parse(text)), text);
            }
        }
    }

    @Test
    void theOptionsAreJudgedParametersThenTypeThenSuffix() {
        assertEquals(Optional.of(Constraint.ALLOW_PARAMETERS), ALL.violation(MediaType.parse("text/plain;a=b")));
        assertEquals(Optional.of(Constraint.TYPES), ALL.violation(MediaType.parse("text/plain")));
        assertEquals(Optional.of(Constraint.SUFFIXES), ALL.violation(MediaType.parse("application/plain")));
        assertEquals(Optional.empty(), ALL.violation(MediaType.parse("application/xml")));
    }

    /** {@code json} admits the subtype {@code json} as well as every subtype ending {@code +json}. */
    @Test
    void aSuffixAdmitsTheSubtypeThatIsTheSuffix() {
        assertTrue(JSON.isValid("application/json"));
        assertTrue(JSON.isValid("application/geo+json"));
        assertTrue(JSON.isValid("application/a+b+json"));
        assertFalse(JSON.isValid("application/json+xml"));
        assertFalse(JSON.isValid("application/geojson"));
    }

    @Test
    void namesAreComparedWithoutCase() {
        assertTrue(TEXT_OR_IMAGE.isValid("TEXT/plain"));
        assertTrue(TEXT_OR_IMAGE.isValid("Image/PNG"));
        assertTrue(JSON.isValid("application/LD+Json"));
        assertTrue(MediaType.parser().suffixes("Json").build().isValid("APPLICATION/JSON"));
    }

    @Test
    void theFormsThatDoNotThrowAgreeWithParse() {
        List<String> texts = Stream.concat(Stream.concat(MEDIA_TYPES.stream(), SyntaxReasonTest.ADMITTED.stream()),
                SyntaxReasonTest.REFUSED.stream().map(SyntaxReasonTest.Refused::text)).toList();
        assertAll(Stream.of(MediaTypeParser.ANY, NO_PARAMETERS, TEXT_OR_IMAGE, JSON, ALL).flatMap(parser ->
                texts.stream().map(text -> () -> {
                    Optional<MediaType> parsed;
                    try {
                        parsed = Optional.of(parser.parse(text));
                    } catch (MediaTypeSyntaxException | MediaTypeConstraintException e) {
                        parsed = Optional.empty();
                    }
                    assertEquals(parsed, parser.tryParse(text), text);
                    assertEquals(parsed.isPresent(), parser.isValid(text), text);
                })));
    }

    @Test
    void aSyntaxErrorIsThrownBeforeAnyOptionIsJudged() {
        MediaTypeSyntaxException e = assertThrows(MediaTypeSyntaxException.class, () -> ALL.parse("text/*;a=b"));
        assertEquals(MediaTypeSyntaxException.Reason.MEDIA_RANGE, e.reason());
    }

    @Test
    void aRefusalCarriesTheConstraintAndTheMediaType() {
        MediaTypeConstraintException e = assertThrows(MediaTypeConstraintException.class,
                () -> ALL.parse("Application/LD+YAML"));
        assertEquals(Constraint.SUFFIXES, e.constraint());
        assertEquals(MediaType.parse("application/ld+yaml"), e.mediaType());
        assertEquals("\"application/ld+yaml\" has the subtype \"ld+yaml\", which neither is nor ends with an admitted "
                + "suffix", e.getMessage());
        assertEquals("\"text/plain;a=b\" carries parameters, which are not admitted",
                assertThrows(MediaTypeConstraintException.class, () -> ALL.parse("text/plain; A=b")).getMessage());
        assertEquals("\"text/plain\" has the type \"text\", which is not admitted",
                assertThrows(MediaTypeConstraintException.class, () -> ALL.parse("Text/Plain")).getMessage());
    }

    @Test
    void anOptionGivenTwiceIsTheSecond() {
        MediaTypeParser parser = MediaType.parser().allowParameters(false).allowParameters(true).types("text")
                .types("image").suffixes("xml").suffixes("json").build();
        assertTrue(parser.allowParameters());
        assertEquals(List.of("image"), parser.types());
        assertEquals(List.of("json"), parser.suffixes());
    }

    @Test
    void anEmptyListAdmitsNoMediaTypeAndBuildsNoParser() {
        assertEquals("types is empty, so the parser would admit nothing", assertThrows(IllegalArgumentException.class,
                () -> MediaType.parser().types(List.of()).build()).getMessage());
        assertEquals("suffixes is empty, so the parser would admit nothing",
                assertThrows(IllegalArgumentException.class, () -> MediaType.parser().suffixes().build())
                        .getMessage());
        assertThrows(IllegalArgumentException.class, () -> MediaType.parser().types().suffixes("json").build());
    }

    @Test
    void theAccessorsAnswerTheOptionsAsGivenAndUnmodifiable() {
        assertEquals(List.of("Text", "image"), TEXT_OR_IMAGE.types());
        assertEquals(List.of(), TEXT_OR_IMAGE.suffixes());
        assertTrue(TEXT_OR_IMAGE.allowParameters());
        assertEquals(List.of("JSON"), JSON.suffixes());
        assertEquals(List.of(), JSON.types());
        assertFalse(ALL.allowParameters());
        assertThrows(UnsupportedOperationException.class, () -> TEXT_OR_IMAGE.types().add("audio"));
        assertThrows(UnsupportedOperationException.class, () -> JSON.suffixes().clear());
    }

    @Test
    void theOptionsAreCopiedWhenGiven() {
        List<String> types = new ArrayList<>(List.of("text"));
        MediaTypeParser.Builder builder = MediaType.parser().types(types);
        types.add("image");
        MediaTypeParser parser = builder.build();
        assertEquals(List.of("text"), parser.types());
        assertFalse(parser.isValid("image/png"));
    }

    @Test
    void anyIsAParserWithNoOptionSet() {
        assertTrue(MediaTypeParser.ANY.allowParameters());
        assertEquals(List.of(), MediaTypeParser.ANY.types());
        assertEquals(List.of(), MediaTypeParser.ANY.suffixes());
        for (String text : MEDIA_TYPES) {
            assertEquals(MediaType.parse(text), MediaTypeParser.ANY.parse(text));
        }
    }

    @Test
    void aNameThatIsNoRestrictedNameIsRefusedNamingTheOption() {
        for (String name : new String[] {"", "-json", "a b", "a/b", "*", "téxt", "a;b", "x".repeat(128)}) {
            assertEquals("types holds " + Quoting.quote(name) + ", which is not an RFC 6838 name",
                    assertThrows(IllegalArgumentException.class, () -> MediaType.parser().types("text", name).build())
                            .getMessage());
            assertEquals("suffixes holds " + Quoting.quote(name) + ", which is not an RFC 6838 name",
                    assertThrows(IllegalArgumentException.class, () -> MediaType.parser().suffixes(name).build())
                            .getMessage());
        }
        assertEquals(List.of("x".repeat(127)), MediaType.parser().types("x".repeat(127)).build().types());
        assertEquals(List.of("vnd.a-b_c"), MediaType.parser().types("vnd.a-b_c").build().types());
    }

    /** A {@code +} is judged first, so an entry that also breaks the name grammar is told of the {@code +}. */
    @Test
    void aSuffixHoldingAPlusIsRefused() {
        for (String suffix : List.of("ld+json", "+json", "a+b;")) {
            assertEquals("suffixes holds \"" + suffix + "\", and a suffix is the text after a subtype's last '+'",
                    assertThrows(IllegalArgumentException.class, () -> MediaType.parser().suffixes(suffix).build())
                            .getMessage());
        }
        assertTrue(MediaType.parser().types("a+b").build().isValid("a+b/c"));
    }

    @Test
    void aRestrictedNameIsRfc6838s() {
        for (String name : List.of("a", "text", "vnd.a-b_c", "a+b", "X!#$&-^_.+", "x".repeat(127))) {
            assertTrue(MediaType.isRestrictedName(name), name);
            assertTrue(MediaType.isRestrictedName(new StringBuilder(name)), name);
        }
        for (String name : List.of("", "-a", "+a", ".a", "*", "a/b", "a;b", "a b", "a=b", "t\u00e9xt",
                "x".repeat(128))) {
            assertFalse(MediaType.isRestrictedName(name), name);
        }
        assertThrows(NullPointerException.class, () -> MediaType.isRestrictedName(null));
    }

    @Test
    void aNullIsRefusedWhenGiven() {
        assertThrows(NullPointerException.class, () -> MediaType.parser().types((List<String>) null));
        assertThrows(NullPointerException.class, () -> MediaType.parser().types("text", null));
        assertThrows(NullPointerException.class, () -> MediaType.parser().suffixes(Arrays.asList("json", null)));
        assertEquals("mediaType", assertThrows(NullPointerException.class, () -> ALL.violation(null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> ALL.parse(null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> ALL.tryParse(null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> ALL.isValid(null)).getMessage());
    }
}
