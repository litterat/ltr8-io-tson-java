package io.ltr8.tson.atom.parser;

import io.ltr8.datetime.DateTimeSyntaxException;
import io.ltr8.datetime.DateTimeTextException;
import io.ltr8.datetime.SpanSyntaxException;
import io.ltr8.datetime.SpanTextException;
import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomTypeException;
import io.ltr8.tson.atom.AtomValidationException;
import io.ltr8.tson.base.WriteException;
import io.ltr8.unicode.units.Quote;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * {@code ltr8-datetime}'s refusals of a date, a time, a datetime, a duration and a period worded as this vocabulary's
 * diagnostics, the library's messages never being shown. A syntax refusal is a parse error ([TSON-DATA] §5.4: a token
 * not of the named format, and a leap second, are resolver errors), but for a duration past its magnitude, which
 * §5.4 makes a value rule and so a validation error, and a period past its range, which is one on the same terms; a
 * bound, {@code fraction_digits} or {@code multiple_of} refusing a value is a validation error; a host value the form
 * cannot spell is a {@link WriteException}, the encoding having nowhere to put it.
 */
final class TemporalRefusal {

    private static final int NANOSECOND_DIGITS = 9;
    private static final String LONGEST_SECONDS = "9223372036.854775807";

    private TemporalRefusal() {
    }

    /**
     * Text out of form is worded by the form it should have; a fraction finer than a nanosecond by its digits; a
     * field out of range by the library's {@link DateTimeSyntaxException#detail()}, which {@code detail} is.
     *
     * @param atom the atom's name, {@code date}
     * @param production RFC 3339's name for the form, {@code full-date}
     * @param form the form as a pattern, {@code YYYY-MM-DD}
     */
    static AtomParseException syntax(String text, DateTimeSyntaxException.Reason reason, int index,
            Supplier<String> detail, String atom, String production, String form) {
        String expected = "an RFC 3339 " + production;
        return switch (reason) {
            case DIGIT, SEPARATOR, OFFSET, END, TRAILING -> new AtomParseException(Quote.of(text) + " is not a valid "
                    + atom + " -- expected RFC 3339 " + production + ", " + form + " (§5.4)", expected);
            case FRACTION_LENGTH -> fractionLength(text, index, atom);
            default -> new AtomParseException(Quote.of(text) + " is not a valid " + atom + " (§5.4): it " + detail.get(),
                    expected);
        };
    }

    /**
     * A duration not of the form is worded by its shape, or as having no component; a fraction finer than a
     * nanosecond by its digits; a magnitude past the ceiling by the ceiling.
     */
    static AtomTypeException duration(String text, SpanSyntaxException.Reason reason, int index) {
        return switch (reason) {
            case EMPTY -> new AtomParseException(Quote.of(text) + " is not a valid duration -- at least one component is "
                    + "required (§5.5)", "a duration");
            case FRACTION_LENGTH -> fractionLength(text, index, "duration");
            case MAGNITUDE -> new AtomValidationException(Quote.of(text) + " is longer than " + LONGEST_SECONDS
                    + " seconds, the widest magnitude a duration carries -- a span this long is a calendar span (a "
                    + "period) or a quantity in a unit a schema names (§5.5)", "a magnitude of at most "
                    + LONGEST_SECONDS + " seconds");
            default -> new AtomParseException(Quote.of(text) + " is not a valid duration -- expected the RFC 3339 "
                    + "Appendix A form without Y or month-M components (a month is a period, a minute is PT1M), the "
                    + "week form standing alone (§5.5)", "a duration");
        };
    }

    /**
     * A period not of the form is worded by its shape, or as having no component. One whose months are outside a
     * signed 32-bit number is a validation error, as a duration past its magnitude is: the range is fixed, so §5.4's
     * reason for rejecting a duration outside its range "whether or not its own representation could hold it" holds
     * of it (SPEC-FEEDBACK.md #11).
     */
    static AtomTypeException period(String text, SpanSyntaxException.Reason reason) {
        return switch (reason) {
            case EMPTY -> new AtomParseException(Quote.of(text) + " is not a valid period -- at least one of the Y and M "
                    + "components is required (§5.5)", "a period");
            case MONTHS_RANGE -> new AtomValidationException(Quote.of(text) + " is a period of a number of months "
                    + "outside -2147483648 to 2147483647, the range a period carries -- a span this long is a quantity "
                    + "in a unit a schema names (§5.4)", ">= -P2147483648M and <= P2147483647M");
            default -> new AtomParseException(Quote.of(text) + " is not a valid period -- expected P with a Y "
                    + "component, an M component, or both in that order, and no D, W, T part or fraction (§5.5)",
                    "a period");
        };
    }

