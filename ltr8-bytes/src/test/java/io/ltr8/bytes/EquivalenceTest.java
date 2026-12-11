package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Every text reads as {@link LegacyBytesCodec} read it, in every encoding: the same octets where it accepted the text,
 * and where it refused it a refusal from which its words are rebuilt exactly: from the reason and index where the
 * scanner judged the text, and from the cause where the JDK's decoder did. Every array of octets is written as it
 * wrote it. Over a hand table, every length from 0 to 40 in every character the four alphabets use and more, every
 * count of padding, padding moved into the middle, each character replaced by one of another alphabet, by another
 * case, by whitespace or by a character beyond ASCII, and every final character's trailing bits.
 */
class EquivalenceTest {

    /** The characters a fuzzed text is drawn from: every alphabet's, padding, whitespace, and beyond ASCII. */
    private static final String POOL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/-_="
            + " \t\r\n.,:!$?@\u0000\u007f\u0080\u0085 éÿĀ  中﻿Ａ١"
            + "😀𐀀";

    private static final String EVERY_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/-_";

    private static final List<String> HAND = List.of("", "TWFu", "TWE=", "TQ==", "TWE", "TQ=", "T", "====",
            "T===", "TW=A", "TW=$", "TWE=TWFu", "TQ==TWFu", "TQ==TQ==", "TR==", "TWF=", "TWFuTQ==", "+/+/", "-_-_",
            "+/==", "-_==", "TWé=", "TW😀", "AA=😀AAA", "=😀=", "😀==",
            "MY======", "MZXQ====", "MZXW6===", "MZXW6YQ=", "MZXW6YTB", "MZXW6YTBOI======", "MY=====", "MZXW6Y==",
            "========", "M=======", "MZ=W6YTB", "my======", "Mz======", "MZXW6YT=", "MZXW6YTBMY======",
            "MY======MZXW6YTB", "MZXW6YTBOI", "MZXW6YT1", "MZXW6YT8", "MZXW6YT0", "deadbeef", "DEADBEEF", "DeAdBeEf",
            "abc", "zz", "ab==", "0x12", "０１", "aé", "😀", " TWFu", "TWFu ", "TW\nFu",
            "TWFu\r\n", "éééé", "ĀĀĀĀ", "﻿TWFu", "TWFu ");

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void theHandTableReadsAsTheOldRead(BytesEncoding encoding) {
        for (String text : HAND) {
            assertSameRead(encoding, text);
        }
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void everyLengthToFortyInEveryCharacterReadsAsTheOldRead(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 11);
        for (int length = 0; length <= 40; length++) {
            for (int n = 0; n < 400; n++) {
                assertSameRead(encoding, randomText(random, length, POOL));
            }
            for (int n = 0; n < 400; n++) {
                assertSameRead(encoding, randomText(random, length, alphabetOf(encoding)));
            }
        }
    }

