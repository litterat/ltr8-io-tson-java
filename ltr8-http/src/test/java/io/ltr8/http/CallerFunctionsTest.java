package io.ltr8.http;

import io.ltr8.http.MediaTypeConstraintException.Constraint;
import io.ltr8.http.MediaTypeSyntaxException.Reason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The parse whose caller supplies the value function and the refusal function, per call and bound once: with
 * {@code MediaType::of} and {@link MediaTypeRefusal#throwing()} it is {@code parse} exactly, each function receives
 * what the library's exception carries, what a function returns is the parse's result, and the forms that state a
 * verdict consult no caller's function.
 */
class CallerFunctionsTest {

    private static final MediaTypeParser JSON_ONLY = MediaType.parser().allowParameters(false).types("application")
            .suffixes("json").build();

    static Stream<MediaTypeParser> parsers() {
        return Stream.of(MediaTypeParser.ANY, MediaType.parser().allowParameters(false).build(),
                MediaType.parser().types("Text", "image").build(), MediaType.parser().suffixes("JSON").build(),
                MediaType.parser().allowParameters(false).types("application").suffixes("json", "xml").build());
    }

    /** Never called: a parse that calls it fails the test. */
    private static final MediaTypeValue<MediaType> NOT_CALLED_VALUE = (text, from, to, slash, subtypeEnd) -> {
        throw new AssertionError("value function called");
    };
    private static final MediaTypeRefusal<MediaType> NOT_CALLED_REFUSAL = new MediaTypeRefusal<>() {
        @Override
        public MediaType syntax(CharSequence text, int from, int to, Reason reason, int index) {
            throw new AssertionError("syntax refusal called");
        }

        @Override
        public MediaType constraint(CharSequence text, int from, int to, Constraint constraint, int slash,
                int subtypeEnd) {
            throw new AssertionError("constraint refusal called");
        }
    };

    /** What a parse came to, compared whole: the value, or the exception's type, codes, text, detail and message. */
    private record Outcome(Object value, Class<?> type, Object code, int index, String text, String detail,
            String message, MediaType mediaType) {
    }

    /**
     * The tables' texts, and a fuzz: each with characters changed, inserted or removed. Each test loops over them,
     * so that the fuzz is not counted as hundreds of tests.
     */
    private static final List<String> TEXTS = texts();

    private static List<String> texts() {
        List<String> seeds = new ArrayList<>(ConfigurableParserTest.MEDIA_TYPES);
        seeds.addAll(SyntaxReasonTest.ADMITTED);
        SyntaxReasonTest.REFUSED.forEach(refused -> seeds.add(refused.text()));
        seeds.addAll(List.of("a/b;x=1;y=2;z=3;X=4", "Application/LD+YAML", "text/plain; A=b"));
        List<String> texts = new ArrayList<>(seeds);
        Random random = new Random(1268);
        String alphabet = "aZ09/;= \t\"\\*+-.!#\u00e9\u0001xjsontml";
        for (int i = 0; i < 600; i++) {
            StringBuilder text = new StringBuilder(seeds.get(random.nextInt(seeds.size())));
            for (int n = 1 + random.nextInt(3); n > 0; n--) {
                char c = alphabet.charAt(random.nextInt(alphabet.length()));
                int at = text.isEmpty() ? 0 : random.nextInt(text.length());
                switch (random.nextInt(3)) {
                    case 0 -> text.insert(at, c);
                    case 1 -> {
                        if (!text.isEmpty()) {
                            text.setCharAt(at, c);
                        }
                    }
                    default -> {
                        if (!text.isEmpty()) {
                            text.deleteCharAt(at);
                        }
                    }
                }
            }
            texts.add(text.toString());
        }
        return List.copyOf(texts);
    }

    @ParameterizedTest
    @MethodSource("parsers")
    void withMediaTypeOfAndTheThrowingRefusalItIsParse(MediaTypeParser parser) {
        MediaTypeReader<MediaType> reader = parser.reader(MediaType::of, MediaTypeRefusal.throwing());
        for (String text : TEXTS) {
            String buffer = "{" + text + "}";
            int to = text.length() + 1;
            Outcome expected = outcome(() -> parser.parse(text));
            assertEquals(expected, outcome(() -> parser.parse(text, MediaType::of, MediaTypeRefusal.throwing())),
                    text);
            assertEquals(expected, outcome(() -> reader.read(text)), text);
            assertEquals(expected, outcome(() -> reader.read(new StringBuilder(text))), text);
            Outcome ranged = expected.type() != MediaTypeSyntaxException.class || expected.index() < 0 ? expected
                    : new Outcome(null, expected.type(), expected.code(), expected.index() + 1, expected.text(),
                            expected.detail(), expected.message(), null);
            assertEquals(ranged, outcome(() -> parser.parse(buffer, 1, to, MediaType::of,
                    MediaTypeRefusal.throwing())), text);
            assertEquals(ranged, outcome(() -> reader.read(buffer, 1, to)), text);
        }
    }

    @ParameterizedTest
    @MethodSource("parsers")
    void eachFunctionReceivesWhatTheExceptionCarries(MediaTypeParser parser) {
        for (String text : TEXTS) {
            String buffer = "{" + text + "}";
            int to = text.length() + 1;
            Recording recording = new Recording();
            Object answered = parser.parse(buffer, 1, to, recording, recording);
            try {
                MediaType parsed = parser.parse(text);
                assertEquals(List.of("value " + parsed), recording.calls, text);
                assertSame(Recording.VALUE, answered, text);
            } catch (MediaTypeSyntaxException e) {
                assertEquals(List.of("syntax " + e.reason() + " " + (e.index() < 0 ? -1 : e.index() + 1) + " "
                        + e.detail()), recording.calls, text);
                assertSame(Recording.SYNTAX, answered, text);
            } catch (MediaTypeConstraintException e) {
                assertEquals(List.of("constraint " + e.constraint() + " " + e.mediaType()), recording.calls, text);
                assertSame(Recording.CONSTRAINT, answered, text);
            }
            assertTrue(recording.texts.stream().allMatch(seen -> seen == buffer), "the caller's own sequence");
        }
    }

    @Test
    void aConstraintRefusalMayAcceptTheValue() {
        MediaTypeRefusal<MediaType> accepting = new MediaTypeRefusal<>() {
            @Override
            public MediaType syntax(CharSequence text, int from, int to, Reason reason, int index) {
                throw new AssertionError(reason);
            }

            @Override
            public MediaType constraint(CharSequence text, int from, int to, Constraint constraint, int slash,
                    int subtypeEnd) {
                return MediaType.of(text, from, to, slash, subtypeEnd);
            }
        };
        assertEquals(MediaType.parse("text/html;q=1"), JSON_ONLY.parse("Text/HTML; Q=1", MediaType::of, accepting));
        assertEquals(MediaType.parse("application/xml"), JSON_ONLY.reader(MediaType::of, accepting)
                .read("application/xml"));
    }

    /** One lambda serves a parser with no option set; a constraint, unanswered, is the library's exception. */
    @Test
    void aSyntaxLambdaLeavesTheConstraintToTheLibrary() {
        MediaTypeRefusal<String> lambda = (text, from, to, reason, index) -> "refused " + reason;
        assertEquals("refused NO_SLASH", MediaTypeParser.ANY.parse("texthtml", (t, f, to, s, e) -> "admitted",
                lambda));
        assertEquals("admitted", MediaTypeParser.ANY.parse("text/html", (t, f, to, s, e) -> "admitted", lambda));
        MediaTypeConstraintException e = assertThrows(MediaTypeConstraintException.class,
                () -> JSON_ONLY.parse("Text/HTML", (t, f, to, s, end) -> "admitted", lambda));
        assertEquals(outcome(() -> JSON_ONLY.parse("Text/HTML")), outcome(() -> {
            throw e;
        }));
    }

    @Test
    void aRefusalsReturnIsTheResultAndIsNotJudged() {
        MediaType html = MediaType.parse("text/html");
        MediaTypeRefusal<MediaType> replacing = new Sentinel<>(html);
        assertSame(html, JSON_ONLY.parse("text/html", MediaType::of, replacing));
        assertSame(html, JSON_ONLY.parse("not a media type", MediaType::of, replacing));
        assertSame(html, MediaTypeParser.ANY.parse("text/*", MediaType::of, replacing));
        MediaTypeRefusal<MediaType> nothing = new Sentinel<>(null);
        assertNull(JSON_ONLY.parse("text/html", MediaType::of, nothing));
        assertNull(JSON_ONLY.reader(MediaType::of, nothing).read("{text/html}", 1, 10));
        assertEquals(Optional.of(Constraint.TYPE), JSON_ONLY.violation(html), "what was returned was refused");
    }

    @Test
    void aValueFunctionMayReturnAnInstanceItHolds() {
        MediaType json = MediaType.parse("application/json");
        MediaTypeValue<MediaType> interned = (text, from, to, slash, subtypeEnd) ->
                subtypeEnd == to && slash - from == 11 && to - slash == 5
                        && text.subSequence(from, to).toString().equalsIgnoreCase("application/json") ? json
                        : MediaType.of(text, from, to, slash, subtypeEnd);
        assertSame(json, MediaTypeParser.ANY.parse("Application/JSON", interned, MediaTypeRefusal.throwing()));
        assertSame(json, JSON_ONLY.reader(interned, MediaTypeRefusal.throwing()).read("<application/json>", 1, 17));
        assertEquals(MediaType.parse("application/ld+json"), JSON_ONLY.parse("application/ld+json", interned,
                MediaTypeRefusal.throwing()));
        MediaTypeValue<String> named = (text, from, to, slash, subtypeEnd) -> text.subSequence(from, slash)
                .toString();
        assertEquals("Text", MediaTypeParser.ANY.parse("Text/html", named, new Sentinel<>("refused")));
        assertSame("refused", MediaTypeParser.ANY.parse("Text", named, new Sentinel<>("refused")));
    }

    @Test
    void theValueFunctionIsNotCalledWhereAConstraintRefuses() {
        MediaType html = MediaType.parse("text/html");
        assertSame(html, JSON_ONLY.parse("text/html", NOT_CALLED_VALUE, new Sentinel<>(html)));
        assertSame(html, JSON_ONLY.parse("application/json;a=b", NOT_CALLED_VALUE, new Sentinel<>(html)));
        assertSame(html, JSON_ONLY.reader(NOT_CALLED_VALUE, new Sentinel<>(html)).read("application/xml"));
        assertThrows(MediaTypeConstraintException.class,
                () -> JSON_ONLY.parse("text/html", NOT_CALLED_VALUE, MediaTypeRefusal.throwing()));
    }

    /** Binding functions leaves the parser as it was: its verdicts never reach a caller's function. */
    @ParameterizedTest
    @MethodSource("parsers")
    void theFormsThatStateAVerdictConsultNoCallersFunction(MediaTypeParser parser) {
        List<Optional<MediaType>> before = TEXTS.stream().map(parser::tryParse).toList();
        MediaTypeReader<MediaType> reader = parser.reader(NOT_CALLED_VALUE, NOT_CALLED_REFUSAL);
        assertSame(parser, reader.parser());
        for (int i = 0; i < TEXTS.size(); i++) {
            String text = TEXTS.get(i);
            Optional<MediaType> admitted = before.get(i);
            assertEquals(admitted, reader.parser().tryParse(text), text);
            assertEquals(admitted.isPresent(), reader.parser().isValid(text), text);
            if (MediaType.isValid(text)) {
                assertEquals(admitted.isEmpty(), reader.parser().violation(MediaType.parse(text)).isPresent(), text);
            }
        }
    }

    /** {@code MediaType.of} judges the components again, so a caller's arguments never make an invalid value. */
    @Test
    void ofRefusesWhatIsNotAMediaTypesComponents() {
        assertEquals(MediaType.parse("text/html;a=\"b\""), MediaType.of("<Text/HTML ; A=\"b\">", 1, 18, 5, 10));
        for (int[] at : new int[][] {{0, 9, 3, 9}, {0, 9, 4, 8}, {0, 9, 4, 10}, {0, 9, 9, 9}, {0, 4, 4, 9}}) {
            assertThrows(IllegalArgumentException.class,
                    () -> MediaType.of("text/html", at[0], at[1], at[2], at[3]), () -> Arrays.toString(at));
        }
        for (String text : List.of("*/html", "text/*", "te xt/html", "text/ht ml", "text/html;a", "text/html ",
                "text/html;a=1;A=2")) {
            int slash = text.indexOf('/');
            int end = MediaType.subtypeEnd(text, slash + 1, text.length());
            assertThrows(IllegalArgumentException.class, () -> MediaType.of(text, 0, text.length(), slash, end),
                    text);
        }
        assertThrows(IndexOutOfBoundsException.class, () -> MediaType.of("text/html", 0, 10, 4, 9));
        assertThrows(NullPointerException.class, () -> MediaType.of(null, 0, 0, 0, 0));
    }

    @Test
    void aReaderIsImmutableByConstruction() {
        assertTrue(Modifier.isFinal(MediaTypeReader.class.getModifiers()));
        for (Field field : MediaTypeReader.class.getDeclaredFields()) {
            assertTrue(Modifier.isFinal(field.getModifiers()) && Modifier.isPrivate(field.getModifiers()),
                    field::toString);
        }
    }

    @Test
    void aNullFunctionIsRefusedWhenItIsBoundAndNotAtTheFirstRead() {
        MediaTypeRefusal<MediaType> throwing = MediaTypeRefusal.throwing();
        assertEquals("value", assertThrows(NullPointerException.class,
                () -> JSON_ONLY.reader(null, throwing)).getMessage());
        assertEquals("refusal", assertThrows(NullPointerException.class,
                () -> JSON_ONLY.reader(MediaType::of, null)).getMessage());
        MediaTypeReader<MediaType> reader = JSON_ONLY.reader(MediaType::of, throwing);
        assertEquals("text", assertThrows(NullPointerException.class, () -> reader.read(null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> reader.read(null, 0, 0)).getMessage());
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read("text/html", 3, 2));
    }

    @Test
    void aNullArgumentIsRefusedPerCallWhateverTheText() {
        MediaTypeRefusal<MediaType> throwing = MediaTypeRefusal.throwing();
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> MediaTypeParser.ANY.parse(null, MediaType::of, throwing)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> JSON_ONLY.parse(null, 0, 0, null, null)).getMessage());
        assertEquals("value", assertThrows(NullPointerException.class,
                () -> MediaTypeParser.ANY.parse("text/html", null, throwing)).getMessage());
        assertEquals("refusal", assertThrows(NullPointerException.class,
                () -> JSON_ONLY.parse("text/html", 0, 9, MediaType::of, null)).getMessage());
        assertEquals("refusal", assertThrows(NullPointerException.class,
                () -> MediaTypeParser.ANY.parse("texthtml", MediaType::of, null)).getMessage());
        assertThrows(IndexOutOfBoundsException.class,
                () -> MediaTypeParser.ANY.parse("text/html", -1, 9, MediaType::of, throwing));
    }

    @Test
    void theThrowingRefusalIsOneInstanceForEveryValue() {
        MediaTypeRefusal<MediaType> mediaTypes = MediaTypeRefusal.throwing();
        MediaTypeRefusal<String> strings = MediaTypeRefusal.throwing();
        assertSame(mediaTypes, strings);
        MediaTypeSyntaxException e = assertThrows(MediaTypeSyntaxException.class,
                () -> MediaTypeParser.ANY.parse("<text/*>", 1, 7, (t, f, to, s, end) -> "a", strings));
        assertEquals(Reason.MEDIA_RANGE + " 6 text/*", e.reason() + " " + e.index() + " " + e.text());
    }

    private static Outcome outcome(Supplier<Object> parse) {
        try {
            return new Outcome(parse.get(), null, null, 0, null, null, null, null);
        } catch (MediaTypeSyntaxException e) {
            return new Outcome(null, e.getClass(), e.reason(), e.index(), e.text(), e.detail(), e.getMessage(), null);
        } catch (MediaTypeConstraintException e) {
            return new Outcome(null, e.getClass(), e.constraint(), 0, null, null, e.getMessage(), e.mediaType());
        }
    }

    /** A refusal that answers every refusal with the one value it holds. */
    private record Sentinel<T>(T answer) implements MediaTypeRefusal<T> {

        @Override
        public T syntax(CharSequence text, int from, int to, Reason reason, int index) {
            return answer;
        }

        @Override
        public T constraint(CharSequence text, int from, int to, Constraint constraint, int slash, int subtypeEnd) {
            return answer;
        }
    }

    /**
     * Both functions, recording each call's arguments and answering with a marker of which was called. A syntax
     * refusal is recorded with the detail its arguments word, and a value and a constraint with the media type its
     * components make.
     */
    private static final class Recording implements MediaTypeValue<Object>, MediaTypeRefusal<Object> {

        static final Object VALUE = new Object();
        static final Object SYNTAX = new Object();
        static final Object CONSTRAINT = new Object();

        final List<String> calls = new ArrayList<>();
        final List<CharSequence> texts = new ArrayList<>();

        @Override
        public Object of(CharSequence text, int from, int to, int slash, int subtypeEnd) {
            texts.add(text);
            calls.add("value " + MediaType.of(text, from, to, slash, subtypeEnd));
            return VALUE;
        }

        @Override
        public Object syntax(CharSequence text, int from, int to, Reason reason, int index) {
            texts.add(text);
            calls.add("syntax " + reason + " " + index + " "
                    + MediaTypeSyntaxException.detail(text, from, to, reason, index));
            return SYNTAX;
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, Constraint constraint, int slash,
                int subtypeEnd) {
            texts.add(text);
            calls.add("constraint " + constraint + " " + MediaType.of(text, from, to, slash, subtypeEnd));
            return CONSTRAINT;
        }
    }
}