    private static AtomParseException fractionLength(String text, int index, String atom) {
        return new AtomParseException(Quote.of(text) + " states " + digitsFrom(text, index - NANOSECOND_DIGITS)
                + " fractional-second digits, where a " + atom + " carries at most " + NANOSECOND_DIGITS
                + " -- one nanosecond is the finest resolution the value space admits (§5.5)", "at most "
                + NANOSECOND_DIGITS + " fractional-second digits");
    }

    /**
     * {@code fraction_digits} refusing a value: one that is not a whole number of 10<sup>-N</sup> seconds, however
     * many digits spell it.
     */
    static AtomValidationException fraction(String text, Optional<Long> fractionDigits, String atom) {
        long allowed = fractionDigits.orElseThrow();
        return new AtomValidationException(Quote.of(text) + " is not a whole number of 10^-" + allowed
                + " seconds, which is the resolution this " + atom + " admits",
                "a whole number of 10^-" + allowed + " seconds");
    }

    /**
     * A date, a time or a datetime refused by a bound, named as the library's constraint names it: {@code MIN},
     * {@code EXCLUSIVE_MIN}, {@code MAX} or {@code EXCLUSIVE_MAX}. The exclusive ends are worded as every numeric
     * family words them.
     */
    static <T> AtomValidationException bound(String text, String constraint, Optional<T> min, Optional<T> exclusiveMin,
            Optional<T> max, Optional<T> exclusiveMax) {
        T limit = limit(constraint, min, exclusiveMin, max, exclusiveMax);
        return new AtomValidationException(Quote.of(text) + " " + switch (constraint) {
            case "MIN" -> "is before the minimum " + limit;
            case "EXCLUSIVE_MIN" -> "must be strictly greater than " + limit;
            case "MAX" -> "is after the maximum " + limit;
            default -> "must be strictly less than " + limit;
        }, relation(constraint) + limit);
    }

    /** A duration or a period refused by a bound, worded by the relation it fails. */
    static <T> AtomValidationException spanBound(String text, String constraint, Optional<T> min,
            Optional<T> exclusiveMin, Optional<T> max, Optional<T> exclusiveMax) {
        String expected = relation(constraint) + limit(constraint, min, exclusiveMin, max, exclusiveMax);
        return new AtomValidationException(Quote.of(text) + " is not " + expected, expected);
    }

    /** A duration or a period off the step {@code multiple_of} sets. */
    static AtomValidationException multiple(String text, Object step) {
        return new AtomValidationException(Quote.of(text) + " is not a multiple of " + step, "a multiple of " + step);
    }

    private static <T> T limit(String constraint, Optional<T> min, Optional<T> exclusiveMin, Optional<T> max,
            Optional<T> exclusiveMax) {
        return switch (constraint) {
            case "MIN" -> min.orElseThrow();
            case "EXCLUSIVE_MIN" -> exclusiveMin.orElseThrow();
            case "MAX" -> max.orElseThrow();
            default -> exclusiveMax.orElseThrow();
        };
    }

    private static String relation(String constraint) {
        return switch (constraint) {
            case "MIN" -> ">= ";
            case "EXCLUSIVE_MIN" -> "> ";
            case "MAX" -> "<= ";
            default -> "< ";
        };
    }

    static WriteException unwritable(DateTimeTextException refused, String atom) {
        return new WriteException("'" + refused.value() + "' cannot be written as a " + atom + " (§5.4): RFC 3339 "
                + switch (refused.reason()) {
                    case YEAR -> "writes a year as four digits, 0000 to 9999";
                    case OFFSET_SECONDS -> "writes an offset in hours and minutes, and this one has seconds";
                }, refused);
    }

    static WriteException unwritable(SpanTextException refused, String atom) {
        return new WriteException("'" + refused.value() + "' cannot be written as a " + atom + " (§5.4): "
                + switch (refused.reason()) {
                    case MAGNITUDE -> "its magnitude is past " + LONGEST_SECONDS + " seconds, the widest a duration "
                            + "has";
                    case DAYS -> "a period is a number of months, and this one has days";
                    case MONTHS_RANGE -> "its months are outside -2147483648 to 2147483647, the months a period is "
                            + "read to";
                }, refused);
    }

    /**
     * {@code tson-schema} refuses an incoherent body before a parser is built ({@code AtomCoherence},
     * {@code FractionDigits}), so a builder's refusal here is an invariant broken.
     */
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