    /** Valid texts, then every single-character change of each: the cases a random text is unlikely to reach. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void everyChangeToAValidTextReadsAsTheOldRead(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 23);
        String replacements = POOL + alphabetOf(encoding).toLowerCase() + alphabetOf(encoding).toUpperCase();
        for (int count = 0; count <= 30; count++) {
            byte[] octets = new byte[count];
            random.nextBytes(octets);
            String valid = LegacyBytesCodec.encode(encoding, octets);
            for (String text : variants(valid, replacements, random)) {
                assertSameRead(encoding, text);
            }
        }
    }

    /** Every count of padding after every count of data characters, legal and not, at every length to 40. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void everyCountOfPaddingReadsAsTheOldRead(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 31);
        String alphabet = alphabetOf(encoding);
        for (int length = 0; length <= 40; length++) {
            for (int pads = 0; pads <= length; pads++) {
                for (int n = 0; n < 8; n++) {
                    String data = randomText(random, length - pads, alphabet);
                    assertSameRead(encoding, data + "=".repeat(pads));
                    assertSameRead(encoding, "=".repeat(pads) + data);
                }
            }
        }
    }

    /** Each encoding's texts read in every other encoding, so that each alphabet meets the others' characters. */
    @Test
    void eachEncodingsTextsReadInTheOthersAsTheOldRead() {
        Random random = new Random(41);
        for (BytesEncoding writer : BytesEncoding.values()) {
            for (int count = 0; count <= 40; count++) {
                byte[] octets = new byte[count];
                random.nextBytes(octets);
                String text = LegacyBytesCodec.encode(writer, octets);
                for (BytesEncoding reader : BytesEncoding.values()) {
                    assertSameRead(reader, text);
                    assertSameRead(reader, text.toLowerCase());
                    assertSameRead(reader, text.toUpperCase());
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void largeFuzzReadsAsTheOldRead(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 53);
        String alphabet = alphabetOf(encoding) + "=";
        for (int n = 0; n < 60_000; n++) {
            int length = random.nextInt(4) == 0 ? random.nextInt(200) : encoding.quantum * random.nextInt(12);
            String text = random.nextInt(3) == 0 ? randomText(random, length, POOL)
                    : randomText(random, length, alphabet);
            assertSameRead(encoding, text);
        }
    }

    /**
     * Texts either side of the length from which the JDK decodes, read whole and as a range of a buffer whose own
     * length is on the other side: the verdict and octets the old read gave, whichever path takes them.
     */
    @ParameterizedTest
    @EnumSource(value = BytesEncoding.class, names = {"BASE64", "BASE64URL"})
    void textsAtTheThresholdReadAsTheOldRead(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 67);
        String alphabet = alphabetOf(encoding);
        for (int length = JdkBase64.SHORTEST - 5; length <= JdkBase64.SHORTEST + 5; length++) {
            for (int n = 0; n < 200; n++) {
                String text = randomText(random, length, n % 2 == 0 ? alphabet : alphabet + "==" + POOL);
                if (n % 3 == 0 && length >= 2) {
                    text = text.substring(0, length - 2) + "==";
                }
                assertSameRead(encoding, text);
                String legacy = legacy(encoding, text);
                for (String[] around : new String[][] {{"", "AAAAAAAA"}, {"TWFu", "TWFu"}}) {
                    String buffer = around[0] + text + around[1];
                    int from = around[0].length();
                    String ranged;
                    try {
                        ranged = HexFormat.of().formatHex(encoding.parse(buffer, from, from + text.length()));
                    } catch (BytesSyntaxException e) {
                        ranged = "refused: " + LegacyBytesCodec.words(encoding, e.index() < 0 ? e
                                : new BytesSyntaxException(encoding, e.reason(), e.index() - from, text, 0,
                                        text.length()), text);
                    }
                    LegacyBytesCodec.assertSameOutcome(legacy, ranged, text,
                            () -> encoding + " ranged " + escaped(buffer));
                }
            }
        }
    }

    /** Every array of every length to 64, and an array of each single octet, written as the old writers wrote it. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void octetsAreWrittenAsTheOldWritersWroteThem(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 61);
        for (int count = 0; count <= 64; count++) {
            for (int n = 0; n < 50; n++) {
                byte[] octets = new byte[count];
                random.nextBytes(octets);
                assertEquals(LegacyBytesCodec.encode(encoding, octets), encoding.text(octets));
            }
        }
        for (int octet = 0; octet < 256; octet++) {
            byte[] octets = {(byte) octet};
            assertEquals(LegacyBytesCodec.encode(encoding, octets), encoding.text(octets));
        }
    }

    private static void assertSameRead(BytesEncoding encoding, String text) {
        LegacyBytesCodec.assertSameOutcome(legacy(encoding, text), library(encoding, text), text,
                () -> encoding + " " + escaped(text));
    }

    /** The octets as hex, or the refusal's words, so that two reads compare whole. */
    private static String legacy(BytesEncoding encoding, String text) {
        try {
            return HexFormat.of().formatHex(LegacyBytesCodec.decode(encoding, text));
        } catch (LegacyBytesCodec.Refused e) {
            return "refused: " + e.getMessage();
        }
    }

    private static String library(BytesEncoding encoding, String text) {
        String outcome;
        try {
            outcome = HexFormat.of().formatHex(encoding.parse(text));
        } catch (BytesSyntaxException e) {
            // The JDK's decoder judges a text of whole quanta exactly where JdkBase64 takes it; the scanner, which
            // gives the reason and index the words are rebuilt from, judges every other.
            boolean decoded = JdkBase64.decodes(encoding, text, 0, text.length()) && text.length() % 4 == 0;
            assertEquals(decoded, e.reason() == BytesSyntaxException.Reason.DECODER, "reason " + e.reason());
            outcome = "refused: " + LegacyBytesCodec.words(encoding, e, text);
        }
        boolean refused = outcome.startsWith("refused: ");
        assertEquals(!refused, encoding.isValid(text), "isValid");
        assertEquals(refused ? null : outcome, encoding.tryParse(text).map(HexFormat.of()::formatHex).orElse(null),
                "tryParse");
        return outcome;
    }

    private static List<String> variants(String valid, String replacements, Random random) {
        Set<String> texts = new LinkedHashSet<>();
        texts.add(valid);
        for (int at = 0; at <= valid.length(); at++) {
            String before = valid.substring(0, at);
            String after = valid.substring(at);
            texts.add(before + "=" + after);
            texts.add(before + " " + after);
            texts.add(before + "\n" + after);
            texts.add(before + "\r\n" + after);
            texts.add(before + "==" + after);
            if (at < valid.length()) {
                String rest = valid.substring(at + 1);
                texts.add(before + rest);
                for (int n = 0; n < 6; n++) {
                    texts.add(before + replacements.charAt(random.nextInt(replacements.length())) + rest);
                }
                texts.add(before + Character.toLowerCase(valid.charAt(at)) + rest);
                texts.add(before + Character.toUpperCase(valid.charAt(at)) + rest);
            }
        }
        // The last data character with each value its alphabet has, so that every trailing bit is set somewhere.
        int last = valid.length() - 1;
        while (last >= 0 && valid.charAt(last) == '=') {
            last--;
        }
        if (last >= 0) {
            for (char c : EVERY_ALPHABET.toCharArray()) {
                texts.add(valid.substring(0, last) + c + valid.substring(last + 1));
            }
        }
        return new ArrayList<>(texts);
    }

    static String alphabetOf(BytesEncoding encoding) {
        return switch (encoding) {
            case BASE64 -> "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
            case BASE64URL -> "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
            case BASE32 -> "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
            case BASE16 -> "0123456789abcdefABCDEF";
        };
    }

    static String randomText(Random random, int length, String pool) {
        StringBuilder text = new StringBuilder(length);
        while (text.length() < length) {
            char c = pool.charAt(random.nextInt(pool.length()));
            if (Character.isHighSurrogate(c) && random.nextBoolean() && text.length() + 2 <= length) {
                int at = pool.indexOf(c);
                text.append(c).append(pool.charAt(at + 1));
            } else {
                text.append(c);
            }
        }
        return text.toString();
    }

    private static String escaped(String text) {
        StringBuilder out = new StringBuilder("\"");
        text.chars().forEach(c -> out.append(c >= 0x20 && c < 0x7f ? String.valueOf((char) c)
                : String.format("\\u%04x", c)));
        return out.append('"').toString();
    }
}
