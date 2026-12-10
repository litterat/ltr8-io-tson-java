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
 * form. The README's table states these figures, and this test holds each.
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

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @BeforeAll
    static void eachValueIsBuiltAsTheParseBuildsIt() {
        assertEquals(MediaType.parse(HTML), html());
        assertEquals(MediaType.parse(HTML_SPELLED), html());
        assertEquals(MediaType.parse(JSON), json());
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
    }
}
