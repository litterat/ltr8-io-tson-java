package io.ltr8.number;

import java.util.Optional;

/**
 * The scanner every entry point of {@link NumberGrammar} and {@link NumberParser} reads through: one method per rule
 * of the ABNF {@link NumberGrammar} states, each reading the caller's sequence in place from a position and returning
 * the position after its rule, or {@code ~i} where no text of the rule continues with what stands at {@code i}, the
 * end included. Nothing is allocated, so a refusal is a value.
 *
 * <p><b>Why hand-written rather than a regex.</b> A grammar stated as a {@code java.util.regex} pattern is stated in a
 * dialect no other language shares, and a text tried against patterns in turn allocates a {@code Matcher} per attempt.
 * {@code NumberScannerEquivalenceTest} holds the grammar as regular expressions, as an oracle, and fuzzes both.
 *
 * <p><b>Each rule commits on the character that opens an optional part</b> ({@code .}, an exponent's {@code e}, a
 * radix prefix, a separator, the middle sign of a complex number) rather than backtracking past it. A whole-text entry
 * point would refuse a text that needs the backtrack either way, since none of those characters can follow a complete
 * rule; committing is what makes the refusal's index the first character no text of the rule continues with, so every
 * character before it is as the grammar requires. {@link NumberGrammar#scan}, which reads a number out of a larger
 * text, returns the commit as it stands: {@code 1.x} is refused at {@code x}, not read as {@code 1}.
 *
 * <p>A switch that is off removes its alternative and nothing else: its character is then one no rule continues
 * with, so a text read under two grammars reads to one form.
 *
 * <p>The {@code *Form} methods decompose a text a rule has accepted, by the same rules.
 */
final class NumberScanner {

    /** {@link #refusal}'s answer where the rule reads the whole text. */
    static final int MATCH = -1;

    /** The two signed answers, held rather than rebuilt: a sign is asked for on every form built. */
    private static final Optional<NumberForm.Sign> PLUS = Optional.of(NumberForm.Sign.PLUS);
    private static final Optional<NumberForm.Sign> MINUS = Optional.of(NumberForm.Sign.MINUS);

    private NumberScanner() {
    }

    /** The index a rule's result refuses {@code [.., end)} at, or {@link #MATCH} where the rule read all of it. */
    static int refusal(int result, int end) {
        if (result < 0) {
            return ~result;
        }
        return result == end ? MATCH : result;
    }

    // ── Characters ──────────────────────────────────────────────────────

