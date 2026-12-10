package io.ltr8.number;

import java.util.Optional;

/**
 * Recognizes the {@code number} production against a text in full. Pure identification: determines which of the four
 * grammar alternatives (if any) the text matches and extracts the grammar's own structural components as raw
 * substrings -- see {@link NumberForm}'s Javadoc for why it stops there rather than binding to a Java numeric type.
 *
 * <pre>
 * number          = special-value / based-integer / float / integer
 * sign            = "+" / "-"
 * digits          = DIGIT *( ["_"] DIGIT )
 * decimal-natural = "0" / ( nonzero-digit *( ["_"] DIGIT ) )
 * nonzero-digit   = %x31-39
 * integer         = [sign] decimal-natural
 * based-integer   = [sign] ( "0x" hex-digits / "0o" octal-digits / "0b" binary-digits )
 * hex-digits      = HEXDIG *( ["_"] HEXDIG )
 * octal-digits    = ODIGIT *( ["_"] ODIGIT )
 * binary-digits   = BDIGIT *( ["_"] BDIGIT )
 * float           = [sign] decimal-float
 * decimal-float   = decimal-natural "." digits [ exponent ] / "." digits [ exponent ] / decimal-natural exponent
 * exponent        = ( "e" / "E" ) [sign] digits
 * special-value   = [sign] infinity / ".nan"
 * infinity        = ".inf" / ".infinity"
 *
 * rational        = [sign] decimal-natural "/" denominator
 * denominator     = nonzero-digit *( ["_"] DIGIT )
 * hex-float       = [sign] "0x" hex-digits [ "." hex-digits ] hex-exponent / [sign] "0x" "." hex-digits hex-exponent
 * hex-exponent    = ( "p" / "P" ) [sign] digits
 * complex         = [sign] magnitude sign magnitude imag-unit / [sign] magnitude imag-unit
 * magnitude       = decimal-natural [ "." digits ] [ exponent ] / "." digits [ exponent ]
 * imag-unit       = "i" / "j"
 *
 * DIGIT = %x30-39    ODIGIT = %x30-37    BDIGIT = "0" / "1"    HEXDIG = DIGIT / %x41-46 / %x61-66
 * </pre>
 *
 * <p>A quoted string matches its exact characters, not case-insensitively as RFC 5234 has it: the radix prefixes and
 * the special values are lowercase only, and {@code e}/{@code E} and {@code p}/{@code P} are each written out.
 *
 * <p>The grammar is <b>hand-written</b>, one method per ABNF rule, in {@link NumberScanner}; this class is the door
 * and the full-text rule. A grammar stated as a {@code java.util.regex} pattern is stated in a dialect no other
 * language shares, and it is also what a number cost -- nine anchored patterns tried in turn, a {@code Matcher} and
 * its internals allocated per attempt. {@code NumberScannerEquivalenceTest} keeps the patterns this replaced as an
 * oracle and fuzzes the two against each other.
 *
 * <p><b>Every entry point here requires the whole text</b>: a scan that stops short of the end is no match, which is
 * what makes {@code 3e} no number rather than a broken float.
 *
 * <p>{@link #isHexFloat}, {@link #tryRational}, and {@link #tryComplex} recognize the *extended* forms -- not part of
 * {@code number}, each read only through its own entry point. Hex-float is a shape check with no structural record
 * ({@code Double.parseDouble} reads the text itself); rational and complex decompose into
 * {@link RationalForm}/{@link ComplexForm}.
 */
public final class NumberGrammar {

    private NumberGrammar() {
    }

    /** The two signed answers, held rather than rebuilt -- a sign is asked for on every number scanned. */
    private static final Optional<NumberForm.Sign> PLUS = Optional.of(NumberForm.Sign.PLUS);
    private static final Optional<NumberForm.Sign> MINUS = Optional.of(NumberForm.Sign.MINUS);

    /** The scanner reports an absent sign as {@code null}; {@link NumberForm} carries an {@link Optional}. */
    static Optional<NumberForm.Sign> optional(NumberForm.Sign sign) {
        if (sign == null) {
            return Optional.empty();
        }
        return sign == NumberForm.Sign.PLUS ? PLUS : MINUS;
    }

    /** Attempts to match {@code text} against the {@code number} production in full; empty if it matches none. */
    public static Optional<NumberForm> tryParse(String text) {
        NumberScanner scanner = new NumberScanner(text);
        NumberForm form = scanner.number();
        return form != null && scanner.atEnd() ? Optional.of(form) : Optional.empty();
    }

    /** See {@link NumberScanner#hexFloat}. Not tried by {@link #tryParse} -- an extended form, opt-in only. */
    public static boolean isHexFloat(String text) {
        NumberScanner scanner = new NumberScanner(text);
        return scanner.hexFloat() && scanner.atEnd();
    }

    /** See {@link NumberScanner#rational}. Not tried by {@link #tryParse} -- an extended form, opt-in only. */
    public static Optional<RationalForm> tryRational(String text) {
        NumberScanner scanner = new NumberScanner(text);
        RationalForm form = scanner.rational();
        return form != null && scanner.atEnd() ? Optional.of(form) : Optional.empty();
    }

    /** See {@link NumberScanner#complex}. Not tried by {@link #tryParse} -- an extended form, opt-in only. */
    public static Optional<ComplexForm> tryComplex(String text) {
        return Optional.ofNullable(new NumberScanner(text).complex());
    }
}
