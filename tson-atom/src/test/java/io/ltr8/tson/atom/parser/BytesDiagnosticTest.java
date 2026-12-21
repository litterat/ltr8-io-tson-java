package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.binary.BytesType;
import io.ltr8.tson.schema.binary.BytesType.Encoding;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import io.ltr8.unicode.units.Quote;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The exact words of the bytes family's refusals, each with its {@code expected}: every distinct refusal of each
 * alphabet, and each length facet. The base64 and hex refusals end in the words {@code java.util.Base64} and
 * {@code java.util.HexFormat} gave, which stay as they are.
 */
class BytesDiagnosticTest {

    private static final BytesParser BASE64 = BytesParser.BASE64;
    private static final BytesParser BASE64URL = new BytesParser(BytesType.in(Encoding.BASE64URL));
    private static final BytesParser BASE32 = new BytesParser(BytesType.in(Encoding.BASE32));
    private static final BytesParser HEX = new BytesParser(BytesType.in(Encoding.HEX));

    @Test
    void base64RefusalsEndInTheJdkDecodersWords() {
        String rfc = "\" is not valid base64 (RFC 4648, §5.3): ";
        syntax(BASE64, "TWE", "\"TWE\" is not a valid base64 encoding -- length must be a multiple of 4 once padded "
                + "(RFC 4648, §5.3)", "a base64 encoding");
        syntax(BASE64, "TW$=", "\"TW$=" + rfc + "Illegal base64 character 24", "a base64 encoding");
        syntax(BASE64, "TW-=", "\"TW-=" + rfc + "Illegal base64 character 2d", "a base64 encoding");
        syntax(BASE64, "TWé=", "\"TWé=" + rfc + "Illegal base64 character -17", "a base64 encoding");
        syntax(BASE64, "TW\u0000=", "\"TW\\u0000=" + rfc + "Illegal base64 character 0", "a base64 encoding");
        syntax(BASE64, "TW中=", "\"TW中=" + rfc + "Illegal base64 character 3f", "a base64 encoding");
        syntax(BASE64, "TW😀", "\"TW😀\" is not a valid base64 encoding -- length must be a multiple of 4 once "
                + "padded (RFC 4648, §5.3)", "a base64 encoding");
        syntax(BASE64, "T😀Fu", "\"T😀Fu" + rfc + "Illegal base64 character 3f", "a base64 encoding");
        syntax(BASE64, "====", "\"====" + rfc + "Input byte array has wrong 4-byte ending unit", "a base64 encoding");
        syntax(BASE64, "TWFu====", "\"TWFu====" + rfc + "Input byte array has wrong 4-byte ending unit",
                "a base64 encoding");
        syntax(BASE64, "TW=A", "\"TW=A" + rfc + "Input byte array has wrong 4-byte ending unit", "a base64 encoding");
        syntax(BASE64, "TW=$", "\"TW=$" + rfc + "Input byte array has wrong 4-byte ending unit", "a base64 encoding");
        syntax(BASE64, "T===", "\"T===" + rfc + "Last unit does not have enough valid bits", "a base64 encoding");
        syntax(BASE64, "T=$$", "\"T=$$" + rfc + "Last unit does not have enough valid bits", "a base64 encoding");
        syntax(BASE64, "TWFuT=AA", "\"TWFuT=AA" + rfc + "Last unit does not have enough valid bits",
                "a base64 encoding");
        syntax(BASE64, "TQ==TWFu", "\"TQ==TWFu" + rfc + "Input byte array has incorrect ending byte at 4",
                "a base64 encoding");
        syntax(BASE64, "TWE=TWFu", "\"TWE=TWFu" + rfc + "Input byte array has incorrect ending byte at 4",
                "a base64 encoding");
        syntax(BASE64, "TWFuTQ==$$$$", "\"TWFuTQ==$$$$" + rfc + "Input byte array has incorrect ending byte at 8",
                "a base64 encoding");
    }

