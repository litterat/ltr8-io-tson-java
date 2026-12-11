package io.ltr8.http;

import io.ltr8.http.MediaTypeSyntaxException.Reason;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Each {@link Reason} with the index it reports, the forms that do not throw agreeing with {@link MediaType#parse},
 * and the sentence a refusal carries. Characters beyond ASCII are escapes.
 */
class SyntaxReasonTest {

    record Refused(String text, Reason reason, int index) {
    }

    private static final String LONG = "x".repeat(128);
    private static final String PAIR = "\uD835\uDC00";

    static final List<Refused> REFUSED = List.of(
            new Refused("texthtml", Reason.NO_SLASH, -1),
            new Refused("", Reason.NO_SLASH, -1),
            new Refused("*/*", Reason.MEDIA_RANGE, 0),
            new Refused("*/html", Reason.MEDIA_RANGE, 0),
            new Refused("text/*", Reason.MEDIA_RANGE, 5),
            new Refused("/html", Reason.TYPE_LENGTH, 0),
            new Refused(LONG + "/html", Reason.TYPE_LENGTH, 0),
            new Refused("-text/html", Reason.TYPE_CHARACTER, 0),
            new Refused("te xt/html", Reason.TYPE_CHARACTER, 2),
            new Refused("téxt/html", Reason.TYPE_CHARACTER, 1),
            new Refused("text/", Reason.SUBTYPE_LENGTH, 5),
            new Refused("text/;a=b", Reason.SUBTYPE_LENGTH, 5),
            new Refused("text/" + LONG, Reason.SUBTYPE_LENGTH, 5),
            // A name's length counts code points: 127 of them here, the last a surrogate pair.
            new Refused("x".repeat(126) + PAIR + "/html", Reason.TYPE_CHARACTER, 126),
            new Refused("text/" + "y".repeat(126) + PAIR, Reason.SUBTYPE_CHARACTER, 131),
            new Refused(PAIR.repeat(127) + "/html", Reason.TYPE_CHARACTER, 0),
            new Refused("text/" + PAIR.repeat(127), Reason.SUBTYPE_CHARACTER, 5),
            new Refused("x".repeat(127) + PAIR + "/html", Reason.TYPE_LENGTH, 0),
            new Refused(PAIR.repeat(128) + "/html", Reason.TYPE_LENGTH, 0),
            new Refused("text/" + PAIR.repeat(128), Reason.SUBTYPE_LENGTH, 5),
            new Refused("text/.html", Reason.SUBTYPE_CHARACTER, 5),
            new Refused("text/hétml", Reason.SUBTYPE_CHARACTER, 6),
            new Refused("text/a/b", Reason.SUBTYPE_CHARACTER, 6),
            new Refused("text/html ", Reason.TRAILING_WHITESPACE, 9),
            new Refused("text/html;a=b \t", Reason.TRAILING_WHITESPACE, 13),
            new Refused("text/ht ml", Reason.SEPARATOR, 8),
            new Refused("text/html;a=b x", Reason.SEPARATOR, 14),
            new Refused("text/html;a=\"b\"c", Reason.SEPARATOR, 15),
            new Refused("text/html;charset", Reason.PARAMETER_NAME, 17),
            new Refused("text/html;=x", Reason.PARAMETER_NAME, 10),
            new Refused("text/html;a b=c", Reason.PARAMETER_NAME, 11),
            new Refused("text/html;title=\"open", Reason.UNCLOSED_QUOTE, 16),
            new Refused("text/html;a=\"x\\", Reason.QUOTED_PAIR, 14),
            new Refused("text/html;a=\"\\é\"", Reason.QUOTED_PAIR, 13),
            new Refused("text/html;a=\"é\"", Reason.QUOTED_CHARACTER, 13),
            new Refused("text/html;a=\"\u0001\"", Reason.QUOTED_CHARACTER, 13),
            new Refused("text/html;charset=", Reason.NO_VALUE, 18),
            new Refused("text/html;a=;b=c", Reason.NO_VALUE, 12),
            new Refused("text/plain;a=1;A=2", Reason.DUPLICATE_PARAMETER, 15));

    static final List<String> ADMITTED = List.of("text/html", "Text/HTML; Charset=\"UTF-8\"", "application/ld+json",
            "application/json", "image/svg+xml", "multipart/form-data;boundary=AbC", "text/plain;a=1;b=2",
            "text/plain;title=\"a b\\\"c\"", "text/html; ", "text/html;;a=b", "x/" + "y".repeat(127));

    @Test
    void everyReasonIsInTheTable() {
        assertEquals(EnumSet.allOf(Reason.class), REFUSED.stream().map(Refused::reason)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Reason.class))));
    }

    @Test
    void eachRefusalHasItsReasonAndIndex() {
        assertAll(REFUSED.stream().map(r -> () -> {
            MediaTypeSyntaxException e = assertThrows(MediaTypeSyntaxException.class, () -> MediaType.parse(r.text()),
                    r.text());
            assertEquals(r.reason() + " " + r.index(), e.reason() + " " + e.index(), r.text());
            assertEquals(r.text(), e.text());
            assertEquals(Quoting.quote(r.text()) + " " + e.detail(), e.getMessage());
        }));
    }

    @Test
    void theFormsThatDoNotThrowAgreeWithParse() {
        assertAll(REFUSED.stream().map(r -> () -> {
            assertEquals(Optional.empty(), MediaType.tryParse(r.text()), r.text());
            assertFalse(MediaType.isValid(r.text()), r.text());
        }));
        assertAll(ADMITTED.stream().map(text -> () -> {
            assertEquals(Optional.of(MediaType.parse(text)), MediaType.tryParse(text), text);
            assertTrue(MediaType.isValid(text), text);
        }));
    }

    @Test
    void aNullTextIsRefusedAtEntry() {
        assertEquals("text", assertThrows(NullPointerException.class, () -> MediaType.parse(null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> MediaType.tryParse(null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> MediaType.isValid(null)).getMessage());
    }

    @Test
    void theDetailCountsANamesCodePoints() {
        assertEquals("has a type of 128 characters, and a type is 1 to 127 (RFC 6838 §4.2)",
                assertThrows(MediaTypeSyntaxException.class, () -> MediaType.parse(PAIR.repeat(128) + "/html"))
                        .detail());
        assertEquals("has a subtype of 128 characters, and a subtype is 1 to 127 (RFC 6838 §4.2)",
                assertThrows(MediaTypeSyntaxException.class, () -> MediaType.parse("text/" + PAIR + "y".repeat(127)))
                        .detail());
    }

    @Test
    void theDetailNamesACharacterByItsCodePointAndQuotesItWhole() {
        String emoji = "\uD83D\uDE00";
        assertEquals("has U+1F600 in its subtype, and a subtype is letters, digits and ! # $ & - ^ _ . + (RFC 6838 "
                + "§4.2)", assertThrows(MediaTypeSyntaxException.class, () -> MediaType.parse("text/a" + emoji))
                .detail());
        assertEquals("has a type beginning with \"" + emoji + "\", and a type begins with a letter or digit (RFC 6838 "
                + "§4.2)", assertThrows(MediaTypeSyntaxException.class, () -> MediaType.parse(emoji + "/html"))
                .detail());
        assertEquals("holds U+1F600 in a quoted parameter value, where it may not stand",
                assertThrows(MediaTypeSyntaxException.class, () -> MediaType.parse("text/html;a=\"" + emoji + "\""))
                        .detail());
        assertEquals("has \"" + emoji + "\" where ';' or the end belongs",
                assertThrows(MediaTypeSyntaxException.class, () -> MediaType.parse("text/html " + emoji)).detail());
    }

    /** The sentences are for reading and may change; these pin that a refusal carries the one {@code parse} words. */
    @Test
    void theDetailIsAPredicateOnTheText() {
        assertEquals(Set.of(
                        "has no '/', and a media type is a type and a subtype",
                        "is a media range, Accept's pattern over media types, and not a media type",
                        "has a subtype of 0 characters, and a subtype is 1 to 127 (RFC 6838 §4.2)",
                        "has a type beginning with \"-\", and a type begins with a letter or digit (RFC 6838 §4.2)",
                        "has U+00E9 in its subtype, and a subtype is letters, digits and ! # $ & - ^ _ . + (RFC 6838 "
                                + "§4.2)",
                        "ends in whitespace",
                        "has \"m\" where ';' or the end belongs",
                        "has a parameter that is not a token name, '=', and a value",
                        "has a quoted parameter value with no closing '\"'",
                        "has a '\\' escaping nothing it may escape",
                        "holds U+0001 in a quoted parameter value, where it may not stand",
                        "has the parameter \"charset\" with no value",
                        "has the parameter \"a\" twice, and parameters are a map"),
                Set.of("texthtml", "text/*", "text/", "-text/html", "text/hétml", "text/html ", "text/ht ml",
                        "text/html;charset", "text/html;title=\"open", "text/html;a=\"x\\",
                        "text/html;a=\"\u0001\"", "text/html;charset=", "text/plain;a=1;A=2").stream()
                        .map(text -> assertThrows(MediaTypeSyntaxException.class, () -> MediaType.parse(text))
                                .detail())
                        .collect(Collectors.toSet()));
    }
}
