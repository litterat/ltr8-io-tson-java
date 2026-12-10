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
 * <p>The parse reads the {@code String} the text converts to, so another {@link CharSequence} adds one copy of the
 * text, which the value does not keep; it is measured.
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
    private static final String JSON = "application/json";
    private static final String REFUSED = "text/html;charset";
    private static final MediaTypeParser JSON_ONLY = MediaType.parser().allowParameters(false).types("application")
            .suffixes("json").build();
    private static final String LD_JSON = "application/ld+json";
    private static final String XML = "application/xml";

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @BeforeAll
    static void eachValueIsBuiltAsTheParseBuildsIt() {
        assertEquals(MediaType.parse(HTML), html());
        assertEquals(MediaType.parse(HTML_SPELLED), html());
        assertEquals(MediaType.parse(JSON), json());
        assertEquals(MediaType.parse(LD_JSON), ldJson());
    }

    private static MediaType mediaType(String type, String subtype, Map<String, String> parameters) {
        try {
            return (MediaType) MEDIA_TYPE.invokeExact(type, subtype, parameters);
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    /** {@code text/html;charset=utf-8}, from the substrings the parse takes. */
    private static MediaType html() {
        Map<String, String> parameters = new TreeMap<>();
        parameters.put(HTML.substring(10, 17), HTML.substring(18));
        return mediaType(HTML.substring(0, 4), HTML.substring(5, 9), parameters);
    }

    private static MediaType json() {
        return mediaType(JSON.substring(0, 11), JSON.substring(12), new TreeMap<>());
    }

    private static MediaType ldJson() {
        return mediaType(LD_JSON.substring(0, 11), LD_JSON.substring(12), new TreeMap<>());
    }

    @Test
    void mediaType() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Media type");
        Runnable html = () -> sink = html();
        ledger.noneBeyond("MediaType.parse \"" + HTML + "\"", () -> sink = MediaType.parse(HTML), html);
        ledger.beyondAtMost("MediaType.parse StringBuilder", () -> sink = MediaType.parse(HTML_BUILDER), html, 80);
        ledger.beyondAtMost("MediaType.parse \"" + HTML_SPELLED + "\"", () -> sink = MediaType.parse(HTML_SPELLED),
                html, 312);
        ledger.noneBeyond("MediaType.parse \"" + JSON + "\"", () -> sink = MediaType.parse(JSON),
                () -> sink = json());
        ledger.throwsAtMost("MediaType.parse refused \"" + REFUSED + "\"", MediaTypeSyntaxException.class,
                () -> sink = MediaType.parse(REFUSED), 3896);
        ledger.beyondAtMost("MediaType.tryParse", () -> sink = MediaType.tryParse(HTML), html, 24);
        ledger.atMost("MediaType.isValid", () -> sink = MediaType.isValid(HTML), 424);
        ledger.atMost("MediaType.tryParse refused", () -> sink = MediaType.tryParse(REFUSED), 272);
        ledger.atMost("MediaType.isValid refused", () -> sink = MediaType.isValid(REFUSED), 272);

        ledger.noneBeyond("MediaTypeParser.ANY.parse", () -> sink = MediaTypeParser.ANY.parse(HTML), html);
        ledger.beyondAtMost("MediaTypeParser.ANY.tryParse", () -> sink = MediaTypeParser.ANY.tryParse(HTML), html, 40);
        ledger.atMost("MediaTypeParser.ANY.isValid", () -> sink = MediaTypeParser.ANY.isValid(HTML), 424);
        ledger.throwsAtMost("MediaTypeParser.ANY.parse refused", MediaTypeSyntaxException.class,
                () -> sink = MediaTypeParser.ANY.parse(REFUSED), 3896);
        ledger.atMost("MediaTypeParser.ANY.tryParse refused", () -> sink = MediaTypeParser.ANY.tryParse(REFUSED), 296);
        ledger.atMost("MediaTypeParser.ANY.isValid refused", () -> sink = MediaTypeParser.ANY.isValid(REFUSED), 272);

        Runnable ldJson = () -> sink = ldJson();
        String configured = "no parameters, types(application), suffixes(json)";
        ledger.beyondAtMost(configured + " .parse \"" + LD_JSON + "\"", () -> sink = JSON_ONLY.parse(LD_JSON), ldJson,
                40);
        ledger.beyondAtMost(configured + " .tryParse", () -> sink = JSON_ONLY.tryParse(LD_JSON), ldJson, 80);
        ledger.atMost(configured + " .isValid", () -> sink = JSON_ONLY.isValid(LD_JSON), 304);
        ledger.throwsAtMost(configured + " .parse refused \"" + REFUSED + "\"", MediaTypeSyntaxException.class,
                () -> sink = JSON_ONLY.parse(REFUSED), 3896);
        ledger.atMost(configured + " .tryParse refused", () -> sink = JSON_ONLY.tryParse(REFUSED), 296);
        ledger.atMost(configured + " .isValid refused", () -> sink = JSON_ONLY.isValid(REFUSED), 272);
        ledger.throwsAtMost(configured + " .parse refused \"" + XML + "\"", MediaTypeConstraintException.class,
                () -> sink = JSON_ONLY.parse(XML), 4296);
        ledger.atMost(configured + " .tryParse refused \"" + XML + "\"", () -> sink = JSON_ONLY.tryParse(XML), 344);
        ledger.atMost(configured + " .isValid refused \"" + XML + "\"", () -> sink = JSON_ONLY.isValid(XML), 304);
    }
}