    /**
     * The faults above, after data short enough that the library's scanner judges the text, are worded as above; in
     * a text of 24 code points or more {@code java.util.Base64} judges them, which says nothing of why, and the words
     * are the library's. A length is judged before either, and is worded the same at any length.
     */
    @Test
    void aBase64TextTheJdkJudgesIsWordedAsTheLibraryWordsIt() {
        String rfc = " is not valid base64 (RFC 4648, §5.3): ";
        for (String data : new String[] {"TWFu".repeat(4), "TWFu".repeat(5), "TWFu".repeat(6), "TWFu".repeat(40)}) {
            syntax(BASE64, data + "TWE", Quote.of(data + "TWE") + " is not a valid base64 encoding -- length must be a "
                    + "multiple of 4 once padded (RFC 4648, §5.3)", "a base64 encoding");
            for (String[] fault : new String[][] {{"TW$=", "Illegal base64 character 24"},
                    {"TWé=", "Illegal base64 character -17"}, {"TW中=", "Illegal base64 character 3f"},
                    {"😀😀😀😀", "Illegal base64 character 3f"}, {"TW=A", "Input byte array has wrong 4-byte ending unit"},
                    {"T===", "Last unit does not have enough valid bits"},
                    {"TQ==TWFu", "Input byte array has incorrect ending byte at " + (data.length() + 4)}}) {
                String text = data + fault[0];
                syntax(BASE64, text, Quote.of(text) + rfc + (text.codePointCount(0, text.length()) < 24 ? fault[1]
                        : "expected base64, which java.util.Base64 refuses"), "a base64 encoding");
            }
            String url = data + "+/==";
            syntax(BASE64URL, url, Quote.of(url) + " is not valid base64url (RFC 4648, §5.3): " + (url.length() < 24
                    ? "Illegal base64 character 2b" : "expected base64url, which java.util.Base64 refuses"),
                    "a base64url encoding");
        }
    }

    @Test
    void base64urlRefusalsNameTheirOwnAlphabet() {
        syntax(BASE64URL, "TWE", "\"TWE\" is not a valid base64url encoding -- length must be a multiple of 4 once "
                + "padded (RFC 4648, §5.3)", "a base64url encoding");
        syntax(BASE64URL, "+/==", "\"+/==\" is not valid base64url (RFC 4648, §5.3): Illegal base64 character 2b",
                "a base64url encoding");
        syntax(BASE64URL, "T===", "\"T===\" is not valid base64url (RFC 4648, §5.3): Last unit does not have enough "
                + "valid bits", "a base64url encoding");
    }

    @Test
    void base32RefusalsNameTheLengthThePaddingOrTheCharacter() {
        syntax(BASE32, "MY=====", "\"MY=====\" is not a valid base32 encoding -- length must be a multiple of 8 once "
                + "padded (RFC 4648 §6, §5.3)", "a base32 encoding");
        syntax(BASE32, "MZXW6Y==", "\"MZXW6Y==\" is not a valid base32 encoding -- 2 padding characters is not a legal "
                + "count (RFC 4648 §6)", "a base32 encoding");
        syntax(BASE32, "========", "\"========\" is not a valid base32 encoding -- 8 padding characters is not a legal "
                + "count (RFC 4648 §6)", "a base32 encoding");
        syntax(BASE32, "$=======", "\"$=======\" is not a valid base32 encoding -- 7 padding characters is not a legal "
                + "count (RFC 4648 §6)", "a base32 encoding");
        syntax(BASE32, "my======", "\"my======\" is not a valid base32 encoding -- \"m\" is not in the base32 alphabet "
                + "(RFC 4648 §6)", "a base32 encoding");
        syntax(BASE32, "MZ=W6YTB", "\"MZ=W6YTB\" is not a valid base32 encoding -- \"=\" is not in the base32 alphabet "
                + "(RFC 4648 §6)", "a base32 encoding");
        syntax(BASE32, "Mé======", "\"Mé======\" is not a valid base32 encoding -- \"é\" is not in the "
                + "base32 alphabet (RFC 4648 §6)", "a base32 encoding");
        syntax(BASE32, "😀MZXW6Y", "\"😀MZXW6Y\" is not a valid base32 encoding -- length must be a multiple of 8 "
                + "once padded (RFC 4648 §6, §5.3)", "a base32 encoding");
        syntax(BASE32, "😀MZXW6YT", "\"😀MZXW6YT\" is not a valid base32 encoding -- \"\\uD83D\" is not "
                + "in the base32 alphabet (RFC 4648 §6)", "a base32 encoding");
    }

