package io.ltr8.number;

import java.util.Random;

/**
 * Texts built from the pieces numbers are made of, so a random text is near a number far more often than a random
 * string of characters is. {@code tson-json}'s tests hold a copy, which fuzzes its lexer against
 * {@link NumberGrammar#JSON}.
 */
final class NumberFragments {

    static final String[] FRAGMENTS = {
            "-", "+", "0", "1", "9", "00", "12", ".", ".5", "e", "E", "e+", "e-", "_", "x", "0x", "1F", "o", "b", "p",
            ".nan", ".inf", ".infinity", "nan", "Infinity", "i", "j", "/", " ", "٠"};

    private NumberFragments() {
    }

    /** One to six fragments, joined. */
    static String fuzz(Random random) {
        int count = 1 + random.nextInt(6);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < count; i++) {
            text.append(FRAGMENTS[random.nextInt(FRAGMENTS.length)]);
        }
        return text.toString();
    }
}
