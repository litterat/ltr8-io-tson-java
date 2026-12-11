package io.ltr8.http;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The value function holding media types: a text gets the instance held exactly where its value equals one, and that
 * instance is what {@code parse} would have built in every respect but identity.
 */
class HeldMediaTypesTest {

    private static final MediaTypeParser JSON_ONLY = MediaType.parser().allowParameters(false).types("application")
            .suffixes("json").build();

    /** Spellings of {@code canonical} that {@code parse} reads to the one value. */
    private static List<String> spellings(String canonical) {
        String upper = canonical.toUpperCase(Locale.ROOT);
        String alternating = IntStream.range(0, canonical.length()).mapToObj(i -> String.valueOf(i % 2 == 0
                ? Character.toUpperCase(canonical.charAt(i)) : canonical.charAt(i))).collect(Collectors.joining());
        List<String> spellings = new ArrayList<>(List.of(canonical, upper, alternating, canonical + ";",
                canonical + "; ;", upper + ";"));
        int equals = canonical.indexOf('=');
        if (equals > 0) {
            String quoted = canonical.substring(0, equals + 1) + '"' + canonical.substring(equals + 1) + '"';
            spellings.addAll(List.of(canonical.replace(";", " ; "), canonical.replace(";", "\t;\t"),
                    canonical.replace(";", ";;"), quoted, quoted.toUpperCase(Locale.ROOT),
                    quoted.replace("utf-8", "utf\\-8")));
        }
        return spellings;
    }

    private static void sameInEveryRespectButIdentity(MediaType expected, MediaType actual, String text) {
        assertEquals(expected, actual, text);
        assertEquals(actual, expected, text);
        assertEquals(expected.hashCode(), actual.hashCode(), text);
        assertEquals(expected.toString(), actual.toString(), text);
        assertEquals(expected.type(), actual.type(), text);
        assertEquals(expected.subtype(), actual.subtype(), text);
        assertEquals(expected.suffix(), actual.suffix(), text);
        assertEquals(expected.parameters(), actual.parameters(), text);
        assertEquals(List.copyOf(expected.parameters().keySet()), List.copyOf(actual.parameters().keySet()), text);
    }

    @Test
    void everyCommonMediaTypeInEverySpellingIsTheInstanceHeld() {
        assertEquals(36, HeldMediaTypes.COMMON.mediaTypes().size());
        for (MediaType held : HeldMediaTypes.COMMON.mediaTypes()) {
            for (String text : spellings(held.toString())) {
                MediaType parsed = MediaType.parse(text);
                MediaType read = HeldMediaTypes.COMMON.parse(text);
                assertSame(held, read, text);
                sameInEveryRespectButIdentity(parsed, read, text);
                String buffer = "<" + text + ">";
                assertSame(held, MediaTypeParser.ANY.parse(buffer, 1, buffer.length() - 1, HeldMediaTypes.COMMON,
                        MediaTypeRefusal.throwing()), text);
                assertSame(held, MediaTypeParser.ANY.parse(new StringBuilder(text), HeldMediaTypes.COMMON,
                        MediaTypeRefusal.throwing()), text);
            }
        }
    }

    /** Over the fuzz and the spellings: the same outcome as {@code parse}, held exactly where the value is. */
    @Test
    void aTextGetsTheInstanceHeldExactlyWhereItsValueIsHeld() {
        List<String> texts = new ArrayList<>(CallerFunctionsTest.TEXTS);
        HeldMediaTypes.COMMON.mediaTypes().forEach(held -> texts.addAll(spellings(held.toString())));
        texts.addAll(List.of("application/json;charset=utf-16", "text/plain;charset=utf-8;format=flowed",
                "text/plain;charset=utf-8;charset=utf-8", "text/plain;charset=utf-8 ", "application/json ",
                "application/jso", "application/jsonx", "application/json;charset=\"utf-8", "application/json;q=1",
                "applicatio/njson", "text/plain;charset=\"utf-8\"x", "text/plain;charset=utf-8x",
                "text/plain;charset=\"utf-8x\"", "text/plain;charset=\"utf-\"", "text/plain;charsex=utf-8"));
        for (String text : texts) {
            Object expected = outcome(() -> MediaType.parse(text));
            Object actual = outcome(() -> HeldMediaTypes.COMMON.parse(text));
            assertEquals(expected, actual, text);
            if (actual instanceof MediaType read) {
                sameInEveryRespectButIdentity((MediaType) expected, read, text);
                boolean held = HeldMediaTypes.COMMON.mediaTypes().stream().anyMatch(read::equals);
                assertEquals(held, HeldMediaTypes.COMMON.mediaTypes().stream().anyMatch(m -> m == read), text);
            }
        }
    }

