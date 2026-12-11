package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * A mailbox parser with {@code allowDotAtomDomain} accepts exactly the language of {@link LegacyMailboxPattern},
 * RFC 5322's {@code dot-atom-text "@" dot-atom-text}: a hand table of the edges, every
 * UTF-16 unit on each side of the {@code @}, every string up to length six over an alphabet of the characters that
 * decide the shape, and a million seeded fuzzed strings: mailboxes with up to two fragments inserted or replaced, and
 * runs of fragments weighted toward {@code @} and {@code .}. Every form agrees, and an accepted text splits at its one
 * {@code @}.
 */
class MailboxEquivalenceTest {

    private static final MailboxParser DOT_ATOM = Mailbox.parser().allowDotAtomDomain(true).build();

    private static final String ATEXT = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
            + "!#$%&'*+-/=?^_`{|}~";

    private static final String ALPHABET = "a@.-_ \"";

    /** The characters that decide the shape, then the near misses: specials, space, controls, beyond ASCII. */
    private static final String[] FUZZ = {"@", "@", ".", ".", "..", "a", "Z", "0", "-", "_", "~", "!", "#", "`", "{",
        "}", "|", "ab", "x.y", " ", "\t", "\n", "\r", "\"", "(", ")", "[", "]", "<", ">", ",", ";", ":", "\\", "\u007F",
        "\u0000", "\u00E9", "\u0661", "\uFF20", "\uFF0E", "\uD83D\uDE00", "\uD83D", "\uDE00", "\uFEFF", "\u0085",
        "\u2028", "\u2029"};

    @Test
    void theHandTable() {
        List<String> table = new ArrayList<>(List.of("", "@", "@@", "a", "a@", "@a", "a@b", "x@y", "a@b@c", "a@@b",
                "a@b@", "@a@b", ".a@b", "a.@b", "a..b@c", "a@.b", "a@b.", "a@b..c", ".@.", "a.b.c@d.e.f", ".", "..",
                "a.", ".a", "a.b", "ada@example.com", "ada.lovelace@example.co.uk", "UPPER@EXAMPLE.COM",
                "a@localhost", "a@-example.com", "a@example-.com", "a@-", "a@_", "a@_dmarc.example.com",
                "a@example.com_", "a@123", "a@1.2.3.4", "a@192.0.2.1", "a@!#$%", "-@-", "_@_",
                "\"a b\"@example.com", "a@[192.0.2.1]", "a@[IPv6:2001:db8::1]", "a(comment)@example.com",
                "a @example.com", "a@ example.com", " a@b", "a@b ", "a@b\n", "a@b\r\n", "\na@b", "a\n@b", "a@b\u0000",
                "a@b\u0085", "a@b\u2028", "a@b\u2029", "\uFEFFa@b", "a@b\uFEFF", "j\u00F6rg@example.com",
                "a@b\u00FCcher.example", "a@xn--bcher-kva.example", "\u7528\u6237@\u4F8B\u5B50.\u5E7F\u544A",
                "a\uD83D\uDE00@b", "a@b\uD83D\uDE00", "a\uD83D@b", "a@b\uDE00", "a\uFF20b", "a@b\uFF0Ec",
                "\uFF41@b", "a\\@b", "a\"b@c", "a,b@c", "a;b@c", "a:b@c", "a<b@c", "a>b@c"));
        for (int i = 0; i < ATEXT.length(); i++) {
            char c = ATEXT.charAt(i);
            table.add(c + "@b");
            table.add("a@" + c);
            table.add("a" + c + "a@b" + c + "b");
        }
        for (char c = 0; c < 128; c++) {
            if (ATEXT.indexOf(c) < 0) {
                table.add(c + "@b");
                table.add("a" + c + "@b");
                table.add("a@b" + c);
                table.add("a@" + c + "b");
            }
        }
        table.add("a".repeat(64) + "@" + "b".repeat(63) + ".com");
        table.add("a".repeat(65) + "@example.com");
        table.add("a@" + ("b".repeat(63) + ".").repeat(4) + "com");
        table.add("a@" + "b".repeat(300));
        table.add("x".repeat(5000) + "@" + "y.".repeat(200) + "z");
        table.add("x.".repeat(200) + "@y");
        table.add("x.".repeat(200) + "x@" + "y".repeat(5000));
        for (String text : table) {
            agree(text);
        }
        assertTrue(table.size() > 500, () -> "the table holds " + table.size());
    }

    @Test
    void everyUnitOnEachSide() {
        for (int c = 0; c <= Character.MAX_VALUE; c++) {
            String unit = String.valueOf((char) c);
            agree(unit + "@b");
            agree("a" + unit + "@b");
            agree("a@" + unit);
            agree("a@b" + unit);
        }
    }

