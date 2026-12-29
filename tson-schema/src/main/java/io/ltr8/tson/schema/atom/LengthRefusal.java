package io.ltr8.tson.schema.atom;

import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.unicode.units.CodePoints;

/**
 * A text longer than the library reading its atom takes, refused as [TSON-DATA] §9.1's limits are: the text is not
 * judged, so this is a refusal and never an {@link AtomTypeException}. The reader that handed the
 * atom its text states the position.
 */
public final class LengthRefusal {

    private LengthRefusal() {
    }

    /**
     * @param atom the atom's name, {@code media_type}
     * @param bound the most code points the library reads
     */
    public static LimitExceededException of(String atom, long bound) {
        return refusal(atom, bound, "code points");
    }

    /** A value longer, in its normalization form, than the library reads. */
    public static LimitExceededException normalized(String atom, long bound) {
        return refusal(atom, bound, "code points once normalized");
    }

    /**
     * Refuses a numeric text longer than {@code ltr8-number} reads, judged before its form as the library judges it,
     * so that a refusal for length is never worded as a text that is no number.
     */
    public static void number(CharSequence text, int from, int to) {
        if (CodePoints.isLongerThan(text, from, to, LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH)) {
            throw of("number", LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH);
        }
    }

    /** A text decoding to more octets than the library reads, {@code bound} of them. */
    public static LimitExceededException octets(String atom, long bound) {
        return refusal(atom, bound, "bytes");
    }

    private static LimitExceededException refusal(String atom, long bound, String unit) {
        String article = "aeiou".indexOf(atom.charAt(0)) >= 0 ? "an " : "a ";
        return new LimitExceededException(article + atom + " longer than this processor reads (" + bound + " " + unit
                + "); the document is not being judged", Math.toIntExact(bound), "at most " + bound + " " + unit,
                "more than " + bound + " " + unit, null);
    }
}
