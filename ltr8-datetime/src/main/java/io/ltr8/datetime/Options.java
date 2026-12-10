package io.ltr8.datetime;

import java.time.Duration;
import java.time.Period;
import java.util.Comparator;

/** What every builder of this package refuses, stated once over each format's order. */
final class Options {

    private Options() {
    }

    /**
     * Refuses both forms of one side, and a range the bounds leave empty: a lower bound after the upper, or the two
     * at one value that an exclusive bound excludes. Two bounds at one value, both inclusive, admit that value.
     */
    static <T> void checkBounds(T min, T exclusiveMin, T max, T exclusiveMax, Comparator<? super T> order) {
        if (min != null && exclusiveMin != null) {
            throw new IllegalArgumentException("min " + min + " and exclusiveMin " + exclusiveMin
                    + " are both set, and a lower bound is one or the other");
        }
        if (max != null && exclusiveMax != null) {
            throw new IllegalArgumentException("max " + max + " and exclusiveMax " + exclusiveMax
                    + " are both set, and an upper bound is one or the other");
        }
        T lower = min != null ? min : exclusiveMin;
        T upper = max != null ? max : exclusiveMax;
        if (lower == null || upper == null) {
            return;
        }
        String bounds = (min != null ? "min " : "exclusiveMin ") + lower + (max != null ? " and max " : " and "
                + "exclusiveMax ") + upper;
        int sign = order.compare(lower, upper);
        if (sign > 0) {
            throw new IllegalArgumentException(bounds + " leave nothing between them: the lower is after the upper");
        }
        if (sign == 0 && (exclusiveMin != null || exclusiveMax != null)) {
            throw new IllegalArgumentException(bounds + " leave nothing between them: they are one value, which an "
                    + "exclusive bound excludes");
        }
    }

    /** The message of a constraint exception, by the name its {@code Constraint} has in each of the five. */
    static String refusal(String constraint, Object value, Object limit) {
        return value + switch (constraint) {
            case "FRACTION_DIGITS" -> " is not a whole number of 10^-" + limit + " seconds, as fractionDigits " + limit
                    + " requires";
            case "MIN" -> " is before min " + limit;
            case "EXCLUSIVE_MIN" -> " is not after exclusiveMin " + limit;
            case "MAX" -> " is after max " + limit;
            case "EXCLUSIVE_MAX" -> " is not before exclusiveMax " + limit;
            default -> " is not a multiple of multipleOf " + limit;
        };
    }

    /** Refuses a duration, unless null, whose magnitude is past what {@link Durations} reads. */
    static void checkMagnitude(String name, Duration duration) {
        if (duration != null && (duration.compareTo(Durations.LONGEST) > 0
                || duration.compareTo(Durations.LONGEST_NEGATED) < 0)) {
            throw new IllegalArgumentException(name + " " + duration + " has a magnitude past 2^63 - 1 nanoseconds, "
                    + "which no duration read has");
        }
    }

    /** Refuses a period, unless null, with days, which have no number of months to compare. */
    static void checkNoDays(String name, Period period) {
        if (period != null && period.getDays() != 0) {
            throw new IllegalArgumentException(name + " " + period + " has days, where a period is a number of "
                    + "months");
        }
    }

    /** The step a value's nano-of-second must be a multiple of, 1 admitting every value. */
    static int fractionStep(int fractionDigits) {
        if (fractionDigits < 0 || fractionDigits > 9) {
            throw new IllegalArgumentException("fractionDigits is " + fractionDigits
                    + ", outside 0 to 9, the fractional-second digits of a nanosecond");
        }
        int step = 1;
        for (int i = fractionDigits; i < 9; i++) {
            step *= 10;
        }
        return step;
    }
}
