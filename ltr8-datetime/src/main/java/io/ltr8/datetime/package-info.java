/**
 * The dates and times of RFC 3339 §5.6 -- {@code full-date}, {@code full-time} and {@code date-time} -- read to the
 * host's values, {@link java.time.LocalDate}, {@link java.time.OffsetTime} and {@link java.time.OffsetDateTime}.
 * {@link io.ltr8.datetime.Dates}, {@link io.ltr8.datetime.Times} and {@link io.ltr8.datetime.DateTimes} read the
 * text; {@link io.ltr8.datetime.DateParser}, {@link io.ltr8.datetime.TimeParser} and
 * {@link io.ltr8.datetime.DateTimeParser} also judge the value against bounds and a grid of fractional seconds.
 *
 * <h2>Conformance to RFC 3339</h2>
 *
 * <p><b>The text is the RFC's form and nothing else</b>, read by this package's own scanner rather than by
 * {@code java.time}'s parsers, which take ISO 8601's wider forms, a signed or five-digit year among them, and refuse
 * with words no other implementation can give. A field out of its range, month 13 or the 30th of February, is
 * refused by the scanner, with a reason code and an index ({@link io.ltr8.datetime.DateTimeSyntaxException}).
 *
 * <p><b>What the host cannot hold is refused, never approximated</b>: a leap second and a fraction finer than a
 * nanosecond, each with a reason of its own ({@link io.ltr8.datetime.Times} says why). An offset beyond
 * {@code -18:00} to {@code +18:00}, which RFC 3339 admits and {@link java.time.ZoneOffset} does not hold, loses
 * only its spelling: the value is returned at UTC, the same instant. {@code -00:00} reads as {@code +00:00}, and a space in
 * place of {@code T} is refused.
 */
package io.ltr8.datetime;
