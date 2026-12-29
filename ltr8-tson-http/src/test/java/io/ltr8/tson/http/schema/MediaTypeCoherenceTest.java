package io.ltr8.tson.http.schema;

import io.ltr8.http.MediaType;
import io.ltr8.http.MediaTypeFormat;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link MediaTypeType#coherenceCheck}: each entry of {@code types} is an RFC 6838 {@code restricted-name}, each of
 * {@code suffixes} one holding no {@code +}, and neither list is empty -- the rules
 * {@link io.ltr8.http.MediaTypeFormat.Builder#build} holds, so that a coherent body always builds its reader's parser.
 */
class MediaTypeCoherenceTest {

    private static final String LONGEST = "x".repeat(127);

    private static List<String> types(String... names) {
        return new MediaTypeType(MediaTypeType.SPEC, false, Optional.of(List.of(names)), Optional.empty())
                .coherenceCheck();
    }

    private static List<String> suffixes(String... names) {
        return new MediaTypeType(MediaTypeType.SPEC, false, Optional.empty(), Optional.of(List.of(names)))
                .coherenceCheck();
    }

    private static String notAName(String facet, String name) {
        return facet + " holds '" + name + "', which is not an RFC 6838 name";
    }

    private static String plus(String name) {
        return "suffixes holds '" + name + "', and a suffix is the text after a subtype's last '+'";
    }

    @Test
    void aSuffixIsARestrictedName() {
        assertAll(List.of("json;", "json;a=b", "json ;", "json\t;x=y", "", "-json", ".json", "_json", "a/b",
                "jéson", "x".repeat(128)).stream().map(name -> () ->
                assertEquals(List.of(notAName("suffixes", name)), suffixes(name), name)));
    }

    @Test
    void aSuffixHoldingAPlusIsToldThatOnce() {
        for (String name : List.of("ld+json", "+json", "a+b;", "a/b+c", "json+")) {
            assertEquals(List.of(plus(name)), suffixes(name), name);
        }
    }

    @Test
    void aSuffixOfUpTo127CharactersIsCoherent() {
        for (String name : List.of("json", "xml", "json-seq", "sqlite3", "a.b", "x".repeat(126), LONGEST)) {
            assertEquals(List.of(), suffixes(name), name);
        }
    }

    @Test
    void aTypeIsARestrictedName() {
        assertAll(List.of("", "*", "-text", "a/b", "a;b", "a b", "téxt", "x".repeat(128)).stream()
                .map(name -> () -> assertEquals(List.of(notAName("types", name)), types(name), name)));
        for (String name : List.of("text", "application", "vnd.a-b_c", "a+b", "X-Custom", LONGEST)) {
            assertEquals(List.of(), types(name), name);
        }
    }

    @Test
    void anEmptyListAdmitsNothing() {
        assertEquals(List.of("types is empty, so no media type is admitted"), types());
        assertEquals(List.of("suffixes is empty, so no media type is admitted"), suffixes());
    }

    @Test
    void eachEntryIsJudgedAndReportedInOrder() {
        assertEquals(List.of(notAName("types", "*"), notAName("suffixes", "-x"), plus("a+b")),
                new MediaTypeType(MediaTypeType.SPEC, false, Optional.of(List.of("text", "*")),
                        Optional.of(List.of("json", "-x", "a+b"))).coherenceCheck());
    }

    /**
     * A body coherence accepts builds its reader's parser, and one it refuses does not. The sentences differ: the
     * library quotes a refused name by its log-safe rule, and coherence words a schema author's name as TSON does.
     */
    @Test
    void coherenceAgreesWithTheLibraryParser() {
        List<String> names = List.of("json", "text", "vnd.a-b_c", "a+b", "+json", "ld+json", "json;", "json ;", "",
                "-json", ".json", "_json", "*", "a/b", "a b", "jéson", "x".repeat(126), LONGEST,
                "x".repeat(128));
        assertAll(names.stream().flatMap(name -> java.util.stream.Stream.of(
                () -> assertEquals(refused(() -> MediaTypeFormat.builder().types(name).build()), types(name).size(),
                        "types " + name),
                () -> assertEquals(refused(() -> MediaTypeFormat.builder().suffixes(name).build()), suffixes(name).size(),
                        "suffixes " + name))));
    }

    /** One where {@code build} refuses, as the one violation coherence would report, or none. */
    private static int refused(Runnable build) {
        try {
            build.run();
            return 0;
        } catch (IllegalArgumentException e) {
            return 1;
        }
    }
}
