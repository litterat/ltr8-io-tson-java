package io.ltr8.tson.atom.parser;

import io.ltr8.datetime.DateTimeSyntaxException;
import io.ltr8.datetime.DateTimeTextException;
import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomValidationException;
import io.ltr8.tson.base.WriteException;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * {@code ltr8-datetime}'s refusals of a date, a time and a datetime worded as this vocabulary's diagnostics, the
 * library's messages never being shown. Every syntax refusal is a parse error ([TSON-DATA] §5.4: a token not of the
 * named format, and a leap second, are resolver errors); a bound or {@code fraction_digits} refusing a value is a
 * validation error; a host value the form cannot spell is a {@link WriteException}, the encoding having nowhere to
 * put it.
 */
final class TemporalRefusal {

    private static final int NANOSECOND_DIGITS = 9;

    private TemporalRefusal() {
    }

    /**
     * Text out of form is worded by the form it should have; a fraction finer than a nanosecond by its digits; a
     * field out of range by the library's {@link DateTimeSyntaxException#detail()}.
     *
     * @param atom the atom's name, {@code date}
     * @param production RFC 3339's name for the form, {@code full-date}
     * @param form the form as a pattern, {@code YYYY-MM-DD}
     */
    static AtomParseException syntax(String text, DateTimeSyntaxException refused, String atom, String production,
            String form) {
        String expected = "an RFC 3339 " + production;
        return switch (refused.reason()) {
            case DIGIT, SEPARATOR, OFFSET, END, TRAILING -> new AtomParseException("'" + text + "' is not a valid "
                    + atom + " -- expected RFC 3339 " + production + ", " + form + " (§5.4)", expected);
            case FRACTION_LENGTH -> new AtomParseException("'" + text + "' states " + digitsFrom(text,
                    refused.index() - NANOSECOND_DIGITS) + " fractional-second digits, where a " + atom
                    + " carries at most " + NANOSECOND_DIGITS + " -- one nanosecond is the finest resolution the "
                    + "value space admits (§5.5)", "at most " + NANOSECOND_DIGITS + " fractional-second digits");
            default -> new AtomParseException("'" + text + "' is not a valid " + atom + " (§5.4): it "
                    + refused.detail(), expected);
        };
    }

    /**
     * {@code fraction_digits} refusing a value: one that is not a whole number of 10<sup>-N</sup> seconds, however
     * many digits spell it.
     */
    static AtomValidationException fraction(String text, Optional<Long> fractionDigits, String atom) {
        long allowed = fractionDigits.orElseThrow();
        return new AtomValidationException("'" + text + "' is not a whole number of 10^-" + allowed
                + " seconds, which is the resolution this " + atom + " admits",
                "a whole number of 10^-" + allowed + " seconds");
    }

    /** A bound refusing a value, by the name the library's constraint shares with {@link Bounds.Bound}. */
    static <T> AtomValidationException bound(String text, String constraint, Optional<T> min, Optional<T> exclusiveMin,
            Optional<T> max, Optional<T> exclusiveMax) {
        Bounds.Bound bound = Bounds.Bound.valueOf(constraint);
        T limit = switch (bound) {
            case MIN -> min.orElseThrow();
            case EXCLUSIVE_MIN -> exclusiveMin.orElseThrow();
            case MAX -> max.orElseThrow();
            case EXCLUSIVE_MAX -> exclusiveMax.orElseThrow();
        };
        return Bounds.violation(text, Bounds.CHRONOLOGICAL, bound, limit);
    }

    /**
     * {@code tson-schema} refuses an incoherent body before a parser is built ({@code AtomCoherence},
     * {@code FractionDigits}), so a builder's refusal here is an invariant broken.
     */
    static WriteException unwritable(DateTimeTextException refused, String atom) {
        return new WriteException("'" + refused.value() + "' cannot be written as a " + atom + " (§5.4): RFC 3339 "
                + switch (refused.reason()) {
                    case YEAR -> "writes a year as four digits, 0000 to 9999";
                    case OFFSET_SECONDS -> "writes an offset in hours and minutes, and this one has seconds";
                }, refused);
    }

    static <P> P build(Supplier<P> build) {
        try {
            return build.get();
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new IllegalStateException("a temporal facet reached a reader without its coherence check", e);
        }
    }

    private static int digitsFrom(String text, int at) {
        int end = at;
        while (end < text.length() && text.charAt(end) >= '0' && text.charAt(end) <= '9') {
            end++;
        }
        return end - at;
    }
}
