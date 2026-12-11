package io.ltr8.datetime;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.time.Period;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The read paths of the duration and the period this library replaced, kept as the oracle its verdicts are tested
 * against: a regular expression for the form, a check that a component is present, a count of the fraction's digits,
 * the components summed in {@link BigDecimal} and {@link BigInteger}, and the ceiling, then the facets judged in the
 * engine. Test-only, and never to be fixed: where it is wrong, the library reproduces it under a reason of its own,
 * save a {@code T} with nothing after it, which the library refuses.
 */
final class LegacySpanReads {

    /** How the old read refused a text, in the order it judged them. */
    enum Refusal {
        SHAPE, NO_COMPONENT, PRECISION, CEILING, INT_RANGE
    }

    static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        final Refusal refusal;

        Refused(Refusal refusal) {
            super(refusal.name(), null, false, false);
            this.refusal = refusal;
        }
    }

    /** Which facet refused a value, in the order the old read judged them. */
    enum Broken {
        FRACTION_DIGITS, MIN, EXCLUSIVE_MIN, MAX, EXCLUSIVE_MAX, MULTIPLE_OF
    }

    private static final Pattern DURATION = Pattern.compile(
            "(?<sign>-)?P(?:(?<weeks>\\d+)W"
            + "|(?:(?<days>\\d+)D)?(?:T(?:(?<hours>\\d+)H)?(?:(?<minutes>\\d+)M)?"
            + "(?:(?<seconds>\\d+(?:\\.(?<fraction>\\d+))?)S)?)?)");
    private static final Pattern PERIOD = Pattern.compile("(?<sign>-)?P(?:(?<years>\\d+)Y)?(?:(?<months>\\d+)M)?");

    private static final int MAX_FRACTION_DIGITS = 9;
    private static final BigDecimal MAX_SECONDS =
            new BigDecimal(BigInteger.valueOf(Long.MAX_VALUE)).movePointLeft(MAX_FRACTION_DIGITS);
    private static final BigInteger NANOS_PER_SECOND = BigInteger.valueOf(1_000_000_000L);

    private LegacySpanReads() {
    }

    static Duration duration(String text) {
        Matcher m = DURATION.matcher(text);
        if (!m.matches()) {
            throw new Refused(Refusal.SHAPE);
        }
        if (m.group("weeks") == null && m.group("days") == null && m.group("hours") == null
                && m.group("minutes") == null && m.group("seconds") == null) {
            throw new Refused(Refusal.NO_COMPONENT);
        }
        String fraction = m.group("fraction");
        if (fraction != null && fraction.length() > MAX_FRACTION_DIGITS) {
            throw new Refused(Refusal.PRECISION);
        }
        BigDecimal seconds = BigDecimal.ZERO
                .add(scaled(m.group("weeks"), BigDecimal.valueOf(604_800)))
                .add(scaled(m.group("days"), BigDecimal.valueOf(86_400)))
                .add(scaled(m.group("hours"), BigDecimal.valueOf(3_600)))
                .add(scaled(m.group("minutes"), BigDecimal.valueOf(60)))
                .add(m.group("seconds") == null ? BigDecimal.ZERO : new BigDecimal(m.group("seconds")));
        if (m.group("sign") != null) {
            seconds = seconds.negate();
        }
        if (seconds.abs().compareTo(MAX_SECONDS) > 0) {
            throw new Refused(Refusal.CEILING);
        }
        BigInteger nanos = seconds.movePointRight(MAX_FRACTION_DIGITS).toBigIntegerExact();
        return Duration.ofSeconds(nanos.divide(NANOS_PER_SECOND).longValueExact(),
                nanos.remainder(NANOS_PER_SECOND).longValueExact());
    }

    private static BigDecimal scaled(String digits, BigDecimal secondsPerUnit) {
        return digits == null ? BigDecimal.ZERO : new BigDecimal(digits).multiply(secondsPerUnit);
    }

    static Period period(String text) {
        Matcher m = PERIOD.matcher(text);
        if (!m.matches()) {
            throw new Refused(Refusal.SHAPE);
        }
        if (m.group("years") == null && m.group("months") == null) {
            throw new Refused(Refusal.NO_COMPONENT);
        }
        BigInteger months = BigInteger.valueOf(12)
                .multiply(m.group("years") == null ? BigInteger.ZERO : new BigInteger(m.group("years")))
                .add(m.group("months") == null ? BigInteger.ZERO : new BigInteger(m.group("months")));
        if (m.group("sign") != null) {
            months = months.negate();
        }
        try {
            return Period.ofMonths(months.intValueExact()).normalized();
        } catch (ArithmeticException e) {
            throw new Refused(Refusal.INT_RANGE);
        }
    }

    /** The old {@code fraction_digits}, bounds and {@code multiple_of} of a duration, on its seconds. */
    static Optional<Broken> judge(Duration value, Optional<Long> fractionDigits, Optional<Duration> min,
            Optional<Duration> exclusiveMin, Optional<Duration> max, Optional<Duration> exclusiveMax,
            Optional<Duration> multipleOf) {
        BigDecimal seconds = new BigDecimal(BigInteger.valueOf(value.getSeconds())).add(
                BigDecimal.valueOf(value.getNano(), 9));
        if (fractionDigits.isPresent() && Math.max(seconds.stripTrailingZeros().scale(), 0) > fractionDigits.get()) {
            return Optional.of(Broken.FRACTION_DIGITS);
        }
        Optional<Broken> bound = bounds(value.compareTo(min.orElse(value)), value.compareTo(exclusiveMin.orElse(
                value)), value.compareTo(max.orElse(value)), value.compareTo(exclusiveMax.orElse(value)), min.isPresent(),
                exclusiveMin.isPresent(), max.isPresent(), exclusiveMax.isPresent());
        if (bound.isPresent()) {
            return bound;
        }
        return multipleOf.filter(step -> !(!step.abs().isZero()
                && value.abs().toNanos() % step.abs().toNanos() == 0)).map(step -> Broken.MULTIPLE_OF);
    }

    /** The old bounds and {@code multiple_of} of a period, on its months. */
    static Optional<Broken> judge(Period value, Optional<Period> min, Optional<Period> exclusiveMin,
            Optional<Period> max, Optional<Period> exclusiveMax, Optional<Period> multipleOf) {
        BigInteger months = months(value);
        Optional<Broken> bound = bounds(compare(months, min), compare(months, exclusiveMin), compare(months, max),
                compare(months, exclusiveMax), min.isPresent(), exclusiveMin.isPresent(), max.isPresent(),
                exclusiveMax.isPresent());
        if (bound.isPresent()) {
            return bound;
        }
        return multipleOf.filter(step -> {
            BigInteger magnitude = months(step).abs();
            return !(magnitude.signum() != 0 && months.abs().mod(magnitude).signum() == 0);
        }).map(step -> Broken.MULTIPLE_OF);
    }

    private static BigInteger months(Period period) {
        return BigInteger.valueOf(period.toTotalMonths());
    }

    private static int compare(BigInteger months, Optional<Period> bound) {
        return bound.map(period -> months.compareTo(months(period))).orElse(0);
    }

    private static Optional<Broken> bounds(int toMin, int toExclusiveMin, int toMax, int toExclusiveMax,
            boolean hasMin, boolean hasExclusiveMin, boolean hasMax, boolean hasExclusiveMax) {
        if (hasMin && toMin < 0) {
            return Optional.of(Broken.MIN);
        }
        if (hasExclusiveMin && toExclusiveMin <= 0) {
            return Optional.of(Broken.EXCLUSIVE_MIN);
        }
        if (hasMax && toMax > 0) {
            return Optional.of(Broken.MAX);
        }
        if (hasExclusiveMax && toExclusiveMax >= 0) {
            return Optional.of(Broken.EXCLUSIVE_MAX);
        }
        return Optional.empty();
    }
}
