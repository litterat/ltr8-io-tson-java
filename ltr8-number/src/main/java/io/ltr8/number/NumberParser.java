package io.ltr8.number;

import io.ltr8.number.NumberConstraintException.Constraint;
import io.ltr8.number.NumberSyntaxException.Reason;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads a {@code number} of its grammar straight to a {@code long}, a {@code double}, a {@link BigInteger} or a
 * {@link BigDecimal}, building no {@link NumberForm}: from {@link #builder(NumberGrammar)}. Immutable, and safe to
 * share between threads.
 *
 * <p>Each read scans the text as {@link NumberGrammar#parse} does and then converts it, by the JDK's own conversion
 * where one reads the text exactly. A radix prefix and separators read to the value they spell. A read refuses, with a
 * {@link NumberSyntaxException.Reason}, what its target does not hold rather than lose it: a value outside a
 * {@code long}, a value that rounds to an infinity as a {@code double}, a special value where the target has none, and
 * a decimal read as an integer unless {@link Builder#allowIntegralDecimals} admits it and its value is integral.
 * Ordinary rounding to the nearest {@code double}, to zero included, is accepted.
 *
 * <p>A value the read holds is then judged against its lower bound, {@code min} or {@code exclusiveMin}, its upper,
 * {@code max} or {@code exclusiveMax}, and then {@code multipleOf}, and refused with the first
 * {@link NumberConstraintException.Constraint} it breaks. Each judges the exact value the text writes, whatever the
 * read's target, so the four reads of a text agree on every verdict: a {@code double} read admits {@code 0.1} under
 * {@code max} {@code 0.1}, and {@code 0.3} as a multiple of {@code 0.1}, though neither {@code double} is exactly
 * that. {@code .nan} breaks every bound, {@code .inf} every upper bound and {@code -.inf} every lower, and none is a
 * multiple.
 *
 * <p>The ranged read takes the caller's {@link NumberRefusal}, which answers a refusal in place of the library's
 * exception; {@link NumberRefusal#throwing()} is the one the whole-text reads use. Text is read in place, by index, and
 * copied only where the JDK's conversion takes a {@code String} or an array. It must not change during a call, and
 * nothing retains it after the call returns.
 */
public final class NumberParser {

    /** {@link #negatedMagnitude}'s answers that are not a magnitude, each positive where every magnitude is not. */
    private static final long OVERFLOW = 1;
    private static final long STOPPED = 2;

    private final NumberGrammar grammar;
    private final boolean integralDecimals;
    /** Each null where unset. */
    private final BigDecimal min;
    private final BigDecimal exclusiveMin;
    private final BigDecimal max;
    private final BigDecimal exclusiveMax;
    private final BigDecimal multipleOf;
    /** Null where no constraint is set, so that such a parser judges nothing. */
    private final NumberConstraints constraints;

    private NumberParser(Builder builder, NumberConstraints constraints) {
        this.grammar = builder.grammar;
        this.integralDecimals = builder.integralDecimals;
        this.min = builder.min;
        this.exclusiveMin = builder.exclusiveMin;
        this.max = builder.max;
        this.exclusiveMax = builder.exclusiveMax;
        this.multipleOf = builder.multipleOf;
        this.constraints = constraints;
    }

    /** A builder reading {@code grammar}'s {@code number}, with every option off. */
    public static Builder builder(NumberGrammar grammar) {
        return new Builder(Objects.requireNonNull(grammar, "grammar"));
    }

    public NumberGrammar grammar() {
        return grammar;
    }

    public boolean allowIntegralDecimals() {
        return integralDecimals;
    }

    public Optional<BigDecimal> min() {
        return Optional.ofNullable(min);
    }

    public Optional<BigDecimal> exclusiveMin() {
        return Optional.ofNullable(exclusiveMin);
    }

    public Optional<BigDecimal> max() {
        return Optional.ofNullable(max);
    }

    public Optional<BigDecimal> exclusiveMax() {
        return Optional.ofNullable(exclusiveMax);
    }

    public Optional<BigDecimal> multipleOf() {
        return Optional.ofNullable(multipleOf);
    }

    /**
     * The {@code long} {@code text} names.
     *
     * @throws NumberSyntaxException if it is no number of the grammar, or names no {@code long}
     * @throws NumberConstraintException if an option refuses its value
     */
    public long parseLong(CharSequence text) {
        return parseLong(text, 0, length(text), NumberRefusal.throwing());
    }

    /**
     * The {@code long} {@code [begin, end)} of {@code text} names, and otherwise what {@code refusal} answers.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public long parseLong(CharSequence text, int begin, int end, NumberRefusal<Long> refusal) {
        int refused = scan(text, begin, end, refusal);
        if (refused != NumberScanner.MATCH) {
            return refusal.syntax(text, begin, end, syntax(refused, end), refused);
        }
        boolean negative = text.charAt(begin) == '-';
        int s = digitsBegin(text, begin);
        if (isSpecial(text, s)) {
            return refusal.syntax(text, begin, end, Reason.SPECIAL_VALUE, begin);
        }
        int radix = radix(text, s, end);
        if (radix != 10) {
            s += 2;
        }
        long m = negatedMagnitude(text, s, end, radix);
        long value;
        if (m == STOPPED || m == OVERFLOW && radix == 10 && marker(text, s, end) < end) {
            Object integral = integral(text, s, end, negative, 19, false);
            if (!(integral instanceof BigInteger integer && integer.bitLength() < Long.SIZE)) {
                Reason reason = integral instanceof Reason r ? r : Reason.RANGE;
                return refusal.syntax(text, begin, end, reason, reason == Reason.DECIMAL ? marker(text, s, end)
                        : begin);
            }
            value = integer.longValue();
        } else if (m == OVERFLOW || !negative && m == Long.MIN_VALUE) {
            return refusal.syntax(text, begin, end, Reason.RANGE, begin);
        } else {
            value = negative ? m : -m;
        }
        Constraint broken = constraints == null ? null : constraints.judge(value);
        return broken == null ? value : refusal.constraint(text, begin, end, broken);
    }

    /**
     * The {@code double} nearest the value {@code text} names.
     *
     * @throws NumberSyntaxException if it is no number of the grammar, or rounds to an infinity
     * @throws NumberConstraintException if an option refuses its value
     */
    public double parseDouble(CharSequence text) {
        return parseDouble(text, 0, length(text), NumberRefusal.throwing());
    }

    /**
     * The {@code double} nearest the value {@code [begin, end)} of {@code text} names, and otherwise what
     * {@code refusal} answers. A special value reads as what it says, and a minus sign is kept on a zero.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public double parseDouble(CharSequence text, int begin, int end, NumberRefusal<Double> refusal) {
        int refused = scan(text, begin, end, refusal);
        if (refused != NumberScanner.MATCH) {
            return refusal.syntax(text, begin, end, syntax(refused, end), refused);
        }
        boolean negative = text.charAt(begin) == '-';
        int s = digitsBegin(text, begin);
        int radix = 10;
        double value;
        if (isSpecial(text, s)) {
            value = text.charAt(s + 1) == 'n' ? Double.NaN
                    : negative ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        } else {
            radix = radix(text, s, end);
            if (radix != 10) {
                long m = negatedMagnitude(text, s + 2, end, radix);
                double magnitude = m == OVERFLOW ? new BigInteger(string(text, s + 2, end), radix).doubleValue()
                        : m == 0 ? 0.0 : -(double) m;
                value = negative ? -magnitude : magnitude;
            } else {
                value = Double.parseDouble(string(text, begin, end));
            }
            if (Double.isInfinite(value)) {
                return refusal.syntax(text, begin, end, Reason.RANGE, begin);
            }
        }
        if (constraints == null) {
            return value;
        }
        Constraint broken;
        if (constraints.settlesExactly(value)) {
            broken = radix != 10 ? constraints.judge(signed(text, s + 2, end, radix, negative), 0)
                    : constraints.judge(unscaled(text, s, end, negative), scale(text, s, end));
        } else {
            broken = constraints.judge(value);
        }
        return broken == null ? value : refusal.constraint(text, begin, end, broken);
    }

    /**
     * The {@link BigInteger} {@code text} names.
     *
     * @throws NumberSyntaxException if it is no number of the grammar, or names no integer
     * @throws NumberConstraintException if an option refuses its value
     */
    public BigInteger parseBigInteger(CharSequence text) {
        return parseBigInteger(text, 0, length(text), NumberRefusal.throwing());
    }

    /**
     * The {@link BigInteger} {@code [begin, end)} of {@code text} names, and otherwise what {@code refusal} answers.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public BigInteger parseBigInteger(CharSequence text, int begin, int end, NumberRefusal<BigInteger> refusal) {
        int refused = scan(text, begin, end, refusal);
        if (refused != NumberScanner.MATCH) {
            return refusal.syntax(text, begin, end, syntax(refused, end), refused);
        }
        boolean negative = text.charAt(begin) == '-';
        int s = digitsBegin(text, begin);
        if (isSpecial(text, s)) {
            return refusal.syntax(text, begin, end, Reason.SPECIAL_VALUE, begin);
        }
        int radix = radix(text, s, end);
        if (radix != 10) {
            s += 2;
        }
        // Past 19 characters a decimal integer is read by BigInteger whether or not it would have fit a long.
        long m = radix == 10 && end - s > 19 ? OVERFLOW : negatedMagnitude(text, s, end, radix);
        if (m == STOPPED || m == OVERFLOW && radix == 10 && marker(text, s, end) < end) {
            Object value = integral(text, s, end, negative, Long.MAX_VALUE, true);
            if (value instanceof BigInteger integer) {
                return integer;
            }
            if (value instanceof Constraint broken) {
                return refusal.constraint(text, begin, end, broken);
            }
            return refusal.syntax(text, begin, end, (Reason) value, value == Reason.DECIMAL ? marker(text, s, end)
                    : begin);
        }
        if (m == OVERFLOW || !negative && m == Long.MIN_VALUE) {
            BigInteger value = radix == 10 ? new BigInteger(string(text, begin, end))
                    : signed(text, s, end, radix, negative);
            Constraint broken = constraints == null ? null : constraints.judge(new BigDecimal(value));
            return broken == null ? value : refusal.constraint(text, begin, end, broken);
        }
        long value = negative ? m : -m;
        Constraint broken = constraints == null ? null : constraints.judge(value);
        return broken == null ? BigInteger.valueOf(value) : refusal.constraint(text, begin, end, broken);
    }

    /**
     * The {@link BigDecimal} {@code text} names, its scale as written.
     *
     * @throws NumberSyntaxException if it is no number of the grammar, or a special value, or its scale is beyond an
     *         {@code int}
     * @throws NumberConstraintException if an option refuses its value
     */
    public BigDecimal parseBigDecimal(CharSequence text) {
        return parseBigDecimal(text, 0, length(text), NumberRefusal.throwing());
    }

    /**
     * The {@link BigDecimal} {@code [begin, end)} of {@code text} names, its scale as written, and otherwise what
     * {@code refusal} answers. An integer's scale is 0, whatever its radix.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public BigDecimal parseBigDecimal(CharSequence text, int begin, int end, NumberRefusal<BigDecimal> refusal) {
        int refused = scan(text, begin, end, refusal);
        if (refused != NumberScanner.MATCH) {
            return refusal.syntax(text, begin, end, syntax(refused, end), refused);
        }
        boolean negative = text.charAt(begin) == '-';
        int s = digitsBegin(text, begin);
        if (isSpecial(text, s)) {
            return refusal.syntax(text, begin, end, Reason.SPECIAL_VALUE, begin);
        }
        int radix = radix(text, s, end);
        if (radix != 10) {
            s += 2;
        }
        long m = negatedMagnitude(text, s, end, radix);
        if (m <= 0 && (negative || m != Long.MIN_VALUE)) {
            long integer = negative ? m : -m;
            Constraint broken = constraints == null ? null : constraints.judge(integer);
            return broken == null ? BigDecimal.valueOf(integer) : refusal.constraint(text, begin, end, broken);
        }
        BigDecimal value;
        if (radix != 10) {
            value = new BigDecimal(signed(text, s, end, radix, negative));
        } else {
            try {
                if (text instanceof String whole && begin == 0 && end == whole.length()
                        && !separated(text, begin, end)) {
                    value = new BigDecimal(whole);
                } else {
                    char[] chars = new char[end - begin];
                    value = new BigDecimal(chars, 0, copy(text, begin, end, chars));
                }
            } catch (NumberFormatException e) {
                return refusal.syntax(text, begin, end, Reason.RANGE, begin);
            }
        }
        Constraint broken = constraints == null ? null : constraints.judge(value);
        return broken == null ? value : refusal.constraint(text, begin, end, broken);
    }

    private static int length(CharSequence text) {
        return Objects.requireNonNull(text, "text").length();
    }

    /** The index the grammar's {@code number} refuses {@code [begin, end)} at, or {@link NumberScanner#MATCH}. */
    private int scan(CharSequence text, int begin, int end, NumberRefusal<?> refusal) {
        Objects.checkFromToIndex(begin, end, length(text));
        Objects.requireNonNull(refusal, "refusal");
        return NumberScanner.refusal(NumberScanner.number(text, begin, end, grammar), end);
    }

    private static Reason syntax(int index, int end) {
        return index == end ? Reason.END : Reason.CHARACTER;
    }

    private static int digitsBegin(CharSequence text, int begin) {
        char c = text.charAt(begin);
        return c == '-' || c == '+' ? begin + 1 : begin;
    }

    /** A point that opens a number and no digit after it is a special value's: the text is one of the grammar's. */
    private static boolean isSpecial(CharSequence text, int s) {
        return text.charAt(s) == '.' && !NumberScanner.isDigit(text.charAt(s + 1), 10);
    }

    private int radix(CharSequence text, int s, int end) {
        int radix = grammar.radixPrefixes ? NumberScanner.radixPrefix(text, s, end) : 0;
        return radix == 0 ? 10 : radix;
    }

    /**
     * The magnitude of the digits of {@code [from, end)} in {@code radix}, separators skipped, negated, so that
     * {@code Long.MIN_VALUE}'s is held; {@link #OVERFLOW} where it is past 2<sup>63</sup>, and {@link #STOPPED} at a
     * decimal's point or exponent. {@link Long#parseLong(CharSequence, int, int, int)} is not used: it throws to
     * refuse, which a refusal that does not throw must not pay for, and reads no separator.
     */
    private static long negatedMagnitude(CharSequence text, int from, int end, int radix) {
        long limit = Long.MIN_VALUE / radix;
        long result = 0;
        for (int i = from; i < end; i++) {
            char c = text.charAt(i);
            if (c == '_') {
                continue;
            }
            int digit = digit(c);
            if (digit >= radix) {
                return STOPPED;
            }
            if (result < limit) {
                return OVERFLOW;
            }
            result *= radix;
            if (result < Long.MIN_VALUE + digit) {
                return OVERFLOW;
            }
            result -= digit;
        }
        return result;
    }

    /**
     * The value of an ASCII digit of radix 16 or less, and {@link Character#MAX_RADIX} for any other character: a
     * scanned text has no other digit, and {@link Character#digit} would look each one up as a code point.
     */
    private static int digit(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        if (c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        }
        return Character.MAX_RADIX;
    }

    /** A decimal's point, or its exponent's {@code e} where it has no point: {@code end} for an integer. */
    private static int marker(CharSequence text, int s, int end) {
        for (int i = s; i < end; i++) {
            char c = text.charAt(i);
            if (c == '.' || c == 'e' || c == 'E') {
                return i;
            }
        }
        return end;
    }

    /** The digits of {@code [from, end)} in {@code radix}, negated where {@code negative}. */
    private BigInteger signed(CharSequence text, int from, int end, int radix, boolean negative) {
        BigInteger value = new BigInteger(string(text, from, end), radix);
        return negative ? value.negate() : value;
    }

    /** {@code [from, end)} into {@code into} without separators; how many characters it holds. */
    private static int copy(CharSequence text, int from, int end, char[] into) {
        int n = 0;
        for (int i = from; i < end; i++) {
            char c = text.charAt(i);
            if (c != '_') {
                into[n++] = c;
            }
        }
        return n;
    }

    private boolean separated(CharSequence text, int begin, int end) {
        return separated(text, begin, end, grammar.separators);
    }

    private static boolean separated(CharSequence text, int begin, int end, boolean separators) {
        return separators && (text instanceof String s ? s.indexOf('_', begin, end) >= 0
                : indexOf(text, begin, end, '_') < end);
    }

    /**
     * {@code [begin, end)} without separators, as the {@code String} {@link Double#parseDouble} and
     * {@link BigInteger#BigInteger(String)} take, copied only where it must be.
     */
    private String string(CharSequence text, int begin, int end) {
        return string(text, begin, end, grammar.separators);
    }

    /** As {@link #string(CharSequence, int, int)}, under a grammar whose separators switch is {@code separators}. */
    static String string(CharSequence text, int begin, int end, boolean separators) {
        if (!separated(text, begin, end, separators)) {
            if (text instanceof String s) {
                return begin == 0 && end == s.length() ? s : s.substring(begin, end);
            }
            return text.subSequence(begin, end).toString();
        }
        char[] chars = new char[end - begin];
        return new String(chars, 0, copy(text, begin, end, chars));
    }

    private static int indexOf(CharSequence text, int from, int end, char c) {
        for (int i = from; i < end; i++) {
            if (text.charAt(i) == c) {
                return i;
            }
        }
        return end;
    }

    /**
     * The integer the decimal {@code [s, end)} names, signed, or the {@link Reason} it is refused for: {@link
     * Reason#DECIMAL} where integral decimals are not allowed or its value has a fraction, {@link Reason#RANGE} where
     * it has more than {@code maxDigits} digits or no {@link BigInteger} holds it. Judged on the digits with the point
     * moved by the exponent, so that a zero, or a fraction, is told apart whatever its exponent; its cost grows with an
     * exponent that adds zeros. Where {@code judged}, the {@link Constraint} it breaks, judged before that cost is
     * paid, so that a bound refuses a hostile exponent rather than multiply it out.
     */
    private Object integral(CharSequence text, int s, int end, boolean negative, long maxDigits, boolean judged) {
        if (!integralDecimals) {
            return Reason.DECIMAL;
        }
        char[] digits = new char[end - s];
        int count = 0;
        int integerDigits = -1;
        int i = s;
        for (; i < end; i++) {
            char c = text.charAt(i);
            if (c == '.') {
                integerDigits = count;
            } else if (c == 'e' || c == 'E') {
                break;
            } else if (c != '_') {
                digits[count++] = c;
            }
        }
        long point = (integerDigits < 0 ? count : integerDigits) + exponent(text, i, end);
        int first = 0;
        while (first < count && digits[first] == '0') {
            first++;
        }
        boolean judging = judged && constraints != null;
        if (first == count) {
            Constraint broken = judging ? constraints.judge(0L) : null;
            return broken != null ? broken : BigInteger.ZERO;
        }
        int last = count - 1;
        while (digits[last] == '0') {
            last--;
        }
        if (last >= point) {
            return Reason.DECIMAL;
        }
        if (point - first > maxDigits) {
            return Reason.RANGE;
        }
        BigInteger significant = new BigInteger(new String(digits, first, last + 1 - first));
        if (negative) {
            significant = significant.negate();
        }
        Constraint broken = judging ? constraints.judge(significant, last + 1 - point) : null;
        if (broken != null) {
            return broken;
        }
        try {
            return point == last + 1 ? significant
                    : significant.multiply(BigInteger.TEN.pow(Math.toIntExact(point - last - 1)));
        } catch (ArithmeticException e) {
            return Reason.RANGE;
        }
    }

    /**
     * The digits of the decimal {@code [s, end)}, its point and separators dropped, negated where {@code negative}:
     * the unscaled value of the decimal whose scale is {@link #scale}.
     */
    private static BigInteger unscaled(CharSequence text, int s, int end, boolean negative) {
        char[] digits = new char[end - s];
        int count = 0;
        for (int i = s; i < end; i++) {
            char c = text.charAt(i);
            if (c == 'e' || c == 'E') {
                break;
            }
            if (c != '.' && c != '_') {
                digits[count++] = c;
            }
        }
        BigInteger value = new BigInteger(new String(digits, 0, count));
        return negative ? value.negate() : value;
    }

    /**
     * The scale of the decimal {@code [s, end)}: the digits after its point less its exponent, which {@link #exponent}
     * holds within a magnitude past every verdict it changes.
     */
    private static long scale(CharSequence text, int s, int end) {
        int fraction = 0;
        boolean point = false;
        int i = s;
        for (; i < end; i++) {
            char c = text.charAt(i);
            if (c == 'e' || c == 'E') {
                break;
            }
            if (c == '.') {
                point = true;
            } else if (point && c != '_') {
                fraction++;
            }
        }
        return fraction - exponent(text, i, end);
    }

    /** The exponent of {@code [e, end)}, from its {@code e}, or 0 where {@code e == end}: held within ±10^12. */
    private static long exponent(CharSequence text, int e, int end) {
        if (e == end) {
            return 0;
        }
        int i = e + 1;
        boolean negative = text.charAt(i) == '-';
        if (negative || text.charAt(i) == '+') {
            i++;
        }
        long value = 0;
        for (; i < end; i++) {
            char c = text.charAt(i);
            if (c != '_' && value < 1_000_000_000_000L) {
                value = value * 10 + (c - '0');
            }
        }
        return negative ? -value : value;
    }

    /** The options of a {@link NumberParser}, each off or unset until given; an option given twice is the second. */
    public static final class Builder {

        private final NumberGrammar grammar;
        private boolean integralDecimals;
        private BigDecimal min;
        private BigDecimal exclusiveMin;
        private BigDecimal max;
        private BigDecimal exclusiveMax;
        private BigDecimal multipleOf;

        private Builder(NumberGrammar grammar) {
            this.grammar = grammar;
        }

        /**
         * Whether a {@code long} or {@link BigInteger} read takes a decimal whose value is an integer, {@code 1.0}
         * or {@code 1e3}, refusing {@code 1.5} still. Off, every decimal is refused as an integer, whatever its value.
         */
        public Builder allowIntegralDecimals(boolean allow) {
            integralDecimals = allow;
            return this;
        }

        /** The least value admitted. */
        public Builder min(BigDecimal min) {
            this.min = Objects.requireNonNull(min, "min");
            return this;
        }

        /** The value every value admitted is greater than. */
        public Builder exclusiveMin(BigDecimal exclusiveMin) {
            this.exclusiveMin = Objects.requireNonNull(exclusiveMin, "exclusiveMin");
            return this;
        }

        /** The greatest value admitted. */
        public Builder max(BigDecimal max) {
            this.max = Objects.requireNonNull(max, "max");
            return this;
        }

        /** The value every value admitted is less than. */
        public Builder exclusiveMax(BigDecimal exclusiveMax) {
            this.exclusiveMax = Objects.requireNonNull(exclusiveMax, "exclusiveMax");
            return this;
        }

        /** Admits only a value that is an integer multiple of {@code multipleOf}: {@code 0.01} for a price. */
        public Builder multipleOf(BigDecimal multipleOf) {
            this.multipleOf = Objects.requireNonNull(multipleOf, "multipleOf");
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the options, where {@code min} and {@code exclusiveMin} are both
         *         set, or {@code max} and {@code exclusiveMax}; where {@code multipleOf} is not greater than zero; or
         *         where the options admit no value: the lower bound greater than the upper, the two one value and
         *         either exclusive, or no multiple of {@code multipleOf} between them
         */
        public NumberParser build() {
            return new NumberParser(this, NumberConstraints.of(min, exclusiveMin, max, exclusiveMax, multipleOf));
        }
    }
}
