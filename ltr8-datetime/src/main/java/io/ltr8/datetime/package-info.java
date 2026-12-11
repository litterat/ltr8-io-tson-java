/**
 * The dates and times of RFC 3339 §5.6 -- {@code full-date}, {@code full-time} and {@code date-time} -- and the two
 * spans cut from its Appendix A {@code duration}, read to the host's values: {@link java.time.LocalDate},
 * {@link java.time.OffsetTime}, {@link java.time.OffsetDateTime}, {@link java.time.Duration} and
 * {@link java.time.Period}. {@link io.ltr8.datetime.Dates}, {@link io.ltr8.datetime.Times},
 * {@link io.ltr8.datetime.DateTimes}, {@link io.ltr8.datetime.Durations} and {@link io.ltr8.datetime.Periods} read
 * the text and write it; {@link io.ltr8.datetime.DateParser}, {@link io.ltr8.datetime.TimeParser},
 * {@link io.ltr8.datetime.DateTimeParser}, {@link io.ltr8.datetime.DurationParser} and
 * {@link io.ltr8.datetime.PeriodParser} also judge the value against bounds, a grid of fractional seconds and a step.
 *
 * <h2>Conformance to RFC 3339</h2>
 *
 * <p><b>The text is the RFC's form and nothing else</b>, read by this package's own scanner rather than by
 * {@code java.time}'s parsers, which take ISO 8601's wider forms, a signed or five-digit year among them, and refuse
 * with words no other implementation can give. A field out of its range, month 13 or the 30th of February, is
 * refused by the scanner, with a reason code and an index ({@link io.ltr8.datetime.DateTimeSyntaxException}).
 *
 * <p><b>What lies outside this library's range is refused, never approximated</b>: a leap second and a fraction finer
 * than a nanosecond, each with a reason of its own ({@link io.ltr8.datetime.Times} says why). An offset beyond
 * {@code -18:00} to {@code +18:00}, which RFC 3339 admits and {@link java.time.ZoneOffset} does not hold, loses
 * only its spelling: the value is returned at UTC, the same instant. {@code -00:00} reads as {@code +00:00}, a caller's
 * {@link io.ltr8.datetime.TimeValue} being told it was written, and a space in place of {@code T} is refused.
 *
 * <p><b>The two spans are the two cuts XML Schema 1.1 makes of ISO 8601's duration</b>: a duration is a number of
 * seconds, {@code dayTimeDuration}'s cut, and a period a number of months, {@code yearMonthDuration}'s, because a
 * month has no fixed number of seconds. {@link io.ltr8.datetime.Durations} and {@link io.ltr8.datetime.Periods}
 * state each form against RFC 3339 and XML Schema, and refuse with {@link io.ltr8.datetime.SpanSyntaxException}.
 */
package io.ltr8.datetime;