    /** What a parse refuses, the value function given the same arguments refuses as {@link MediaType#of} does. */
    @Test
    void argumentsAParseWouldNotGiveAreRefusedAsMediaTypeOfRefusesThem() {
        Random random = new Random(1268);
        List<String> texts = new ArrayList<>(CallerFunctionsTest.TEXTS);
        HeldMediaTypes.COMMON.mediaTypes().forEach(held -> texts.addAll(spellings(held.toString())));
        texts.addAll(List.of("application/json ", "text/plain;charset=utf-8 ", "text/plain;charset=utf-8;charset=utf-8",
                "application/json;,", "application/jsonx"));
        for (String text : texts) {
            for (int n = 0; n < 20; n++) {
                int slash = random.nextInt(text.length() + 2) - 1;
                int subtypeEnd = random.nextInt(text.length() + 2) - 1;
                int to = n % 2 == 0 ? text.length() : Math.max(0, Math.min(text.length(), subtypeEnd + 1));
                Object expected = outcome(() -> MediaType.of(text, 0, to, slash, subtypeEnd));
                Object actual = outcome(() -> HeldMediaTypes.COMMON.of(text, 0, to, slash, subtypeEnd));
                assertEquals(expected, actual, text + " " + slash + " " + subtypeEnd);
            }
        }
        assertThrows(IllegalArgumentException.class, () -> HeldMediaTypes.COMMON.of("application/json ", 0, 17, 11, 16));
        assertThrows(IllegalArgumentException.class, () -> HeldMediaTypes.COMMON.of("application/json", 0, 16, 12, 16));
        assertThrows(IndexOutOfBoundsException.class, () -> HeldMediaTypes.COMMON.of("application/json", 0, 17, 11, 16));
    }

    @Test
    void theCallersOwnSetComparesParametersAsAMap() {
        MediaType flowed = MediaType.parse("text/plain;format=flowed;charset=utf-8");
        MediaType boundary = MediaType.parse("multipart/form-data;boundary=AbC");
        HeldMediaTypes held = HeldMediaTypes.holding(flowed, boundary);
        assertEquals(List.of(flowed, boundary), List.copyOf(held.mediaTypes()));
        assertSame(flowed, held.parse("Text/Plain; Charset=\"UTF-8\" ; FORMAT=flowed"));
        assertSame(boundary, held.parse("multipart/form-data;boundary=\"AbC\""));
        for (String miss : List.of("text/plain;format=Flowed;charset=utf-8", "text/plain;format=flowed",
                "text/plain;charset=utf-8", "multipart/form-data;boundary=abc", "multipart/form-data",
                "application/json")) {
            MediaType read = held.parse(miss);
            assertEquals(MediaType.parse(miss), read, miss);
            assertNotSame(flowed, read, miss);
            assertNotSame(boundary, read, miss);
        }
        assertThrows(IllegalArgumentException.class,
                () -> held.of("text/plain;format=flowed;format=flowed", 0, 38, 4, 10));
    }

    @Test
    void ofTwoEqualTheFirstIsHeld() {
        MediaType first = MediaType.parse("text/plain");
        MediaType second = MediaType.parse("TEXT/PLAIN");
        HeldMediaTypes held = HeldMediaTypes.holding(List.of(first, second));
        assertEquals(1, held.mediaTypes().size());
        assertSame(first, held.parse("text/plain"));
        assertSame(first, held.mediaTypes().iterator().next());
    }

    @Test
    void anEmptySetHoldsNothing() {
        HeldMediaTypes none = HeldMediaTypes.holding(List.of());
        assertEquals(MediaType.parse("text/plain"), none.parse("text/plain"));
        assertTrue(none.mediaTypes().isEmpty());
    }

    @Test
    void whatHoldingRefuses() {
        assertThrows(NullPointerException.class, () -> HeldMediaTypes.holding((MediaType) null));
        assertThrows(NullPointerException.class, () -> HeldMediaTypes.holding((List<MediaType>) null));
        String many = IntStream.range(0, 65).mapToObj(i -> "p" + i + "=1").collect(Collectors.joining(";", "a/b;", ""));
        assertThrows(IllegalArgumentException.class, () -> HeldMediaTypes.holding(MediaType.parse(many)));
        MediaType sixtyFour = MediaType.parse(many.substring(0, many.lastIndexOf(';')));
        HeldMediaTypes held = HeldMediaTypes.holding(sixtyFour);
        List<String> parameters = new ArrayList<>(List.of(many.substring(4, many.lastIndexOf(';')).split(";")));
        Collections.reverse(parameters);
        assertSame(sixtyFour, held.parse("a/b;" + String.join(";", parameters)));
        assertThrows(UnsupportedOperationException.class, () -> held.mediaTypes().clear());
    }

    @Test
    void aConfiguredParserAndAReaderReadThroughIt() {
        MediaType problem = HeldMediaTypes.COMMON.parse("application/problem+json");
        MediaTypeReader<MediaType> reader = JSON_ONLY.reader(HeldMediaTypes.COMMON, MediaTypeRefusal.throwing());
        assertSame(problem, reader.read("Application/Problem+JSON"));
        assertSame(problem, JSON_ONLY.parse("{application/problem+json}", 1, 25, HeldMediaTypes.COMMON,
                MediaTypeRefusal.throwing()));
        assertEquals(MediaType.parse("application/hal+json"), reader.read("application/hal+json"));
        assertThrows(MediaTypeConstraintException.class, () -> reader.read("application/xml"));
        assertThrows(MediaTypeSyntaxException.class, () -> HeldMediaTypes.COMMON.parse("application/*"));
    }

    /** The value, or what was thrown, compared by its type, message and, for a syntax refusal, reason and index. */
    private static Object outcome(Supplier<MediaType> parse) {
        try {
            return parse.get();
        } catch (MediaTypeSyntaxException e) {
            return List.of(e.getClass(), e.reason(), e.index(), e.getMessage());
        } catch (RuntimeException e) {
            return e.getClass();
        }
    }
}