    @Test
    void everyShortStringOverTheAlphabet() {
        char[] text = new char[6];
        for (int length = 0; length <= text.length; length++) {
            int count = (int) Math.pow(ALPHABET.length(), length);
            for (int n = 0; n < count; n++) {
                int rest = n;
                for (int i = 0; i < length; i++) {
                    text[i] = ALPHABET.charAt(rest % ALPHABET.length());
                    rest /= ALPHABET.length();
                }
                agree(new String(text, 0, length));
            }
        }
    }

    @Test
    void fuzzedStringsWeightedTowardTheShape() {
        Random random = new Random(1281);
        int accepted = 0;
        for (int n = 0; n < 1_000_000; n++) {
            StringBuilder text = new StringBuilder();
            if (random.nextBoolean()) {
                side(random, text);
                text.append('@');
                side(random, text);
                for (int edits = random.nextInt(3); edits > 0; edits--) {
                    int at = random.nextInt(text.length() + 1);
                    String fragment = FUZZ[random.nextInt(FUZZ.length)];
                    if (random.nextBoolean() && at < text.length()) {
                        text.replace(at, at + 1, fragment);
                    } else {
                        text.insert(at, fragment);
                    }
                }
            } else {
                for (int i = random.nextInt(14); i > 0; i--) {
                    text.append(random.nextInt(3) > 0 ? FUZZ[random.nextInt(5)] + ATEXT.charAt(random.nextInt(
                            ATEXT.length())) : FUZZ[random.nextInt(FUZZ.length)]);
                }
            }
            accepted += agree(text.toString()) ? 1 : 0;
        }
        int total = accepted;
        assertTrue(total > 100_000, () -> total + " accepted");
    }

    /** One to four atoms of one to three {@code atext} characters, dot-separated. */
    private static void side(Random random, StringBuilder text) {
        for (int atom = random.nextInt(4); atom >= 0; atom--) {
            for (int c = random.nextInt(3); c >= 0; c--) {
                text.append(ATEXT.charAt(random.nextInt(ATEXT.length())));
            }
            if (atom > 0) {
                text.append('.');
            }
        }
    }

    /**
     * The pattern recurses once per atom after the first on a side, so a text of thousands of atoms overflows the
     * matcher's stack and the oracle has no verdict for it; the scanner reads it in one pass.
     */
    @Test
    void whereThePatternOverflowsTheScannerAnswers() throws InterruptedException {
        String accepted = "a@" + "y.".repeat(10_000) + "z";
        String refused = "x.".repeat(10_000) + "@y";
        Throwable[] oracle = new Throwable[2];
        Thread small = new Thread(null, () -> {
            for (int i = 0; i < 2; i++) {
                try {
                    LegacyMailboxPattern.matches(i == 0 ? accepted : refused);
                } catch (StackOverflowError e) {
                    oracle[i] = e;
                }
            }
        }, "small stack", 256 * 1024);
        small.start();
        small.join();
        assertTrue(oracle[0] instanceof StackOverflowError && oracle[1] instanceof StackOverflowError);
        assertEquals("y.", DOT_ATOM.parse(accepted).domain().substring(0, 2));
        MailboxSyntaxException thrown = assertThrows(MailboxSyntaxException.class, () -> DOT_ATOM.parse(refused));
        assertEquals(List.of(MailboxSyntaxException.Reason.EMPTY_ATOM, 20_000),
                List.of(thrown.reason(), thrown.index()));
    }

    /** The pattern is matched whole, with no {@code $}: a line terminator ends nothing, and is a character. */
    @Test
    void aTrailingLineTerminatorIsACharacterToBoth() {
        for (String text : List.of("a@b\n", "a@b\r\n", "a@b\r", "a@b\u0085", "a@b\u2028")) {
            assertFalse(LegacyMailboxPattern.matches(text), text);
            assertFalse(DOT_ATOM.isValid(text), text);
        }
    }

    private static boolean agree(String text) {
        boolean expected = LegacyMailboxPattern.matches(text);
        assertEquals(expected, DOT_ATOM.isValid(text), () -> "isValid " + escaped(text));
        Optional<Mailbox> tried = DOT_ATOM.tryParse(text);
        assertEquals(expected, tried.isPresent(), () -> "tryParse " + escaped(text));
        if (expected) {
            Mailbox mailbox = DOT_ATOM.parse(text);
            int at = text.indexOf('@');
            assertEquals(List.of(text, text.substring(0, at), text.substring(at + 1)),
                    List.of(mailbox.toString(), mailbox.localPart(), mailbox.domain()), () -> escaped(text));
            assertEquals(mailbox, tried.orElseThrow());
        } else {
            try {
                DOT_ATOM.parse(text);
                throw new AssertionError("parse accepted " + escaped(text));
            } catch (MailboxSyntaxException refused) {
                assertTrue(refused.index() >= 0 && refused.index() <= text.length(), () -> escaped(text));
            }
        }
        return expected;
    }

    private static String escaped(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            out.append(c >= 0x20 && c < 0x7F ? String.valueOf(c) : String.format("\\u%04X", (int) c));
        }
        return out.append('"').toString();
    }
}
