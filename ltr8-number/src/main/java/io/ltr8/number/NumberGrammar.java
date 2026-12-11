package io.ltr8.number;

import java.math.BigInteger;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * A number grammar: five switches over one ABNF, each off by default, and the entry points that read a text in full
 * against it. From {@link #builder()}, or {@link #JSON}. Immutable, and safe to share between threads.
 *
 * <pre>
 * number          = special-value / based-integer / float / integer
 * lead-sign       = "+" / "-"                         ; "+" only with allowPlusSign
 * sign            = "+" / "-"
 * sep             = "_"                               ; only with allowSeparators
 * digits          = DIGIT *( [sep] DIGIT )
 * decimal-natural = "0" / ( nonzero-digit *( [sep] DIGIT ) )
 * nonzero-digit   = %x31-39
 * integer         = [lead-sign] decimal-natural
 * based-integer   = [lead-sign] ( "0x" hex-digits / "0o" octal-digits / "0b" binary-digits )
 *                                                     ; only with allowRadixPrefixes
 * hex-digits      = HEXDIG *( [sep] HEXDIG )
 * octal-digits    = ODIGIT *( [sep] ODIGIT )
 * binary-digits   = BDIGIT *( [sep] BDIGIT )
 * float           = [lead-sign] decimal-float
 * decimal-float   = decimal-natural "." digits [ exponent ]
 *                 / "." digits [ exponent ]           ; only with allowLeadingPoint
 *                 / decimal-natural exponent
 * exponent        = ( "e" / "E" ) [sign] digits
 * special-value   = [lead-sign] infinity / ".nan"     ; only with allowSpecialValues
 * infinity        = ".inf" / ".infinity"
 *
 * rational        = [lead-sign] decimal-natural "/" denominator
 * denominator     = nonzero-digit *( [sep] DIGIT )
 * hex-float       = [lead-sign] "0x" hex-digits [ "." hex-digits ] hex-exponent
 *                 / [lead-sign] "0x" "." hex-digits hex-exponent
 * hex-exponent    = ( "p" / "P" ) [sign] digits
 * complex         = [lead-sign] magnitude sign magnitude imag-unit
 *                 / [lead-sign] magnitude imag-unit
 * magnitude       = decimal-natural [ "." digits ] [ exponent ]
 *                 / "." digits [ exponent ]           ; only with allowLeadingPoint
 * imag-unit       = "i" / "j"
 *
 * DIGIT = %x30-39    ODIGIT = %x30-37    BDIGIT = "0" / "1"    HEXDIG = DIGIT / %x41-46 / %x61-66
 * </pre>
 *
 * <p>A quoted string matches its exact characters, not case-insensitively as RFC 5234 has it: the radix prefixes and
 * the special values are lowercase only, and {@code e}/{@code E} and {@code p}/{@code P} are each written out. With
 * every switch off, {@code number} is RFC 8259 §6's.
 *
 * <p>{@code parse}, {@code tryParse} and {@code isValid} read {@code number}; the {@code Rational}, {@code Complex}
 * and {@code HexFloat} entry points each read their own production, which {@code number} never matches, and
 * {@code parseBinary32} reads {@code number / hex-float}. Every entry
 * point but {@link #scan} reads the whole text or range: a text that stops short of the end is no match, which is what
 * makes {@code 3e} no number rather than a broken float. A {@code parse} refuses with the first character no text of
 * the production continues with, or the end where the text stops short ({@link NumberSyntaxException}).
 *
 * <p>Text is read in place, by index, from any {@link CharSequence}, whole or as a range {@code [begin, end)}. It must
 * not change during a call, and nothing retains it after the call returns.
 */
public final class NumberGrammar {

    /** RFC 8259 §6's {@code number}: every switch off. */
    public static final NumberGrammar JSON = builder().build();

    final boolean plusSign;
    final boolean leadingPoint;
    final boolean separators;
    final boolean radixPrefixes;
    final boolean specialValues;

    private NumberGrammar(Builder builder) {
        this.plusSign = builder.plusSign;
        this.leadingPoint = builder.leadingPoint;
        this.separators = builder.separators;
        this.radixPrefixes = builder.radixPrefixes;
        this.specialValues = builder.specialValues;
    }

    /** A builder with every switch off. */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * The {@code number} {@code text} is.
     *
     * @throws NumberSyntaxException if it is none, with {@link NumberSyntaxException.Reason#CHARACTER} or
     *         {@link NumberSyntaxException.Reason#END}
     */
    public NumberForm parse(CharSequence text) {
        return parse(text, 0, length(text));
    }

    /**
     * The {@code number} {@code [begin, end)} of {@code text} is.
     *
     * @throws NumberSyntaxException if it is none
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public NumberForm parse(CharSequence text, int begin, int end) {
        refuseUnless(Rule.NUMBER, text, begin, end);
        return NumberScanner.numberForm(text, begin, end, this);
    }

    /** The {@code number} {@code text} is, or empty where it is none. */
    public Optional<NumberForm> tryParse(CharSequence text) {
        return tryParse(text, 0, length(text));
    }

    /** The {@code number} {@code [begin, end)} of {@code text} is, or empty where it is none. */
    public Optional<NumberForm> tryParse(CharSequence text, int begin, int end) {
        return refusal(Rule.NUMBER, text, begin, end) == NumberScanner.MATCH
                ? Optional.of(NumberScanner.numberForm(text, begin, end, this)) : Optional.empty();
    }

    /** Whether {@code text} is a {@code number}. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, length(text));
    }

    /** Whether {@code [begin, end)} of {@code text} is a {@code number}. */
    public boolean isValid(CharSequence text, int begin, int end) {
        return refusal(Rule.NUMBER, text, begin, end) == NumberScanner.MATCH;
    }

    /**
     * Where the {@code number} that opens {@code [begin, end)} of {@code text} ends, for a tokenizer reading one out of a
     * larger text: the index after it, whose character, or the end, continues no {@code number}; or {@code ~index},
     * the bitwise complement, where the text stops being a {@code number} first, at the first character no
     * {@code number} continues with, {@code end} included. The read commits as {@link #parse} does, so {@code 1.x} is
     * refused at {@code x}, not read as {@code 1}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public int scan(CharSequence text, int begin, int end) {
        Objects.checkFromToIndex(begin, end, length(text));
        return NumberScanner.number(text, begin, end, this);
    }

    /**
     * The {@code rational} {@code text} is.
     *
     * @throws NumberSyntaxException if it is none
     */
    public RationalForm parseRational(CharSequence text) {
        return parseRational(text, 0, length(text));
    }

    /**
     * The {@code rational} {@code [begin, end)} of {@code text} is.
     *
     * @throws NumberSyntaxException if it is none
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public RationalForm parseRational(CharSequence text, int begin, int end) {
        refuseUnless(Rule.RATIONAL, text, begin, end);
        return NumberScanner.rationalForm(text, begin, end, this);
    }

    /** The {@code rational} {@code text} is, or empty where it is none. */
    public Optional<RationalForm> tryParseRational(CharSequence text) {
        return tryParseRational(text, 0, length(text));
    }

    /** The {@code rational} {@code [begin, end)} of {@code text} is, or empty where it is none. */
    public Optional<RationalForm> tryParseRational(CharSequence text, int begin, int end) {
        return refusal(Rule.RATIONAL, text, begin, end) == NumberScanner.MATCH
                ? Optional.of(NumberScanner.rationalForm(text, begin, end, this)) : Optional.empty();
    }

    /** Whether {@code text} is a {@code rational}. */
    public boolean isRational(CharSequence text) {
        return isRational(text, 0, length(text));
    }

    /** Whether {@code [begin, end)} of {@code text} is a {@code rational}. */
    public boolean isRational(CharSequence text, int begin, int end) {
        return refusal(Rule.RATIONAL, text, begin, end) == NumberScanner.MATCH;
    }

    /**
     * The {@code complex} {@code text} is.
     *
     * @throws NumberSyntaxException if it is none
     */
    public ComplexForm parseComplex(CharSequence text) {
        return parseComplex(text, 0, length(text));
    }

    /**
     * The {@code complex} {@code [begin, end)} of {@code text} is.
     *
     * @throws NumberSyntaxException if it is none
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public ComplexForm parseComplex(CharSequence text, int begin, int end) {
        refuseUnless(Rule.COMPLEX, text, begin, end);
        return NumberScanner.complexForm(text, begin, end, this);
    }

    /** The {@code complex} {@code text} is, or empty where it is none. */
    public Optional<ComplexForm> tryParseComplex(CharSequence text) {
        return tryParseComplex(text, 0, length(text));
    }

    /** The {@code complex} {@code [begin, end)} of {@code text} is, or empty where it is none. */
    public Optional<ComplexForm> tryParseComplex(CharSequence text, int begin, int end) {
        return refusal(Rule.COMPLEX, text, begin, end) == NumberScanner.MATCH
                ? Optional.of(NumberScanner.complexForm(text, begin, end, this)) : Optional.empty();
    }

    /** Whether {@code text} is a {@code complex}. */
    public boolean isComplex(CharSequence text) {
        return isComplex(text, 0, length(text));
    }

    /** Whether {@code [begin, end)} of {@code text} is a {@code complex}. */
    public boolean isComplex(CharSequence text, int begin, int end) {
        return refusal(Rule.COMPLEX, text, begin, end) == NumberScanner.MATCH;
    }

    /** Whether {@code text} is a {@code hex-float}. */
    public boolean isHexFloat(CharSequence text) {
        return isHexFloat(text, 0, length(text));
    }

    /** Whether {@code [begin, end)} of {@code text} is a {@code hex-float}. */
    public boolean isHexFloat(CharSequence text, int begin, int end) {
        return refusal(Rule.HEX_FLOAT, text, begin, end) == NumberScanner.MATCH;
    }

    /**
     * The {@code double} nearest the value the {@code hex-float} {@code text} names, rounded once. A value past the
     * largest finite {@code double} is an infinity and one below the smallest is a zero, each of the text's sign: a
     * {@code hex-float} is never refused for its range.
     *
     * @throws NumberSyntaxException if it is none, with {@link NumberSyntaxException.Reason#CHARACTER} or
     *         {@link NumberSyntaxException.Reason#END}
     */
    public double parseHexFloat(CharSequence text) {
        return parseHexFloat(text, 0, length(text), NumberRefusal.throwing());
    }

    /**
     * As {@link #parseHexFloat(CharSequence)}, of {@code [begin, end)} of {@code text}.
     *
     * @throws NumberSyntaxException if it is no {@code hex-float}
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public double parseHexFloat(CharSequence text, int begin, int end) {
        return parseHexFloat(text, begin, end, NumberRefusal.throwing());
    }

    /**
     * As {@link #parseHexFloat(CharSequence)}, of {@code [begin, end)} of {@code text}, and otherwise what
     * {@code refusal} answers; its {@code constraint} is never called.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public double parseHexFloat(CharSequence text, int begin, int end, NumberRefusal<Double> refusal) {
        Objects.requireNonNull(refusal, "refusal");
        int refused = refusal(Rule.HEX_FLOAT, text, begin, end);
        // The host's reading is laxer than the grammar (a suffix, a space, an upper-case prefix), so it is given only
        // a text the grammar has taken.
        return refused == NumberScanner.MATCH ? Double.parseDouble(NumberParser.string(text, begin, end, separators))
                : refusal.syntax(text, begin, end, reason(refused, end), refused);
    }

    /** The {@code double} the {@code hex-float} {@code text} names, as {@link #parseHexFloat} reads it, or empty. */
    public OptionalDouble tryParseHexFloat(CharSequence text) {
        return tryParseHexFloat(text, 0, length(text));
    }

    /** As {@link #tryParseHexFloat(CharSequence)}, of {@code [begin, end)} of {@code text}. */
    public OptionalDouble tryParseHexFloat(CharSequence text, int begin, int end) {
        return refusal(Rule.HEX_FLOAT, text, begin, end) == NumberScanner.MATCH
                ? OptionalDouble.of(Double.parseDouble(NumberParser.string(text, begin, end, separators)))
                : OptionalDouble.empty();
    }

    /**
     * The {@code float} nearest the value {@code text} names, a {@code number} or a {@code hex-float}, rounded once
     * from that exact value and never through a {@code double}. A special value reads as what it says, a minus sign
     * is kept on a zero, a value past the largest finite {@code float} is an infinity and one below the smallest is a
     * zero, each of the text's sign.
     *
     * @throws NumberSyntaxException if it is neither, at the end of the longer prefix either production begins with
     */
    public float parseBinary32(CharSequence text) {
        return parseBinary32(text, 0, length(text), NumberRefusal.throwing());
    }

    /**
     * As {@link #parseBinary32(CharSequence)}, of {@code [begin, end)} of {@code text}.
     *
     * @throws NumberSyntaxException if it is neither a {@code number} nor a {@code hex-float}
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public float parseBinary32(CharSequence text, int begin, int end) {
        return parseBinary32(text, begin, end, NumberRefusal.throwing());
    }

    /**
     * As {@link #parseBinary32(CharSequence)}, of {@code [begin, end)} of {@code text}, and otherwise what
     * {@code refusal} answers; its {@code constraint} is never called.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public float parseBinary32(CharSequence text, int begin, int end, NumberRefusal<Float> refusal) {
        Objects.requireNonNull(refusal, "refusal");
        int asNumber = refusal(Rule.NUMBER, text, begin, end);
        if (asNumber != NumberScanner.MATCH) {
            int asHexFloat = refusal(Rule.HEX_FLOAT, text, begin, end);
            if (asHexFloat != NumberScanner.MATCH) {
                int refused = Math.max(asNumber, asHexFloat);
                return refusal.syntax(text, begin, end, reason(refused, end), refused);
            }
        }
        boolean negative = text.charAt(begin) == '-';
        int s = negative || text.charAt(begin) == '+' ? begin + 1 : begin;
        if (text.charAt(s) == '.' && !NumberScanner.isDigit(text.charAt(s + 1), 10)) {
            return text.charAt(s + 1) == 'n' ? Float.NaN : negative ? Float.NEGATIVE_INFINITY : Float.POSITIVE_INFINITY;
        }
        int radix = asNumber == NumberScanner.MATCH && radixPrefixes ? NumberScanner.radixPrefix(text, s, end) : 0;
        if (radix == 0) {
            // Float.parseFloat rounds a decimal or a hexadecimal text once, to the float nearest its exact value.
            return Float.parseFloat(NumberParser.string(text, begin, end, separators));
        }
        float magnitude = new BigInteger(NumberParser.string(text, s + 2, end, separators), radix).floatValue();
        return negative ? -magnitude : magnitude;
    }

    private static NumberSyntaxException.Reason reason(int index, int end) {
        return index == end ? NumberSyntaxException.Reason.END : NumberSyntaxException.Reason.CHARACTER;
    }

    private enum Rule { NUMBER, RATIONAL, COMPLEX, HEX_FLOAT }

    private static int length(CharSequence text) {
        return Objects.requireNonNull(text, "text").length();
    }

    /** The index {@code rule} refuses {@code [begin, end)} at, or {@link NumberScanner#MATCH}. */
    private int refusal(Rule rule, CharSequence text, int begin, int end) {
        Objects.checkFromToIndex(begin, end, length(text));
        int result = switch (rule) {
            case NUMBER -> NumberScanner.number(text, begin, end, this);
            case RATIONAL -> NumberScanner.rational(text, begin, end, this);
            case COMPLEX -> NumberScanner.complex(text, begin, end, this);
            case HEX_FLOAT -> NumberScanner.hexFloat(text, begin, end, this);
        };
        return NumberScanner.refusal(result, end);
    }

    private void refuseUnless(Rule rule, CharSequence text, int begin, int end) {
        int index = refusal(rule, text, begin, end);
        if (index != NumberScanner.MATCH) {
            NumberRefusal.throwing().syntax(text, begin, end, reason(index, end), index);
        }
    }

    /** The switches of a {@link NumberGrammar}, each off until given; a switch given twice is the second. */
    public static final class Builder {

        private boolean plusSign;
        private boolean leadingPoint;
        private boolean separators;
        private boolean radixPrefixes;
        private boolean specialValues;

        private Builder() {
        }

        /** Whether a number may open with {@code +}; an exponent's sign and a complex number's middle one may anyway. */
        public Builder allowPlusSign(boolean allow) {
            plusSign = allow;
            return this;
        }

        /** Whether a decimal fraction may open with its point, {@code .5}, in a float or a complex magnitude. */
        public Builder allowLeadingPoint(boolean allow) {
            leadingPoint = allow;
            return this;
        }

        /** Whether a single {@code _} may stand between two digits of any digit run. */
        public Builder allowSeparators(boolean allow) {
            separators = allow;
            return this;
        }

        /** Whether an integer may be written {@code 0x}, {@code 0o} or {@code 0b} and its digits in that radix. */
        public Builder allowRadixPrefixes(boolean allow) {
            radixPrefixes = allow;
            return this;
        }

        /** Whether {@code .nan}, {@code .inf} and {@code .infinity} are numbers, an infinity signed or not. */
        public Builder allowSpecialValues(boolean allow) {
            specialValues = allow;
            return this;
        }

        /** The grammar of these switches, which no combination of makes incoherent. */
        public NumberGrammar build() {
            return new NumberGrammar(this);
        }
    }
}
