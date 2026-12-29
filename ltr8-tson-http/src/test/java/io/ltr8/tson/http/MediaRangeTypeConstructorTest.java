package io.ltr8.tson.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.http.AcceptFormat;
import io.ltr8.http.MediaRange;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.http.MediaRangeTypeConstructor.MediaRangeAtom;
import io.ltr8.tson.http.schema.MediaRangeType;
import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MediaRangeTypeConstructorTest {

    /** {@code media_range}, the library's named atom. */
    private static final MediaRangeAtom RANGE =
            (MediaRangeAtom) TsonHttp.LIBRARY.atoms().constructors().instance("media_range");

    /** One past the format's default bound of 1,024 code points. */
    private static final String TOO_LONG = "text/html;a=" + "b".repeat(1_013);

    private static MediaRange value(String text) {
        return AcceptFormat.STANDARD.readMediaRange(text);
    }

    private static void assertSameRefusal(RuntimeException expected, RuntimeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
    }

    @Test
    void mediaRangeIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(MediaRangeAtom.class, RANGE.getClass());
        assertSame(MediaRangeType.UNCONSTRAINED, RANGE.definition());
        assertSame(MediaRangeType.class, MediaRangeTypeConstructor.builder().build().definitionClass());
        assertSame(MediaRange.class, RANGE.naturalType());
    }

    @Test
    void eachFormOfARangeReadsWithItsParametersAndWeight() {
        MediaRange any = RANGE.read("*/*");
        assertEquals(List.of("*", "*", Map.of(), 1_000), List.of(any.type(), any.subtype(), any.parameters(),
                any.weight()));
        MediaRange text = RANGE.read("Text/*;q=0.5");
        assertEquals(List.of("text", "*", Map.of(), 500), List.of(text.type(), text.subtype(), text.parameters(),
                text.weight()));
        MediaRange html = RANGE.read("text/HTML; Level=1; Q=0.25");
        assertEquals(List.of("text", "html", Map.of("level", "1"), 250), List.of(html.type(), html.subtype(),
                html.parameters(), html.weight()));
        assertEquals(0, RANGE.read("application/json;q=0").weight());
    }

    /** A media type's text is a range of that one type, weight 1. */
    @Test
    void aMediaTypeIsAMediaRange() {
        assertEquals(value("application/ld+json;charset=utf-8;q=1"), RANGE.read("Application/LD+JSON; Charset=UTF-8"));
    }

    @Test
    void theNaturalWriteIsTheCanonicalText() {
        StringBuilder sink = new StringBuilder("t=");
        RANGE.write(sink, value("Text/HTML; Q=0.500; b=\"x y\"; A=1"));
        assertEquals("t=text/html;a=1;b=\"x y\";q=0.5", sink.toString());
        sink.setLength(0);
        RANGE.write(sink, value("*/*;q=1.000"));
        assertEquals("*/*", sink.toString());
    }

    @Test
    void twoSpellingsOfOneRangeAreOneValue() {
        assertEquals(RANGE.identity(RANGE.read("Text/HTML; Q=0.500; Charset=UTF-8")),
                RANGE.identity(RANGE.read("text/html;charset=\"utf-8\";q=0.5")));
        assertEquals(RANGE.identity(RANGE.read("text/*")), RANGE.identity(RANGE.read("text/*;q=1")));
        assertNotEquals(RANGE.identity(RANGE.read("text/html")), RANGE.identity(RANGE.read("text/html;q=0.9")));
        assertNotEquals(RANGE.identity(RANGE.read("text/html")), RANGE.identity(RANGE.read("text/html;level=1")));
    }

    @Test
    void aMediaRangePositionBindsTheNaturalReadAndWrite() throws Throwable {
        MethodHandle read = TextReads.bind(RANGE, MediaRange.class);
        assertEquals(MethodType.methodType(MediaRange.class, CharSequence.class), read.type());
        assertEquals(value("text/*;q=0.8"), (MediaRange) read.invokeExact((CharSequence) "TEXT/*; q=0.80"));
        MethodHandle write = RANGE.bindWriterTo(MediaRange.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, MediaRange.class), write.type());
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, value("TEXT/*; q=0.80"));
        assertEquals("text/*;q=0.8", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(RANGE, String.class);
        MethodHandle write = RANGE.bindWriterTo(String.class);
        assertEquals(MethodType.methodType(String.class, CharSequence.class), read.type());
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, String.class), write.type());
        for (String text : List.of("*/*", "Text/*; Q=0.500", "text/html; Charset=UTF-8", "a/b;x=\"q\";q=0")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
    }

    /** {@code Accept} is a list of ranges; this type is one of them, so a text of two is refused both ways. */
    @Test
    void aTextOfTwoRangesIsNoRange() throws Throwable {
        String two = "text/html, text/plain";
        AtomParseException refused = assertThrows(AtomParseException.class, () -> RANGE.read(two));
        MethodHandle read = TextReads.bind(RANGE, String.class);
        assertSameRefusal(refused, assertThrows(AtomParseException.class,
                () -> { String unused = (String) read.invokeExact((CharSequence) two); }));
        MethodHandle write = RANGE.bindWriterTo(String.class);
        StringBuilder sink = new StringBuilder("t=");
        assertSameRefusal(refused, assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, two); }));
        assertEquals("t=", sink.toString());
    }

    @Test
    void aRefusedTextIsRefusedAlikeOnReadOnTheBoundReadAndOnTheTextWrite() throws Throwable {
        for (String text : List.of("texthtml", "*/html", "text/h\u00E9tml", "text/html;a=1;A=2", "text/html;q=1.5",
                "text/html;q=\"0.5\"", "text/html ", "", TOO_LONG)) {
            RuntimeException refused = assertThrows(RuntimeException.class, () -> RANGE.read(text), text);
            MethodHandle read = TextReads.bind(RANGE, MediaRange.class);
            assertSameRefusal(refused, assertThrows(RuntimeException.class,
                    () -> { MediaRange unused = (MediaRange) read.invokeExact((CharSequence) text); }));
            MethodHandle readText = TextReads.bind(RANGE, String.class);
            assertSameRefusal(refused, assertThrows(RuntimeException.class,
                    () -> { String unused = (String) readText.invokeExact((CharSequence) text); }));
            MethodHandle write = RANGE.bindWriterTo(String.class);
            StringBuilder sink = new StringBuilder();
            assertSameRefusal(refused, assertThrows(RuntimeException.class,
                    () -> { write.invokeExact(sink, text); }));
            assertEquals(0, sink.length());
        }
    }

    /** The format's own bound applies to one range: 1,024 code points, refused as a limit and not judged. */
    @Test
    void aRangePastTheFormatsBoundIsALimitRefusal() {
        String longest = TOO_LONG.substring(1);
        assertEquals(1_024, longest.length());
        assertEquals(1_000, RANGE.read(longest).weight());
        LimitExceededException refused = assertThrows(LimitExceededException.class, () -> RANGE.read(TOO_LONG));
        assertTrue(refused.getMessage().startsWith("a media_range longer than this processor reads (1024 code "
                + "points)"), refused.getMessage());
    }

    @Test
    void aSliceInTheMiddleOfALongerTextReadsAsThatTextAlone() {
        assertEquals(RANGE.read("text/*;q=0.5"), RANGE.read("t=text/*;q=0.5,", 2, 14));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        assertEquals(Set.of(MediaRange.class, String.class), RANGE.readTypes());
        assertEquals(Set.of(MediaRange.class, String.class), RANGE.writeTypes());
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(RANGE, Integer.class)).getMessage();
        assertTrue(refusal.contains("io.ltr8.http.MediaRange") && refusal.contains("java.lang.String"), refusal);
        assertThrows(AtomBindException.class, () -> RANGE.bindWriterTo(byte[].class));
    }

    @Test
    void theFactsFollowTheDefinition() {
        RuntimeAtom<MediaRangeType, MediaRange> range = RANGE;
        assertEquals(AtomCarriage.STRING, range.carriage());
    }
}
