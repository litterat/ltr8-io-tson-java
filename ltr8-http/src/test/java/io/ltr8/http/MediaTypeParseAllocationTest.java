package io.ltr8.http;

import static io.ltr8.http.AllocationProbe.sink;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a parse of a media type allocates: on success, beyond the value it returns; on a refusal, by the throwing
 * form and by the forms that do not throw. The README's table states these figures, and this test holds each.
 *
 * <p>The text is read in place, so a {@code String}, another {@link CharSequence} and a range of a larger buffer cost
 * the same, and each is measured.
 */
class MediaTypeParseAllocationTest {

    /** A media type's value as the parse builds it: its constructor is private, so it is reached by a handle. */
    private static final MethodHandle MEDIA_TYPE;

    static {
        try {
            MEDIA_TYPE = MethodHandles.privateLookupIn(MediaType.class, MethodHandles.lookup()).findConstructor(
                    MediaType.class, MethodType.methodType(void.class, String.class, String.class, Map.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static final String HTML = "text/html;charset=utf-8";
    private static final StringBuilder HTML_BUILDER = new StringBuilder(HTML);
    private static final String HTML_SPELLED = "Text/HTML; Charset=\"UTF-8\"";
    private static final String HTML_QUOTED = "text/html;charset=\"utf-8\"";
    private static final String JSON = "application/json";
    private static final String REFUSED = "text/html;charset";
    private static final MediaTypeParser JSON_ONLY = MediaType.parser().allowParameters(false).types("application")
            .suffixes("json").build();
    private static final String LD_JSON = "application/ld+json";
    private static final String HAL_JSON = "application/hal+json";
    private static final String HAL_JSON_IN_BUFFER = "type=" + HAL_JSON + ";";
    private static final String XML = "application/xml";
    private static final String TWO = "text/plain;a=1;b=2";
    private static final String REPEATED = "text/plain;a=1;A=2";

    private static final String LD_JSON_IN_BUFFER = "type=" + LD_JSON + ";";
    private static final int FROM = LD_JSON_IN_BUFFER.indexOf('=') + 1;
    private static final int TO = LD_JSON_IN_BUFFER.length() - 1;
    private static final StringBuilder LD_JSON_BUILDER = new StringBuilder(LD_JSON);
    private static final String REFUSED_IN_BUFFER = "type=" + REFUSED + ",";
    private static final int REFUSED_TO = REFUSED_IN_BUFFER.length() - 1;
    private static final StringBuilder REFUSED_BUILDER = new StringBuilder(REFUSED);
    private static final String XML_IN_BUFFER = "type=" + XML + ";";
    private static final int XML_TO = XML_IN_BUFFER.length() - 1;
    private static final StringBuilder XML_BUILDER = new StringBuilder(XML);

    /** A text with a second parameter holds the names read, so that a repeat is found: the set and the names. */
    private static final long TWO_PARAMETERS = 400;

    private static final MediaType LD_JSON_HELD = MediaType.parse(LD_JSON);
    /** A value function that returns the instance it holds for the one media type it knows, compared in place. */
    private static final MediaTypeValue<MediaType> HELD = (text, from, to, slash, subtypeEnd) ->
            subtypeEnd == to && isLdJson(text, from, to) ? LD_JSON_HELD
                    : MediaType.of(text, from, to, slash, subtypeEnd);
    /** A refusal function that answers every refusal with a sentinel it holds. */
    private static final MediaTypeRefusal<MediaType> SENTINEL = new MediaTypeRefusal<>() {
        @Override
        public MediaType syntax(CharSequence text, int from, int to, MediaTypeSyntaxException.Reason reason,
                int index) {
            return LD_JSON_HELD;
        }

        @Override
        public MediaType constraint(CharSequence text, int from, int to,
                MediaTypeConstraintException.Constraint constraint, int slash, int subtypeEnd) {
            return LD_JSON_HELD;
        }
    };
    private static final MediaTypeReader<MediaType> THROWING_READER = JSON_ONLY.reader(MediaType::of,
            MediaTypeRefusal.throwing());
    private static final MediaTypeReader<MediaType> HELD_READER = JSON_ONLY.reader(HELD, SENTINEL);

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @BeforeAll
    static void eachValueIsBuiltAsTheParseBuildsIt() {
        assertEquals(MediaType.parse(HTML), html());
        assertEquals(MediaType.parse(HTML_SPELLED), html());
        assertEquals(MediaType.parse(HTML_QUOTED), html());
        assertEquals(MediaType.parse(JSON), json());
        assertEquals(MediaType.parse(LD_JSON), ldJson());
        assertEquals(MediaType.parse(LATIN1), latin1());
    }

    private static MediaType mediaType(String type, String subtype, Map<String, String> parameters) {
        try {
            return (MediaType) MEDIA_TYPE.invokeExact(type, subtype, parameters);
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    /** {@code text/html;charset=utf-8}, from the substrings the parse takes and the name it holds. */
    private static MediaType html() {
        Map<String, String> parameters = new TreeMap<>();
        parameters.put("charset", HTML.substring(18));
        return mediaType(HTML.substring(0, 4), HTML.substring(5, 9), parameters);
    }

    private static MediaType json() {
        return mediaType(JSON.substring(0, 11), JSON.substring(12), Map.of());
    }

    private static MediaType ldJson() {
        return mediaType(LD_JSON.substring(0, 11), LD_JSON.substring(12), Map.of());
    }

    private static boolean isLdJson(CharSequence text, int from, int to) {
        if (to - from != LD_JSON.length()) {
            return false;
        }
        for (int i = from; i < to; i++) {
            if (Character.toLowerCase(text.charAt(i)) != LD_JSON.charAt(i - from)) {
                return false;
            }
        }
        return true;
    }

    @Test
    void mediaType() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Media type");
        Runnable html = () -> sink = html();
        ledger.noneBeyond("MediaType.parse \"" + HTML + "\"", () -> sink = MediaType.parse(HTML), html);
        ledger.noneBeyond("MediaType.parse StringBuilder", () -> sink = MediaType.parse(HTML_BUILDER), html);
        ledger.noneBeyond("MediaType.parse \"" + HTML_QUOTED + "\"", () -> sink = MediaType.parse(HTML_QUOTED), html);
        ledger.beyondAtMost("MediaType.parse \"" + HTML_SPELLED + "\"", () -> sink = MediaType.parse(HTML_SPELLED),
                html, 180);
        ledger.noneBeyond("MediaType.parse \"" + JSON + "\"", () -> sink = MediaType.parse(JSON),
                () -> sink = json());
        ledger.throwsAtMost("MediaType.parse refused \"" + REFUSED + "\"", MediaTypeSyntaxException.class,
                () -> sink = MediaType.parse(REFUSED), 3660);
        ledger.beyondAtMost("MediaType.tryParse", () -> sink = MediaType.tryParse(HTML), html, 20);
        ledger.none("MediaType.isValid", () -> sink = MediaType.isValid(HTML));
        ledger.none("MediaType.tryParse refused", () -> sink = MediaType.tryParse(REFUSED));
        ledger.none("MediaType.isValid refused", () -> sink = MediaType.isValid(REFUSED));
        ledger.atMost("MediaType.isValid \"" + TWO + "\"", () -> sink = MediaType.isValid(TWO), TWO_PARAMETERS);
        ledger.atMost("MediaType.isValid refused \"" + REPEATED + "\"", () -> sink = MediaType.isValid(REPEATED),
                TWO_PARAMETERS);

        ledger.noneBeyond("MediaTypeParser.ANY.parse", () -> sink = MediaTypeParser.ANY.parse(HTML), html);
        ledger.beyondAtMost("MediaTypeParser.ANY.tryParse", () -> sink = MediaTypeParser.ANY.tryParse(HTML), html, 20);
        ledger.none("MediaTypeParser.ANY.isValid", () -> sink = MediaTypeParser.ANY.isValid(HTML));
        ledger.throwsAtMost("MediaTypeParser.ANY.parse refused", MediaTypeSyntaxException.class,
                () -> sink = MediaTypeParser.ANY.parse(REFUSED), 3660);
        ledger.none("MediaTypeParser.ANY.tryParse refused", () -> sink = MediaTypeParser.ANY.tryParse(REFUSED));
        ledger.none("MediaTypeParser.ANY.isValid refused", () -> sink = MediaTypeParser.ANY.isValid(REFUSED));

        Runnable ldJson = () -> sink = ldJson();
        String configured = "no parameters, types(application), suffixes(json)";
        ledger.noneBeyond(configured + " .parse \"" + LD_JSON + "\"", () -> sink = JSON_ONLY.parse(LD_JSON), ldJson);
        ledger.beyondAtMost(configured + " .tryParse", () -> sink = JSON_ONLY.tryParse(LD_JSON), ldJson, 20);
        ledger.none(configured + " .isValid", () -> sink = JSON_ONLY.isValid(LD_JSON));
        ledger.throwsAtMost(configured + " .parse refused \"" + REFUSED + "\"", MediaTypeSyntaxException.class,
                () -> sink = JSON_ONLY.parse(REFUSED), 3660);
        ledger.none(configured + " .tryParse refused", () -> sink = JSON_ONLY.tryParse(REFUSED));
        ledger.none(configured + " .isValid refused", () -> sink = JSON_ONLY.isValid(REFUSED));
        ledger.throwsAtMost(configured + " .parse refused \"" + XML + "\"", MediaTypeConstraintException.class,
                () -> sink = JSON_ONLY.parse(XML), 4250);
        ledger.none(configured + " .tryParse refused \"" + XML + "\"", () -> sink = JSON_ONLY.tryParse(XML));
        ledger.none(configured + " .isValid refused \"" + XML + "\"", () -> sink = JSON_ONLY.isValid(XML));
    }

    /**
     * The forms given the caller's functions, per call and bound once: with {@code MediaType::of}, the media type
     * and nothing else; with functions that return an instance they hold, nothing on success and nothing on either
     * refusal; with {@link MediaTypeRefusal#throwing()}, what {@code parse} costs.
     */
    @Test
    void callerFunctions() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Media type, the caller's functions");
        Runnable ldJson = () -> sink = ldJson();
        MediaTypeRefusal<MediaType> throwing = MediaTypeRefusal.throwing();
        String configured = "no parameters, types(application), suffixes(json)";

        ledger.noneBeyond("MediaTypeParser.ANY.parse, MediaType::of",
                () -> sink = MediaTypeParser.ANY.parse(HTML, MediaType::of, throwing), () -> sink = html());
        ledger.noneBeyond(configured + " .parse, MediaType::of",
                () -> sink = JSON_ONLY.parse(LD_JSON, MediaType::of, throwing), ldJson);
        ledger.noneBeyond(configured + " .parse ranged, MediaType::of",
                () -> sink = JSON_ONLY.parse(LD_JSON_IN_BUFFER, FROM, TO, MediaType::of, throwing), ldJson);
        ledger.noneBeyond(configured + " .parse StringBuilder, MediaType::of",
                () -> sink = JSON_ONLY.parse(LD_JSON_BUILDER, MediaType::of, throwing), ldJson);
        ledger.noneBeyond("bound reader .read, MediaType::of", () -> sink = THROWING_READER.read(LD_JSON), ldJson);
        ledger.noneBeyond("bound reader .read ranged, MediaType::of",
                () -> sink = THROWING_READER.read(LD_JSON_IN_BUFFER, FROM, TO), ldJson);
        ledger.noneBeyond("bound reader .read StringBuilder, MediaType::of",
                () -> sink = THROWING_READER.read(LD_JSON_BUILDER), ldJson);

        ledger.none(configured + " .parse, a held value", () -> sink = JSON_ONLY.parse(LD_JSON, HELD, SENTINEL));
        ledger.none(configured + " .parse ranged, a held value",
                () -> sink = JSON_ONLY.parse(LD_JSON_IN_BUFFER, FROM, TO, HELD, SENTINEL));
        ledger.none(configured + " .parse StringBuilder, a held value",
                () -> sink = JSON_ONLY.parse(LD_JSON_BUILDER, HELD, SENTINEL));
        ledger.none("bound reader .read, a held value", () -> sink = HELD_READER.read(LD_JSON));
        ledger.none("bound reader .read ranged, a held value",
                () -> sink = HELD_READER.read(LD_JSON_IN_BUFFER, FROM, TO));
        ledger.none("bound reader .read StringBuilder, a held value", () -> sink = HELD_READER.read(LD_JSON_BUILDER));

        ledger.none("MediaTypeParser.ANY.parse refused, a held sentinel",
                () -> sink = MediaTypeParser.ANY.parse(REFUSED, HELD, SENTINEL));
        ledger.none(configured + " .parse refused, a held sentinel",
                () -> sink = JSON_ONLY.parse(REFUSED, HELD, SENTINEL));
        ledger.none("bound reader .read refused, a held sentinel", () -> sink = HELD_READER.read(REFUSED));
        ledger.none("bound reader .read ranged refused, a held sentinel",
                () -> sink = HELD_READER.read(REFUSED_IN_BUFFER, FROM, REFUSED_TO));
        ledger.none("bound reader .read StringBuilder refused, a held sentinel",
                () -> sink = HELD_READER.read(REFUSED_BUILDER));

        ledger.none(configured + " .parse constraint refused, a held sentinel",
                () -> sink = JSON_ONLY.parse(XML, HELD, SENTINEL));
        ledger.none("bound reader .read constraint refused, a held sentinel", () -> sink = HELD_READER.read(XML));
        ledger.none("bound reader .read ranged constraint refused, a held sentinel",
                () -> sink = HELD_READER.read(XML_IN_BUFFER, FROM, XML_TO));
        ledger.none("bound reader .read StringBuilder constraint refused, a held sentinel",
                () -> sink = HELD_READER.read(XML_BUILDER));
        ledger.atMost("MediaTypeParser.ANY.parse refused \"" + REPEATED + "\", a held sentinel",
                () -> sink = MediaTypeParser.ANY.parse(REPEATED, HELD, SENTINEL), TWO_PARAMETERS);

        ledger.throwsAtMost("MediaTypeParser.ANY.parse refused, throwing()", MediaTypeSyntaxException.class,
                () -> sink = MediaTypeParser.ANY.parse(REFUSED, MediaType::of, throwing), 3660);
        ledger.throwsAtMost(configured + " .parse constraint refused, throwing()",
                MediaTypeConstraintException.class, () -> sink = JSON_ONLY.parse(XML, MediaType::of, throwing), 4250);
        ledger.throwsAtMost("bound reader .read refused, throwing()", MediaTypeSyntaxException.class,
                () -> sink = THROWING_READER.read(REFUSED), 3660);
        ledger.throwsAtMost("bound reader .read constraint refused, throwing()", MediaTypeConstraintException.class,
                () -> sink = THROWING_READER.read(XML), 4250);
    }

    private static final String JSON_IN_BUFFER = "type=" + JSON + ";";
    private static final int JSON_TO = JSON_IN_BUFFER.length() - 1;
    private static final StringBuilder JSON_BUILDER = new StringBuilder(JSON);
    private static final String PROBLEM = "Application/Problem+JSON";
    private static final String LATIN1 = "text/html;charset=iso-8859-1";
    private static final HeldMediaTypes BOUNDARY = HeldMediaTypes.holding(MediaType.parse(
            "multipart/form-data;boundary=AbC"));
    private static final MediaTypeReader<MediaType> COMMON_READER = MediaTypeParser.ANY.reader(HeldMediaTypes.COMMON,
            MediaTypeRefusal.throwing());
    private static final MediaTypeReader<MediaType> COMMON_JSON_READER = JSON_ONLY.reader(HeldMediaTypes.COMMON,
            MediaTypeRefusal.throwing());

    /** {@code text/html;charset=iso-8859-1}, from the substrings the parse takes and the name it holds. */
    private static MediaType latin1() {
        Map<String, String> parameters = new TreeMap<>();
        parameters.put("charset", LATIN1.substring(18));
        return mediaType(LATIN1.substring(0, 4), LATIN1.substring(5, 9), parameters);
    }

    /**
     * {@link HeldMediaTypes}: a text equal to a media type held allocates nothing, in any spelling and through any
     * form; one equal to none allocates the value {@code parse} builds and nothing else.
     */
    @Test
    void heldMediaTypes() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Media type, held");
        MediaTypeRefusal<MediaType> throwing = MediaTypeRefusal.throwing();
        HeldMediaTypes common = HeldMediaTypes.COMMON;

        ledger.none("COMMON.parse \"" + JSON + "\"", () -> sink = common.parse(JSON));
        ledger.none("COMMON.parse \"" + PROBLEM + "\"", () -> sink = common.parse(PROBLEM));
        ledger.none("COMMON.parse \"" + HTML_SPELLED + "\"", () -> sink = common.parse(HTML_SPELLED));
        ledger.none("COMMON.parse ranged", () -> sink = common.parse(JSON_IN_BUFFER, FROM, JSON_TO));
        ledger.none("COMMON.parse StringBuilder", () -> sink = common.parse(JSON_BUILDER));
        ledger.none("MediaTypeParser.ANY.parse, COMMON",
                () -> sink = MediaTypeParser.ANY.parse(HTML_SPELLED, common, throwing));
        ledger.none("MediaTypeParser.ANY.parse ranged, COMMON",
                () -> sink = MediaTypeParser.ANY.parse(JSON_IN_BUFFER, FROM, JSON_TO, common, throwing));
        ledger.none("ANY reader bound to COMMON .read", () -> sink = COMMON_READER.read(JSON));
        ledger.none("ANY reader bound to COMMON .read StringBuilder", () -> sink = COMMON_READER.read(JSON_BUILDER));
        ledger.none("no parameters, types(application), suffixes(json) reader bound to COMMON .read \"" + PROBLEM
                + "\"", () -> sink = COMMON_JSON_READER.read(PROBLEM));
        ledger.none("holding(multipart/form-data;boundary=AbC).parse",
                () -> sink = BOUNDARY.parse("multipart/form-data; Boundary=\"AbC\""));

        Runnable halJson = () -> sink = mediaType(HAL_JSON.substring(0, 11), HAL_JSON.substring(12), Map.of());
        ledger.noneBeyond("COMMON.parse \"" + HAL_JSON + "\", held by none", () -> sink = common.parse(HAL_JSON),
                halJson);
        ledger.noneBeyond("COMMON.parse ranged \"" + HAL_JSON + "\", held by none",
                () -> sink = common.parse(HAL_JSON_IN_BUFFER, FROM, HAL_JSON_IN_BUFFER.length() - 1), halJson);
        ledger.noneBeyond("COMMON.parse \"" + LATIN1 + "\", held by none", () -> sink = common.parse(LATIN1),
                () -> sink = latin1());
        ledger.noneBeyond("ANY reader bound to COMMON .read \"" + HAL_JSON + "\", held by none",
                () -> sink = COMMON_READER.read(HAL_JSON), halJson);
        ledger.throwsAtMost("COMMON.parse refused \"" + REFUSED + "\"", MediaTypeSyntaxException.class,
                () -> sink = common.parse(REFUSED), 3660);
    }
}