    /** The four digit classes the grammar names, by radix. */
    static boolean isDigit(char c, int radix) {
        return switch (radix) {
            case 10 -> c >= '0' && c <= '9';
            case 16 -> (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            case 8 -> c >= '0' && c <= '7';
            default -> c == '0' || c == '1';
        };
    }

    private static boolean is(CharSequence t, int at, int end, char c) {
        return at < end && t.charAt(at) == c;
    }

    /** {@code word} at {@code at}, or {@code ~i} at its first character not there. */
    private static int word(CharSequence t, int at, int end, String word) {
        for (int k = 0; k < word.length(); k++) {
            if (!is(t, at + k, end, word.charAt(k))) {
                return ~(at + k);
            }
        }
        return at + word.length();
    }

    // ── Digits and signs ────────────────────────────────────────────────

    /** {@code digits = digit *( [sep] digit )} in {@code radix}: a separator is a promise of the digit after it. */
    static int digits(CharSequence t, int at, int end, int radix, NumberGrammar g) {
        if (at >= end || !isDigit(t.charAt(at), radix)) {
            return ~at;
        }
        at++;
        if (radix == 10) {
            // A decimal run without separators is nearly every number read: it skips the radix's switch per digit.
            for (char c; at < end && (c = t.charAt(at)) >= '0' && c <= '9'; ) {
                at++;
            }
        }
        while (at < end) {
            char c = t.charAt(at);
            if (isDigit(c, radix)) {
                at++;
            } else if (c == '_' && g.separators) {
                if (at + 1 >= end || !isDigit(t.charAt(at + 1), radix)) {
                    return ~(at + 1);
                }
                at += 2;
            } else {
                break;
            }
        }
        return at;
    }

    /** {@code decimal-natural = "0" / nonzero-digit *( [sep] digit )}: nothing continues a leading {@code 0}. */
    static int decimalNatural(CharSequence t, int at, int end, NumberGrammar g) {
        if (is(t, at, end, '0')) {
            return at + 1;
        }
        return nonZeroNatural(t, at, end, g);
    }

    /** {@code denominator = nonzero-digit *( [sep] digit )}. */
    private static int nonZeroNatural(CharSequence t, int at, int end, NumberGrammar g) {
        if (at >= end || t.charAt(at) < '1' || t.charAt(at) > '9') {
            return ~at;
        }
        return digits(t, at, end, 10, g);
    }

    /** {@code lead-sign}: past a {@code -}, or a {@code +} where the grammar allows it. */
    static int leadSign(CharSequence t, int at, int end, NumberGrammar g) {
        return is(t, at, end, '-') || (g.plusSign && is(t, at, end, '+')) ? at + 1 : at;
    }

    /** {@code sign = "+" / "-"}: an exponent's, and the one between a complex number's parts. */
    private static int sign(CharSequence t, int at, int end) {
        return is(t, at, end, '+') || is(t, at, end, '-') ? at + 1 : at;
    }

    /** {@code [exponent]}, {@code exponent = ("e" / "E") [sign] digits}. */
    private static int optionalExponent(CharSequence t, int at, int end, NumberGrammar g) {
        if (!is(t, at, end, 'e') && !is(t, at, end, 'E')) {
            return at;
        }
        return digits(t, sign(t, at + 1, end), end, 10, g);
    }

    /** The radix a {@code 0x}, {@code 0o} or {@code 0b} at {@code at} names, or 0. The letters are lowercase only. */
    static int radixPrefix(CharSequence t, int at, int end) {
        if (!is(t, at, end, '0') || at + 1 >= end) {
            return 0;
        }
        return switch (t.charAt(at + 1)) {
            case 'x' -> 16;
            case 'o' -> 8;
            case 'b' -> 2;
            default -> 0;
        };
    }

    // ── number ──────────────────────────────────────────────────────────

    /**
     * {@code number}. Its four alternatives are told apart by the character after the sign: {@code .} opens a special
     * value or a fraction-only float, a radix prefix a based integer, and a decimal digit an integer or a float.
     */
    static int number(CharSequence t, int at, int end, NumberGrammar g) {
        int s = leadSign(t, at, end, g);
        if (is(t, s, end, '.')) {
            return dotLeading(t, s, end, g, s > at);
        }
        if (g.radixPrefixes) {
            int radix = radixPrefix(t, s, end);
            if (radix != 0) {
                return digits(t, s + 2, end, radix, g);
            }
        }
        int i = decimalNatural(t, s, end, g);
        if (i >= 0 && is(t, i, end, '.')) {
            i = digits(t, i + 1, end, 10, g);
        }
        return i < 0 ? i : optionalExponent(t, i, end, g);
    }

    /**
     * What a leading {@code .} opens: {@code .nan}, {@code .inf}, {@code .infinity}, or {@code "." digits [exponent]}.
     * {@code .nan} is never signed: {@code special-value = [lead-sign] infinity / ".nan"}.
     */
    private static int dotLeading(CharSequence t, int at, int end, NumberGrammar g, boolean signed) {
        if (!g.leadingPoint && !g.specialValues) {
            return ~at;
        }
        int i = at + 1;
        if (g.specialValues && is(t, i, end, 'i')) {
            i = word(t, i, end, "inf");
            return i >= 0 && is(t, i, end, 'i') ? word(t, i, end, "inity") : i;
        }
        if (g.specialValues && !signed && is(t, i, end, 'n')) {
            return word(t, i, end, "nan");
        }
        if (!g.leadingPoint) {
            return ~i;
        }
        i = digits(t, i, end, 10, g);
        return i < 0 ? i : optionalExponent(t, i, end, g);
    }

    // ── The extended forms, each read only through its own entry point ──

    /** {@code hex-float}. */
    static int hexFloat(CharSequence t, int at, int end, NumberGrammar g) {
        int i = word(t, leadSign(t, at, end, g), end, "0x");
        if (i < 0) {
            return i;
        }
        if (is(t, i, end, '.')) {
            i = digits(t, i + 1, end, 16, g);
        } else {
            i = digits(t, i, end, 16, g);
            if (i >= 0 && is(t, i, end, '.')) {
                i = digits(t, i + 1, end, 16, g);
            }
        }
        if (i < 0) {
            return i;
        }
        if (!is(t, i, end, 'p') && !is(t, i, end, 'P')) {
            return ~i;
        }
        return digits(t, sign(t, i + 1, end), end, 10, g);
    }

    /** {@code rational = [lead-sign] decimal-natural "/" denominator}. */
    static int rational(CharSequence t, int at, int end, NumberGrammar g) {
        int i = decimalNatural(t, leadSign(t, at, end, g), end, g);
        if (i < 0) {
            return i;
        }
        return is(t, i, end, '/') ? nonZeroNatural(t, i + 1, end, g) : ~i;
    }

    /** {@code magnitude = decimal-natural [ "." digits ] [ exponent ] / "." digits [ exponent ]}. */
    private static int magnitude(CharSequence t, int at, int end, NumberGrammar g) {
        int i;
        if (is(t, at, end, '.')) {
            if (!g.leadingPoint) {
                return ~at;
            }
            i = digits(t, at + 1, end, 10, g);
        } else {
            i = decimalNatural(t, at, end, g);
            if (i >= 0 && is(t, i, end, '.')) {
                i = digits(t, i + 1, end, 10, g);
            }
        }
        return i < 0 ? i : optionalExponent(t, i, end, g);
    }

    /** {@code complex = [lead-sign] magnitude sign magnitude imag-unit / [lead-sign] magnitude imag-unit}. */
    static int complex(CharSequence t, int at, int end, NumberGrammar g) {
        int i = magnitude(t, leadSign(t, at, end, g), end, g);
        if (i >= 0 && (is(t, i, end, '+') || is(t, i, end, '-'))) {
            i = magnitude(t, i + 1, end, g);
        }
        if (i < 0) {
            return i;
        }
        return is(t, i, end, 'i') || is(t, i, end, 'j') ? i + 1 : ~i;
    }

    // ── Forms of an accepted text ───────────────────────────────────────

    private static Optional<NumberForm.Sign> signAt(CharSequence t, int at) {
        return switch (t.charAt(at)) {
            case '+' -> PLUS;
            case '-' -> MINUS;
            default -> Optional.empty();
        };
    }

    private static String text(CharSequence t, int from, int to) {
        return t.subSequence(from, to).toString();
    }

    /** The form of {@code [begin, end)}, which {@link #number} has read in full. */
    static NumberForm numberForm(CharSequence t, int begin, int end, NumberGrammar g) {
        Optional<NumberForm.Sign> sign = signAt(t, begin);
        int s = sign.isPresent() ? begin + 1 : begin;
        if (t.charAt(s) == '.' && !isDigit(t.charAt(s + 1), 10)) {
            return new NumberForm.SpecialValueForm(sign, t.charAt(s + 1) == 'n'
                    ? NumberForm.SpecialValueForm.Kind.NAN : NumberForm.SpecialValueForm.Kind.INFINITY);
        }
        int radix = g.radixPrefixes ? radixPrefix(t, s, end) : 0;
        if (radix != 0) {
            NumberForm.BasedIntegerForm.Radix named = switch (radix) {
                case 16 -> NumberForm.BasedIntegerForm.Radix.HEX;
                case 8 -> NumberForm.BasedIntegerForm.Radix.OCTAL;
                default -> NumberForm.BasedIntegerForm.Radix.BINARY;
            };
            return new NumberForm.BasedIntegerForm(sign, named, text(t, s + 2, end));
        }
        int i = t.charAt(s) == '.' ? s : decimalNatural(t, s, end, g);
        Optional<String> integerPart = i > s ? Optional.of(text(t, s, i)) : Optional.empty();
        if (i == end) {
            return new NumberForm.IntegerForm(sign, integerPart.orElseThrow());
        }
        Optional<String> fraction = Optional.empty();
        if (t.charAt(i) == '.') {
            int f = digits(t, i + 1, end, 10, g);
            fraction = Optional.of(text(t, i + 1, f));
            i = f;
        }
        Optional<NumberForm.ExponentPart> exponent = Optional.empty();
        if (i < end) {
            int digits = sign(t, i + 1, end);
            exponent = Optional.of(new NumberForm.ExponentPart(digits > i + 1 ? signAt(t, i + 1) : Optional.empty(),
                    text(t, digits, end)));
        }
        return new NumberForm.FloatForm(sign, integerPart, fraction, exponent);
    }

    /** The form of {@code [begin, end)}, which {@link #rational} has read in full. */
    static RationalForm rationalForm(CharSequence t, int begin, int end, NumberGrammar g) {
        Optional<NumberForm.Sign> sign = signAt(t, begin);
        int s = sign.isPresent() ? begin + 1 : begin;
        int slash = decimalNatural(t, s, end, g);
        return new RationalForm(sign, text(t, s, slash), text(t, slash + 1, end));
    }

    /** The form of {@code [begin, end)}, which {@link #complex} has read in full. */
    static ComplexForm complexForm(CharSequence t, int begin, int end, NumberGrammar g) {
        Optional<NumberForm.Sign> sign = signAt(t, begin);
        int s = sign.isPresent() ? begin + 1 : begin;
        int i = magnitude(t, s, end, g);
        if (i == end - 1) {
            return new ComplexForm(Optional.empty(), Optional.empty(), sign, text(t, s, i));
        }
        return new ComplexForm(sign, Optional.of(text(t, s, i)), signAt(t, i), text(t, i + 1, end - 1));
    }
}
