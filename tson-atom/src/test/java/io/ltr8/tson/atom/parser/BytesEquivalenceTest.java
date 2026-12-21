package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.binary.BytesType;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Every text reads through {@link BytesParser} as {@link LegacyBytesRead} read it, under every alphabet and random
 * length facets: the same octets, or a refusal of the same class with the same message and {@code expected} to the
 * character; and every array is written as it wrote it.
 */
class BytesEquivalenceTest {

    private static final String POOL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/-_====="
            + " \n.$?\u0000\u0080éÿĀ中﻿ 😀";

    @Test
    void everyTextReadsAndEveryArrayWritesAsTheOldBytesParser() {
        Random random = new Random(3);
        for (int n = 0; n < 2_000; n++) {
            BytesType type = randomCoherent(random);
            BytesParser parser = new BytesParser(type);
            for (int t = 0; t < 40; t++) {
                String drawn = random.nextBoolean() ? randomText(random)
                        : LegacyBytesRead.write(type.encoding(), randomOctets(random));
                String text = random.nextInt(4) != 0 || drawn.isEmpty() ? drawn : changed(random, drawn);
                String expected = outcome(() -> LegacyBytesRead.read(type, text));
                assertSameOutcome(expected, outcome(() -> parser.read(text)), type, text);
            }
            byte[] octets = randomOctets(random);
            assertEquals(LegacyBytesRead.write(type.encoding(), octets), parser.write(octets));
        }
    }

    /** Texts long enough that {@code java.util.Base64} judges them, and short ones, read as the old parser read them. */
    @Test
    void everyLongTextReadsAsTheOldBytesParser() {
        Random random = new Random(5);
        for (int n = 0; n < 1_000; n++) {
            BytesType type = randomCoherent(random);
            BytesParser parser = new BytesParser(type);
            for (int t = 0; t < 40; t++) {
                String drawn;
                if (random.nextBoolean()) {
                    StringBuilder text = new StringBuilder();
                    int length = random.nextInt(3) == 0 ? random.nextInt(120) : 4 * random.nextInt(30);
                    while (text.length() < length) {
                        text.append(POOL.charAt(random.nextInt(POOL.length())));
                    }
                    drawn = text.toString();
                } else {
                    byte[] octets = new byte[random.nextInt(90)];
                    random.nextBytes(octets);
                    drawn = LegacyBytesRead.write(type.encoding(), octets);
                }
                String text = random.nextInt(4) != 0 || drawn.isEmpty() ? drawn : changed(random, drawn);
                String expected = outcome(() -> LegacyBytesRead.read(type, text));
                assertSameOutcome(expected, outcome(() -> parser.read(text)), type, text);
            }
        }
    }

    /**
     * The old parser counted a length in UTF-16 units, and the library counts code points, so a text holding a
     * surrogate pair, refused by both as no encoding, may be refused in other words. The old parser judged the alphabet
     * before a length facet and the library judges the length first, so a text the old one refused as no encoding may
     * be refused for its length. Where {@code java.util.Base64} judged the text the library hands on nothing of why,
     * so the old parser's words for it are the JDK's and the new ones are the library's.
     */
    private static void assertSameOutcome(String expected, String actual, BytesType type, String text) {
        if (expected.startsWith("AtomParseException") && actual.startsWith("AtomValidationException")
                && actual.contains(" decodes to ")) {
            return;
        }
        if (actual.contains(", which java.util.Base64 refuses / ")) {
            assertEquals(expected.substring(0, expected.indexOf("§5.3): ")) + expected.substring(
                    expected.lastIndexOf(" / ")), actual.substring(0, actual.indexOf("§5.3): "))
                    + actual.substring(actual.lastIndexOf(" / ")), type + " " + text);
            return;
        }
        if (text.codePointCount(0, text.length()) == text.length()) {
            assertEquals(expected, actual, type + " " + text);
        } else {
            assertEquals(unworded(expected), unworded(actual), type + " " + text);
        }
    }

    private static String unworded(String outcome) {
        int colon = outcome.indexOf(": ");
        return colon < 0 ? outcome : outcome.substring(0, colon) + outcome.substring(outcome.lastIndexOf(" / "));
    }

    private interface Read {
        byte[] read();
    }

    private static String outcome(Read read) {
        try {
            return HexFormat.of().formatHex(read.read());
        } catch (AtomTypeException e) {
            return e.getClass().getSimpleName() + ": " + e.getMessage() + " / " + e.expected();
        }
    }

    private static BytesType randomCoherent(Random random) {
        while (true) {
            BytesType type = new BytesType(BytesType.Encoding.values()[random.nextInt(4)], draw(random), draw(random),
                    draw(random));
            if (type.coherenceCheck().isEmpty()) {
                return type;
            }
        }
    }

    private static Optional<Long> draw(Random random) {
        return random.nextInt(4) == 0 ? Optional.of((long) random.nextInt(10)) : Optional.empty();
    }

    private static byte[] randomOctets(Random random) {
        byte[] octets = new byte[random.nextInt(12)];
        random.nextBytes(octets);
        return octets;
    }

    private static String changed(Random random, String text) {
        int at = random.nextInt(text.length());
        return text.substring(0, at) + POOL.charAt(random.nextInt(POOL.length())) + text.substring(at + 1);
    }

    private static String randomText(Random random) {
        int length = random.nextInt(3) == 0 ? random.nextInt(20) : 4 * random.nextInt(5);
        StringBuilder text = new StringBuilder();
        while (text.length() < length) {
            text.append(POOL.charAt(random.nextInt(POOL.length())));
        }
        return text.toString();
    }
}