    @Test
    void hexRefusalsEndInHexFormatsWords() {
        syntax(HEX, "abc", "\"abc\" is not valid hex (RFC 4648 §8, §5.3): string length not even: 3", "a hex encoding");
        syntax(HEX, "zz", "\"zz\" is not valid hex (RFC 4648 §8, §5.3): not a hexadecimal digit: \"z\" = 122",
                "a hex encoding");
        syntax(HEX, "aé", "\"aé\" is not valid hex (RFC 4648 §8, §5.3): not a hexadecimal digit: "
                + "\"é\" = 233", "a hex encoding");
        syntax(HEX, "😀", "\"😀\" is not valid hex (RFC 4648 §8, §5.3): string length not even: 1", "a hex encoding");
        syntax(HEX, "a😀", "\"a😀\" is not valid hex (RFC 4648 §8, §5.3): not a hexadecimal digit: "
                + "\"\\uD83D\" = 55357", "a hex encoding");
        syntax(HEX, "ab==", "\"ab==\" is not valid hex (RFC 4648 §8, §5.3): not a hexadecimal digit: \"=\" = 61",
                "a hex encoding");
    }

    @Test
    void eachLengthFacetIsWordedInOctets() {
        BytesParser min = new BytesParser(new BytesType(Encoding.HEX, Optional.empty(), Optional.of(4L),
                Optional.empty()));
        validation(min, "aabb", "\"aabb\" decodes to 2 bytes, less than the minimum 4", "at least 4 bytes");
        BytesParser max = new BytesParser(new BytesType(Encoding.BASE64, Optional.empty(), Optional.empty(),
                Optional.of(2L)));
        validation(max, "TWFu", "\"TWFu\" decodes to 3 bytes, more than the maximum 2", "at most 2 bytes");
        BytesParser exact = new BytesParser(new BytesType(Encoding.BASE32, Optional.of(2L), Optional.empty(),
                Optional.empty()));
        validation(exact, "MY======", "\"MY======\" decodes to 1 bytes, not the required 2", "exactly 2 bytes");
    }

    /** The bounds are judged before the exact length, so a value outside both is refused by the bound. */
    @Test
    void aBoundIsJudgedBeforeTheExactLength() {
        BytesParser all = new BytesParser(new BytesType(Encoding.HEX, Optional.of(3L), Optional.of(2L),
                Optional.of(4L)));
        validation(all, "aa", "\"aa\" decodes to 1 bytes, less than the minimum 2", "at least 2 bytes");
        validation(all, "aabbccddee", "\"aabbccddee\" decodes to 5 bytes, more than the maximum 4", "at most 4 bytes");
        validation(all, "aabbccdd", "\"aabbccdd\" decodes to 4 bytes, not the required 3", "exactly 3 bytes");
    }

    /** A text a length facet refuses is refused for that, whatever else is wrong with it. */
    @Test
    void theLengthIsJudgedBeforeTheAlphabet() {
        BytesParser min = new BytesParser(new BytesType(Encoding.HEX, Optional.empty(), Optional.of(4L),
                Optional.empty()));
        validation(min, "zz", "\"zz\" decodes to 1 bytes, less than the minimum 4", "at least 4 bytes");
    }

    private static void syntax(BytesParser parser, String text, String message, String expected) {
        refused(AtomParseException.class, parser, text, message, expected);
    }

    private static void validation(BytesParser parser, String text, String message, String expected) {
        refused(AtomValidationException.class, parser, text, message, expected);
    }

    private static void refused(Class<? extends AtomTypeException> type, BytesParser parser, String text,
            String message, String expected) {
        AtomTypeException refused = assertThrows(type, () -> parser.read(text), text);
        assertEquals(message, refused.getMessage(), text);
        assertEquals(expected, refused.expected(), text);
    }
}
