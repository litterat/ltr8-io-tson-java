package io.ltr8.tson.atom.parser;

import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomTypeException;
import io.ltr8.tson.atom.AtomValidationException;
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
     * The faults above, after data long enough that {@code java.util.Base64} judges the text, and after data short
     * enough that the scanner does: the same words either way.
     */
    @Test
    void aLongBase64TextIsWordedAsAShortOneIs() {
        String rfc = " is not valid base64 (RFC 4648, §5.3): ";
        for (String data : new String[] {"TWFu".repeat(4), "TWFu".repeat(5), "TWFu".repeat(6), "TWFu".repeat(40)}) {
            int at = data.length();
            syntax(BASE64, data + "TWE", Quote.of(data + "TWE") + " is not a valid base64 encoding -- length must be a "
                    + "multiple of 4 once padded (RFC 4648, §5.3)", "a base64 encoding");
            syntax(BASE64, data + "TW$=", Quote.of(data + "TW$=") + rfc + "Illegal base64 character 24",
                    "a base64 encoding");
            syntax(BASE64, data + "TWé=", Quote.of(data + "TWé=") + rfc + "Illegal base64 character -17",
                    "a base64 encoding");
            syntax(BASE64, data + "TW中=", Quote.of(data + "TW中=") + rfc + "Illegal base64 character 3f",
                    "a base64 encoding");
            syntax(BASE64, data + "😀😀😀😀", Quote.of(data + "😀😀😀😀") + rfc + "Illegal base64 character 3f",
                    "a base64 encoding");
            syntax(BASE64, data + "TW=A", Quote.of(data + "TW=A") + rfc + "Input byte array has wrong 4-byte ending unit",
                    "a base64 encoding");
            syntax(BASE64, data + "T===", Quote.of(data + "T===") + rfc + "Last unit does not have enough valid bits",
                    "a base64 encoding");
            syntax(BASE64, data + "TQ==TWFu", Quote.of(data + "TQ==TWFu") + rfc
                    + "Input byte array has incorrect ending byte at " + (at + 4), "a base64 encoding");
            syntax(BASE64URL, data + "+/==", Quote.of(data + "+/==") + " is not valid base64url (RFC 4648, §5.3): "
                    + "Illegal base64 character 2b", "a base64url encoding");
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

    /** Text out of form is a parse error even where its length would also break a facet. */
    @Test
    void theAlphabetIsJudgedBeforeTheLength() {
        BytesParser min = new BytesParser(new BytesType(Encoding.HEX, Optional.empty(), Optional.of(4L),
                Optional.empty()));
        syntax(min, "zz", "\"zz\" is not valid hex (RFC 4648 §8, §5.3): not a hexadecimal digit: \"z\" = 122",
                "a hex encoding");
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
