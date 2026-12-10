package io.ltr8.bytes;

import static io.ltr8.bytes.BytesEncoding.BASE16;
import static io.ltr8.bytes.BytesEncoding.BASE32;
import static io.ltr8.bytes.BytesEncoding.BASE64;
import static io.ltr8.bytes.BytesEncoding.BASE64URL;
import static io.ltr8.bytes.BytesSyntaxException.Reason.CHARACTER;
import static io.ltr8.bytes.BytesSyntaxException.Reason.LENGTH;
import static io.ltr8.bytes.BytesSyntaxException.Reason.PADDING;
import static io.ltr8.bytes.BytesSyntaxException.Reason.TRAILING;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Each reason each encoding gives, with the index it names, read whole and as a range of a larger buffer. */
class ReasonTest {

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of(BASE64, "TWE", LENGTH, -1),
                Arguments.of(BASE64, "TWFuT", LENGTH, -1),
                Arguments.of(BASE64, "TW$=", CHARACTER, 2),
                Arguments.of(BASE64, " TWFu", LENGTH, -1),
                Arguments.of(BASE64, "TWFu TWE", CHARACTER, 4),
                Arguments.of(BASE64, "TW\nF", CHARACTER, 2),
                Arguments.of(BASE64, "-_==", CHARACTER, 0),
                Arguments.of(BASE64, "TWé=", CHARACTER, 2),
                Arguments.of(BASE64, "TW😀", CHARACTER, 2),
                Arguments.of(BASE64, "TWE=$$$$", TRAILING, 4),
                Arguments.of(BASE64, "====", PADDING, 0),
                Arguments.of(BASE64, "TWFu====", PADDING, 4),
                Arguments.of(BASE64, "T===", PADDING, 1),
                Arguments.of(BASE64, "T=$$", PADDING, 1),
                Arguments.of(BASE64, "TW=A", PADDING, 2),
                Arguments.of(BASE64, "TW=$", PADDING, 2),
                Arguments.of(BASE64, "TQ==TWFu", TRAILING, 4),
                Arguments.of(BASE64, "TWE=TWFu", TRAILING, 4),
                Arguments.of(BASE64, "TWE====A", TRAILING, 4),
                Arguments.of(BASE64URL, "TWE", LENGTH, -1),
                Arguments.of(BASE64URL, "+/==", CHARACTER, 0),
                Arguments.of(BASE64URL, "-_+=", CHARACTER, 2),
                Arguments.of(BASE64URL, "T===", PADDING, 1),
                Arguments.of(BASE64URL, "-_==-_-_", TRAILING, 4),
                Arguments.of(BASE32, "MY=====", LENGTH, -1),
                Arguments.of(BASE32, "MZXW6Y==", PADDING, 6),
                Arguments.of(BASE32, "M=======", PADDING, 1),
                Arguments.of(BASE32, "========", PADDING, 0),
                Arguments.of(BASE32, "MZXW6YTB========", PADDING, 8),
                Arguments.of(BASE32, "$=======", PADDING, 1),
                Arguments.of(BASE32, "my======", CHARACTER, 0),
                Arguments.of(BASE32, "MZ=W6YTB", CHARACTER, 2),
                Arguments.of(BASE32, "MY======MZXW6YTB", CHARACTER, 2),
                Arguments.of(BASE32, "MZXW6YT1", CHARACTER, 7),
                Arguments.of(BASE32, "MZXW6YTÉ", CHARACTER, 7),
                Arguments.of(BASE16, "abc", LENGTH, -1),
                Arguments.of(BASE16, "zz", CHARACTER, 0),
                Arguments.of(BASE16, "az", CHARACTER, 1),
                Arguments.of(BASE16, "ab==", CHARACTER, 2),
                Arguments.of(BASE16, "ab cd", LENGTH, -1),
                Arguments.of(BASE16, "ab c", CHARACTER, 2),
                Arguments.of(BASE16, "０１", CHARACTER, 0));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void eachRefusalNamesItsReasonAndIndex(BytesEncoding encoding, String text, Reason reason, int index) {
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class, () -> encoding.parse(text));
        assertEquals(reason, refused.reason());
        assertEquals(index, refused.index());
        assertFalse(encoding.isValid(text));
        assertTrue(encoding.tryParse(text).isEmpty());
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void aRangesRefusalIndexesTheCallersBuffer(BytesEncoding encoding, String text, Reason reason, int index) {
        String buffer = "xyz" + text + "TWFu";
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class,
                () -> encoding.parse(buffer, 3, 3 + text.length()));
        assertEquals(reason, refused.reason());
        assertEquals(index < 0 ? -1 : index + 3, refused.index());
        assertFalse(encoding.isValid(buffer, 3, 3 + text.length()));
        assertTrue(encoding.tryParse(buffer, 3, 3 + text.length()).isEmpty());
    }

    @Test
    void theTableHoldsEveryReasonEachEncodingGives() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            Set<Reason> given = EnumSet.noneOf(Reason.class);
            refusals().map(Arguments::get).filter(a -> a[0] == encoding).forEach(a -> given.add((Reason) a[2]));
            Set<Reason> expected = switch (encoding) {
                case BASE64, BASE64URL -> EnumSet.allOf(Reason.class);
                case BASE32 -> EnumSet.of(LENGTH, PADDING, CHARACTER);
                case BASE16 -> EnumSet.of(LENGTH, CHARACTER);
            };
            assertEquals(expected, given, encoding::toString);
        }
    }

    @Test
    void theMessageNamesTheEncodingAndQuotesAtMostFortyCharactersEscaped() {
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class, () -> BASE64.parse("TW\n="));
        assertEquals("expected a base64 character at index 2 in \"TW\\u000A=\"", refused.getMessage());
        String longText = "A".repeat(44) + "$AAA";
        refused = assertThrows(BytesSyntaxException.class, () -> BASE64.parse(longText));
        assertEquals("expected a base64 character at index 44 in \"" + "A".repeat(40) + "...\"",
                refused.getMessage());
        assertEquals("expected base32 in a multiple of 8 characters, found 3 in \"MY=\"",
                assertThrows(BytesSyntaxException.class, () -> BASE32.parse("MY=")).getMessage());
        assertEquals("padding that cannot end base32 at index 6 in \"MZXW6Y==\"",
                assertThrows(BytesSyntaxException.class, () -> BASE32.parse("MZXW6Y==")).getMessage());
        assertEquals("expected the end of the base64url after its padding, found more at index 4 in \"-_==-_-_\"",
                assertThrows(BytesSyntaxException.class, () -> BASE64URL.parse("-_==-_-_")).getMessage());
    }
}
