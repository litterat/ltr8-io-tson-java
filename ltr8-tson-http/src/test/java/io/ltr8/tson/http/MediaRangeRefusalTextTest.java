package io.ltr8.tson.http;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.http.MediaRangeTypeConstructor.MediaRangeAtom;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.unicode.units.Quote;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Each reason {@code ltr8-http} refuses a media range for, by its message and its {@code expected}, and the same
 * message where the range is read from inside a longer text: the library's index counts from that text's start.
 */
class MediaRangeRefusalTextTest {

    private static final MediaRangeAtom RANGE =
            (MediaRangeAtom) TsonHttp.LIBRARY.atoms().constructors().instance("media_range");

    private static final String WEIGHT = ", and a weight is 0 to 1 with up to three decimal places, unquoted (RFC 9110 "
            + "§12.4.2)";

    private static final String LIST = "has ',', and a media range is one element of an Accept list, not the list";

    /** Each refused text and the predicate the message ends with, after {@code "<text>" is not a media range: it}. */
    private static final Map<String, String> REFUSALS = Map.ofEntries(
            Map.entry("texthtml", "has no '/', and a media range is */*, type/* or type/subtype"),
            Map.entry("", "has no '/', and a media range is */*, type/* or type/subtype"),
            Map.entry("/html", "has a type of 0 characters, and a type is 1 to 127 (RFC 6838 §4.2)"),
            Map.entry("*/html", "has the type '*' before a subtype that is not '*', and only */* has a wildcard type"),
            Map.entry("t@xt/*", "has U+0040 in its type, and a type is letters, digits and ! # $ & - ^ _ . + (RFC "
                    + "6838 §4.2)"),
            Map.entry("text/", "has a subtype of 0 characters, and a subtype is 1 to 127 (RFC 6838 §4.2)"),
            Map.entry("text/h\u00E9tml", "has U+00E9 in its subtype, and a subtype is letters, digits and ! # $ & - "
                    + "^ _ . + (RFC 6838 §4.2)"),
            Map.entry("text/html ", "ends in whitespace"),
            Map.entry("text/html, text/plain", LIST),
            Map.entry("text/html ,text/plain", LIST),
            Map.entry("text/html;a=1,text/plain", LIST),
            Map.entry(",text/html", LIST),
            Map.entry("text/html;level,text/plain", LIST),
            Map.entry("text/html;q=,*/*", LIST),
            Map.entry("text/html;q=0,5", LIST),
            Map.entry("text/html," + "application/json,".repeat(8) + "text/plain", LIST),
            Map.entry("text,".repeat(26) + "text/html", LIST),
            Map.entry("text/html x", "has \"x\" where ';' or the end belongs"),
            Map.entry("text/html;=1", "has a parameter that is not a token name, '=', and a value"),
            Map.entry("text/html;a=\"x", "has a quoted parameter value with no closing '\"'"),
            Map.entry("text/html;a=\"\\\u00E9\"", "has a '\\' escaping nothing it may escape"),
            Map.entry("text/html;a=\"\u00E9\"", "holds U+00E9 in a quoted parameter value, where it may not stand"),
            Map.entry("text/html;a=", "has the parameter \"a\" with no value"),
            Map.entry("text/html;a=1;A=2", "has the parameter \"a\" twice, and parameters are a map"),
            Map.entry("text/html;q=0.5;Q=1", "has two weights, and 'q' is a media range's weight, not one of its "
                    + "parameters"),
            Map.entry("text/html;q=1.5", "has the weight \"1.5\"" + WEIGHT),
            Map.entry("text/html;q=0.5555", "has the weight \"0.5555\"" + WEIGHT),
            Map.entry("text/html;q=\"0.5\";a=b", "has the weight " + Quote.of("\"0.5\"") + WEIGHT),
            Map.entry("text/html;Q=x", "has the weight \"x\"" + WEIGHT));

    @Test
    void eachReasonIsWordedAsPinned() {
        assertAll(REFUSALS.entrySet().stream().map(refusal -> () -> {
            String text = refusal.getKey();
            AtomParseException thrown = assertThrows(AtomParseException.class, () -> RANGE.read(text), text);
            assertEquals(Quote.of(text) + " is not a media range: it " + refusal.getValue(), thrown.getMessage(), text);
            assertEquals("a media range", thrown.expected(), text);
        }));
    }

    @Test
    void eachReasonIsWordedAlikeReadFromInsideALongerText() {
        assertAll(REFUSALS.keySet().stream().map(text -> () -> {
            String whole = assertThrows(AtomParseException.class, () -> RANGE.read(text)).getMessage();
            String within = "Accept: " + text + ";";
            assertEquals(whole, assertThrows(AtomParseException.class,
                    () -> RANGE.read(within, 8, 8 + text.length())).getMessage(), text);
        }));
    }
}
