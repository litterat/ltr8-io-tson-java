package io.ltr8.bytes;

import static io.ltr8.bytes.BytesEncoding.BASE16;
import static io.ltr8.bytes.BytesEncoding.BASE32;
import static io.ltr8.bytes.BytesEncoding.BASE64;
import static io.ltr8.bytes.BytesEncoding.BASE64URL;
import static io.ltr8.bytes.BytesSyntaxException.Reason.CHARACTER;
import static io.ltr8.bytes.BytesSyntaxException.Reason.DECODER;
import static io.ltr8.bytes.BytesSyntaxException.Reason.LENGTH;
import static io.ltr8.bytes.BytesSyntaxException.Reason.PADDING;
import static io.ltr8.bytes.BytesSyntaxException.Reason.TRAILING;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.CharBuffer;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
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
                // A length counts code points, and an index UTF-16 units: each pair is one character of four.
                Arguments.of(BASE64, "TW😀", LENGTH, -1),
                Arguments.of(BASE64, "T😀Fu", CHARACTER, 1),
                Arguments.of(BASE64, "=A😀", LENGTH, -1),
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
                Arguments.of(BASE32, "MZXW6Y😀", LENGTH, -1),
                Arguments.of(BASE32, "MZXW6YT😀", CHARACTER, 7),
                Arguments.of(BASE16, "abc", LENGTH, -1),
                Arguments.of(BASE16, "zz", CHARACTER, 0),
                Arguments.of(BASE16, "az", CHARACTER, 1),
                Arguments.of(BASE16, "ab==", CHARACTER, 2),
                Arguments.of(BASE16, "ab cd", LENGTH, -1),
                Arguments.of(BASE16, "ab c", CHARACTER, 2),
                Arguments.of(BASE16, "０１", CHARACTER, 0),
                Arguments.of(BASE16, "4d61😀", LENGTH, -1),
                Arguments.of(BASE16, "4😀", CHARACTER, 1));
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
                case BASE64, BASE64URL -> EnumSet.of(LENGTH, CHARACTER, PADDING, TRAILING);
                case BASE32 -> EnumSet.of(LENGTH, PADDING, CHARACTER);
                case BASE16 -> EnumSet.of(LENGTH, CHARACTER);
            };
            assertEquals(expected, given, encoding::toString);
        }
    }

    /**
     * A base64 text of whole quanta that the JDK's decoder judges is refused for {@code DECODER}, its exception the
     * cause, and every other is refused by the scanner, with its reason and index: by its length on either side of
     * the threshold, by the kind of sequence, and by the length of the range, not of the buffer that holds it.
     */
    @Test
    void theDecoderReasonIsGivenExactlyWhereTheJdkJudges() {
        for (BytesEncoding encoding : new BytesEncoding[] {BASE64, BASE64URL}) {
            for (int n = JdkBase64.SHORTEST - 5; n <= JdkBase64.SHORTEST + 5; n++) {
                int length = n;
                String text = "A".repeat(length - 4) + "A$AA";
                boolean whole = length % 4 == 0;
                boolean decoded = whole && length >= JdkBase64.SHORTEST;
                Reason scanned = whole ? CHARACTER : LENGTH;
                int at = whole ? length - 3 : -1;
                assertRefused(decoded ? DECODER : scanned, decoded ? -1 : at, () -> encoding.parse(text));
                assertRefused(decoded ? DECODER : scanned, decoded ? -1 : at,
                        () -> encoding.parse(new StringBuilder(text)));
                assertRefused(scanned, at, () -> encoding.parse(CharBuffer.wrap(text)));
                // A range shorter than the threshold in a buffer longer than it, and the reverse.
                String buffer = "TWFuTWFu" + text + "TWFu";
                assertRefused(decoded ? DECODER : scanned, decoded ? -1 : whole ? at + 8 : -1,
                        () -> encoding.parse(buffer, 8, 8 + length));
                assertRefused(decoded ? DECODER : scanned, decoded ? -1 : whole ? at + 8 : -1,
                        () -> encoding.parse(new StringBuilder(buffer), 8, 8 + length));
                assertFalse(encoding.isValid(text));
                assertTrue(encoding.tryParse(text).isEmpty());
                assertTrue(encoding.tryParse(buffer, 8, 8 + length).isEmpty());
            }
        }
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class,
                () -> BASE64.parse("A".repeat(20) + "TW=A"));
        assertEquals(DECODER, refused.reason());
        assertEquals("Input byte array has wrong 4-byte ending unit", refused.getCause().getMessage());
        assertEquals(IllegalArgumentException.class, refused.getCause().getClass());
    }

    /**
     * A text whose count an option refuses, and a base64 text the JDK would judge, are judged first for their length
     * in code points where the scanner reads them.
     */
    @Test
    void theLengthIsCountedInCodePointsOnEveryPathToTheScanner() {
        BytesParser exact = BASE16.parser().length(9).build();
        assertRefused(LENGTH, -1, () -> exact.parse("4d61😀"));
        assertRefused(CHARACTER, 1, () -> exact.parse("4😀"));
        String long64 = "A".repeat(JdkBase64.SHORTEST - 2) + "😀";
        assertRefused(DECODER, -1, () -> BASE64.parse(long64));
        assertRefused(LENGTH, -1, () -> BASE64.parse(CharBuffer.wrap(long64)));
        assertRefused(CHARACTER, JdkBase64.SHORTEST - 1, () -> BASE64.parse("A".repeat(JdkBase64.SHORTEST - 1) + "😀"));
    }

    private static void assertRefused(Reason reason, int index, Executable parse) {
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class, parse);
        assertEquals(reason, refused.reason());
        assertEquals(index, refused.index());
        assertEquals(reason == DECODER, refused.getCause() != null);
    }

    @Test
    void theMessageNamesTheEncodingAndQuotesAtMostFortyCharactersEscaped() {
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class, () -> BASE64.parse("TW\n="));
        assertEquals("expected a base64 character at index 2 in \"TW\\u000A=\"", refused.getMessage());
        String longText = "A".repeat(44) + "$AAA";
        refused = assertThrows(BytesSyntaxException.class, () -> BASE64.parse(CharBuffer.wrap(longText)));
        assertEquals("expected a base64 character at index 44 in \"" + "A".repeat(40) + "...\"",
                refused.getMessage());
        refused = assertThrows(BytesSyntaxException.class, () -> BASE64.parse(longText));
        assertEquals("expected base64, which java.util.Base64 refuses in \"" + "A".repeat(40)
                + "...\": Illegal base64 character 24", refused.getMessage());
        assertEquals("expected base32 in a multiple of 8 characters, found 3 in \"MY=\"",
                assertThrows(BytesSyntaxException.class, () -> BASE32.parse("MY=")).getMessage());
        assertEquals("expected base16 in a multiple of 2 characters, found 5 in \"4d61\\uD83D\\uDE00\"",
                assertThrows(BytesSyntaxException.class, () -> BASE16.parse("4d61😀")).getMessage());
        assertEquals("padding that cannot end base32 at index 6 in \"MZXW6Y==\"",
                assertThrows(BytesSyntaxException.class, () -> BASE32.parse("MZXW6Y==")).getMessage());
        assertEquals("expected the end of the base64url after its padding, found more at index 4 in \"-_==-_-_\"",
                assertThrows(BytesSyntaxException.class, () -> BASE64URL.parse("-_==-_-_")).getMessage());
    }
}
