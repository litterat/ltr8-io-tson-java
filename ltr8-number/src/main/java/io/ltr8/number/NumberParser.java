package io.ltr8.number;

import io.ltr8.number.NumberSyntaxException.Reason;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Objects;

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

    private NumberParser(Builder builder) {
        this.grammar = builder.grammar;
        this.integralDecimals = builder.integralDecimals;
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

    /**
     * The {@code long} {@code text} names.
     *
     * @throws NumberSyntaxException if it is no number of the grammar, or names no {@code long}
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
            return refusal.refuse(text, begin, end, syntax(refused, end), refused);
        }
        boolean negative = text.charAt(begin) == '-';
        int s = digitsBegin(text, begin);
        if (isSpecial(text, s)) {
            return refusal.refuse(text, begin, end, Reason.SPECIAL_VALUE, begin);
        }
        int radix = radix(text, s, end);
        if (radix != 10) {
            s += 2;
        }
        long m = negatedMagnitude(text, s, end, radix);
        if (m == STOPPED || m == OVERFLOW && radix == 10 && marker(text, s, end) < end) {
            Object value = integral(text, s, end, negative, 19);
            if (value instanceof BigInteger integer) {
                if (integer.bitLength() < Long.SIZE) {
                    return integer.longValue();
                }
                value = Reason.RANGE;
            }
            return refusal.refuse(text, begin, end, (Reason) value, value == Reason.DECIMAL ? marker(text, s, end)
                    : begin);
        }
        if (m == OVERFLOW || !negative && m == Long.MIN_VALUE) {
            return refusal.refuse(text, begin, end, Reason.RANGE, begin);
        }
        return negative ? m : -m;
    }

    /**
     * The {@code double} nearest the value {@code text} names.
     *
     * @throws NumberSyntaxException if it is no number of the grammar, or rounds to an infinity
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
            return refusal.refuse(text, begin, end, syntax(refused, end), refused);
        }
        boolean negative = text.charAt(begin) == '-';
        int s = digitsBegin(text, begin);
        if (isSpecial(text, s)) {
            if (text.charAt(s + 1) == 'n') {
                return Double.NaN;
            }
            return negative ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        }
        int radix = radix(text, s, end);
        double value;
        if (radix != 10) {
            long m = negatedMagnitude(text, s + 2, end, radix);
            double magnitude = m == OVERFLOW ? new BigInteger(string(text, s + 2, end), radix).doubleValue()
                    : m == 0 ? 0.0 : -(double) m;
            value = negative ? -magnitude : magnitude;
        } else {
            value = Double.parseDouble(string(text, begin, end));
        }
        if (Double.isInfinite(value)) {
            return refusal.refuse(text, begin, end, Reason.RANGE, begin);
        }
        return value;
    }

    /**
     * The {@link BigInteger} {@code text} names.
     *
     * @throws NumberSyntaxException if it is no number of the grammar, or names no integer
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
            return refusal.refuse(text, begin, end, syntax(refused, end), refused);
        }
        boolean negative = text.charAt(begin) == '-';
        int s = digitsBegin(text, begin);
        if (isSpecial(text, s)) {
            return refusal.refuse(text, begin, end, Reason.SPECIAL_VALUE, begin);
        }
        int radix = radix(text, s, end);
        if (radix != 10) {
            s += 2;
        }
        // Past 19 characters a decimal integer is read by BigInteger whether or not it would have fit a long.
        long m = radix == 10 && end - s > 19 ? OVERFLOW : negatedMagnitude(text, s, end, radix);
        if (m == STOPPED || m == OVERFLOW && radix == 10 && marker(text, s, end) < end) {
            Object value = integral(text, s, end, negative, Long.MAX_VALUE);
            if (value instanceof BigInteger integer) {
                return integer;
            }
            return refusal.refuse(text, begin, end, (Reason) value, value == Reason.DECIMAL ? marker(text, s, end)
                    : begin);
        }
        if (m == OVERFLOW || !negative && m == Long.MIN_VALUE) {
            return radix == 10 ? new BigInteger(string(text, begin, end)) : signed(text, s, end, radix, negative);
        }
        return BigInteger.valueOf(negative ? m : -m);
    }

    /**
     * The {@link BigDecimal} {@code text} names, its scale as written.
     *
     * @throws NumberSyntaxException if it is no number of the grammar, or a special value, or its scale is beyond an
     *         {@code int}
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
            return refusal.refuse(text, begin, end, syntax(refused, end), refused);
        }
        boolean negative = text.charAt(begin) == '-';
        int s = digitsBegin(text, begin);
        if (isSpecial(text, s)) {
            return refusal.refuse(text, begin, end, Reason.SPECIAL_VALUE, begin);
        }
        int radix = radix(text, s, end);
        if (radix != 10) {
            s += 2;
        }
        long m = negatedMagnitude(text, s, end, radix);
        if (m <= 0 && (negative || m != Long.MIN_VALUE)) {
            return BigDecimal.valueOf(negative ? m : -m);
        }
        if (radix != 10) {
            return new BigDecimal(signed(text, s, end, radix, negative));
        }
        try {
            if (text instanceof String whole && begin == 0 && end == whole.length() && !separated(text, begin, end)) {
                return new BigDecimal(whole);
            }
            char[] chars = new char[end - begin];
            return new BigDecimal(chars, 0, copy(text, begin, end, chars));
        } catch (NumberFormatException e) {
            return refusal.refuse(text, begin, end, Reason.RANGE, begin);
        }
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
        return grammar.separators && (text instanceof String s ? s.indexOf('_', begin, end) >= 0
                : indexOf(text, begin, end, '_') < end);
    }

    /**
     * {@code [begin, end)} without separators, as the {@code String} {@link Double#parseDouble} and
     * {@link BigInteger#BigInteger(String)} take, copied only where it must be.
     */
    private String string(CharSequence text, int begin, int end) {
        if (!separated(text, begin, end)) {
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
     * exponent that adds zeros.
     */
    private Object integral(CharSequence text, int s, int end, boolean negative, long maxDigits) {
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
        if (first == count) {
            return BigInteger.ZERO;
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
        int written = (int) Math.min(point, count);
        try {
            BigInteger value = new BigInteger(new String(digits, first, written - first));
            if (point > count) {
                value = value.multiply(BigInteger.TEN.pow(Math.toIntExact(point - count)));
            }
            return negative ? value.negate() : value;
        } catch (ArithmeticException e) {
            return Reason.RANGE;
        }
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

    /** The options of a {@link NumberParser}, each off until given; an option given twice is the second. */
    public static final class Builder {

        private final NumberGrammar grammar;
        private boolean integralDecimals;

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

        public NumberParser build() {
            return new NumberParser(this);
        }
    }
}
