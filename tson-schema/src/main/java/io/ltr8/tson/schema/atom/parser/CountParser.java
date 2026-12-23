package io.ltr8.tson.schema.atom.parser;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.meta.CountType;
import io.ltr8.unicode.units.Quote;

import java.math.BigInteger;
import java.util.Optional;

/**
 * Reads the kernel's {@code meta.count_type} to a {@code long}. The grammar is its own and one value has one
 * spelling: {@code 0}, or a digit 1 to 9 followed by digits. A sign, a leading zero, a base prefix, a separator, a
 * fraction or an exponent is outside the family's grammar; a well-formed count above 2^63-1 is outside its range.
 * It reads nothing through the integer family, so a processor holding the kernel alone needs no arbitrary-precision
 * arithmetic to read its own facets.
 *
 * <p>Every integral target binds, each narrowing exactly or refusing with the {@link ArithmeticException} a narrower
 * target than the value raises everywhere; no floating or decimal target does, a count being no measurement.
 */
public record CountParser(CountType constraints) implements AtomTypeParser<Long> {

    /** {@code count => !meta.count_type {}}. */
    public static final CountParser UNCONSTRAINED = new CountParser(CountType.UNCONSTRAINED);

    /** The digits of 2^63-1: a well-formed count with more is out of range without being summed. */
    private static final int MOST_DIGITS = 19;

    @Override
    public Long read(String text) {
        return readLong(text);
    }

    @Override
    public String write(Long value) {
        return value.toString();
    }

    /**
     * The constraints tested with {@code isPresent} rather than {@code ifPresent}: a capturing lambda per facet per
     * value is an allocation on the read path of every count read.
     */
    private long readLong(String text) {
        LengthRefusal.number(text);
        if (!wellFormed(text)) {
            throw new AtomParseException(Quote.of(text) + " is not a count: a count is 0, or a digit 1 to 9 followed "
                    + "by digits, with no sign, base prefix or separator", "a count, 0 or a digit 1 to 9 then digits");
        }
        long value = text.length() > MOST_DIGITS ? -1 : parse(text);
        if (value < 0) {
            throw new AtomValidationException(Quote.of(text) + " is out of range for a count [0, " + Long.MAX_VALUE
                    + "]", ">= 0 and <= " + Long.MAX_VALUE);
        }
        if (constraints.min().isPresent() && value < constraints.min().get()) {
            long m = constraints.min().get();
            throw new AtomValidationException(Quote.of(text) + " is less than the minimum " + m, ">= " + m);
        }
        if (constraints.max().isPresent() && value > constraints.max().get()) {
            long m = constraints.max().get();
            throw new AtomValidationException(Quote.of(text) + " is greater than the maximum " + m, "<= " + m);
        }
        return value;
    }

    private static boolean wellFormed(String text) {
        int length = text.length();
        if (length == 0 || (text.charAt(0) == '0' && length > 1)) {
            return false;
        }
        for (int i = 0; i < length; i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /** The value of at most {@link #MOST_DIGITS} well-formed digits, or -1 past 2^63-1. */
    private static long parse(String digits) {
        long value = 0;
        for (int i = 0; i < digits.length(); i++) {
            int digit = digits.charAt(i) - '0';
            if (value > (Long.MAX_VALUE - digit) / 10) {
                return -1;
            }
            value = value * 10 + digit;
        }
        return value;
    }

    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        if (target == long.class || target == Long.class) {
            return Optional.of(this);
        }
        if (target == int.class || target == Integer.class) {
            return bound(text -> Math.toIntExact(readLong(text)), value -> Integer.toString(value));
        }
        if (target == short.class || target == Short.class) {
            return bound(text -> (short) exact(readLong(text), Short.MAX_VALUE), (Short value) -> value.toString());
        }
        if (target == byte.class || target == Byte.class) {
            return bound(text -> (byte) exact(readLong(text), Byte.MAX_VALUE), (Byte value) -> value.toString());
        }
        if (target == BigInteger.class) {
            return bound(text -> BigInteger.valueOf(readLong(text)), BigInteger::toString);
        }
        return Optional.empty();
    }

    /** {@code value}, or the {@link ArithmeticException} of a target too narrow for it. */
    private static long exact(long value, long ceiling) {
        if (value > ceiling) {
            throw new ArithmeticException(value + " is above " + ceiling);
        }
        return value;
    }
}
