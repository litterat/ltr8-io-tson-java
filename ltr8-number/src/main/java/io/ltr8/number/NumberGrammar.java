package io.ltr8.number;

import java.util.Optional;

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
 * <p>{@link #tryParse} reads {@code number}; {@link #isHexFloat}, {@link #tryRational} and {@link #tryComplex} each
 * read their own production, which {@code number} never matches. Every entry point requires the whole text: a scan
 * that stops short of the end is no match, which is what makes {@code 3e} no number rather than a broken float.
 */
public final class NumberGrammar {

    /** RFC 8259 §6's {@code number}: every switch off. */
    public static final NumberGrammar JSON = builder().build();

    /** The two signed answers, held rather than rebuilt: a sign is asked for on every number scanned. */
    private static final Optional<NumberForm.Sign> PLUS = Optional.of(NumberForm.Sign.PLUS);
    private static final Optional<NumberForm.Sign> MINUS = Optional.of(NumberForm.Sign.MINUS);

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

    /** The scanner reports an absent sign as {@code null}; {@link NumberForm} carries an {@link Optional}. */
    static Optional<NumberForm.Sign> optional(NumberForm.Sign sign) {
        if (sign == null) {
            return Optional.empty();
        }
        return sign == NumberForm.Sign.PLUS ? PLUS : MINUS;
    }

    /** The {@code number} {@code text} is in full, or empty where it is none. */
    public Optional<NumberForm> tryParse(String text) {
        NumberScanner scanner = new NumberScanner(text, this);
        NumberForm form = scanner.number();
        return form != null && scanner.atEnd() ? Optional.of(form) : Optional.empty();
    }

    /** Whether {@code text} is a {@code hex-float} in full. */
    public boolean isHexFloat(String text) {
        NumberScanner scanner = new NumberScanner(text, this);
        return scanner.hexFloat() && scanner.atEnd();
    }

    /** The {@code rational} {@code text} is in full, or empty where it is none. */
    public Optional<RationalForm> tryRational(String text) {
        NumberScanner scanner = new NumberScanner(text, this);
        RationalForm form = scanner.rational();
        return form != null && scanner.atEnd() ? Optional.of(form) : Optional.empty();
    }

    /** The {@code complex} {@code text} is in full, or empty where it is none. */
    public Optional<ComplexForm> tryComplex(String text) {
        return Optional.ofNullable(new NumberScanner(text, this).complex());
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
