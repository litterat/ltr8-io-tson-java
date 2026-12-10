package io.ltr8.number;

import java.nio.CharBuffer;
import java.util.List;

/**
 * A text placed as a caller may hold it: a whole {@code String}, a {@code StringBuilder}, a {@code CharBuffer}, and a
 * range of a larger buffer whose neighbours would continue a number, so a read that strays outside its range reads
 * them and is caught.
 */
record Placements(CharSequence sequence, int begin, int end, String name) {

    private static final String BEFORE = "-1";
    private static final String AFTER = "5e_";

    static List<Placements> of(String text) {
        String buffered = BEFORE + text + AFTER;
        return List.of(
                new Placements(text, 0, text.length(), "String"),
                new Placements(new StringBuilder(text), 0, text.length(), "StringBuilder"),
                new Placements(CharBuffer.wrap(text), 0, text.length(), "CharBuffer"),
                new Placements(buffered, BEFORE.length(), BEFORE.length() + text.length(), "range of a String"),
                new Placements(new StringBuilder(buffered), BEFORE.length(), BEFORE.length() + text.length(),
                        "range of a StringBuilder"));
    }

    /**
     * Whether a refusal's index is asserted here: in a whole {@code String} and a range of a {@code StringBuilder},
     * which between them place the text at 0 and past it in each kind of sequence; the others cost an exception each.
     */
    boolean measuresIndex() {
        return name.equals("String") || name.equals("range of a StringBuilder");
    }

    /** {@code index} as the placement's own, into its sequence rather than the text. */
    int shift(int index) {
        return index + begin;
    }
}
