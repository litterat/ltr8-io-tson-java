package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.number.NumberForm;
import io.ltr8.tson.atom.DataNumbers;
import io.ltr8.number.RationalForm;
import io.ltr8.number.Rational;
import io.ltr8.tson.schema.numeric.RationalType;
import io.ltr8.unicode.units.Quote;
import java.math.BigInteger;
import java.util.Optional;

/**
 * Parses and validates against the kernel's {@code rational_type} constructor (§5.6's {@code
 * rational} atom). Accepts only the {@code rational} grammar form (§7.6) -- {@code "2/3"}, always
 * quoted in practice since {@code /} is outside the unquoted token profile (§5.6), though {@link
 * #read} never sees which form carried it -- an {@link AtomType} is handed a {@code String} -- matching
 * every other atom here (§5.2: "whether quoting is required is a lexical property of the content, not of
 * the atom"). Holds a
 * {@link RationalType} -- the pure constraint values, unchanged by this split -- rather than
 * declaring those fields itself.
 *
 * <p>Has exactly one legitimate host representation ({@link Rational} itself), so unlike {@link
 * IntegerParser}/{@link DecimalParser}/{@link FloatParser} its {@link #boundTo} narrows to nothing --
 * it offers that one type and the text it was written as, which is what a {@code TsonObjectReader}
 * bridge registration binds through.
 *
 * <p><b>{@code TsonObjectReader} cannot bind directly to {@link Rational}</b> -- it's itself a Java record, so
 * {@code ltr8-bind}'s record auto-detection claims it ahead of anything atom/vocabulary-related, and a
 * {@code !rational} value's token content (not a record) fails to satisfy a record target. The supported way to bind
 * {@code !rational} to a Java field, including to {@code Rational}'s own shape if that's genuinely what's wanted, is
 * a {@code DataBridge<Rational, TheirType>} registered via {@code DataBindContext.registerAtom(TheirType.class,
 * bridge)} ({@code ltr8-bind}) -- the natural fit for an application that already has a richer rational type (e.g.
 * Apache Commons Math's {@code BigFraction}), and currently the *only* fit, full stop.
 */
public record RationalParser(RationalType constraints) implements AtomTypeParser<Rational> {

    /** §5.6's built-in annotation name -- {@code !rational}. */
    public static final String TYPENAME = "rational";

    /** {@code rational => !numeric.rational_type {}} -- the unconstrained rational, §5.6's {@code !rational}. */
    public static final RationalParser UNCONSTRAINED = new RationalParser(RationalType.UNCONSTRAINED);

    public RationalParser(Optional<Rational> min, Optional<Rational> exclusiveMin, Optional<Rational> max,
                           Optional<Rational> exclusiveMax, Optional<Rational> multipleOf) {
        this(new RationalType(min, exclusiveMin, max, exclusiveMax, multipleOf));
    }

    @Override
    public Rational read(String text) {
        LengthRefusal.number(text);
        RationalForm form = DataNumbers.GRAMMAR.tryParseRational(text).orElseThrow(() -> new AtomParseException(
                Quote.of(text) + " is not a valid rational -- expected numerator/denominator, e.g. \"2/3\" (§7.6)",
                "a rational form"));

        BigInteger numerator = new BigInteger(form.numerator().replace("_", ""));
        if (form.sign().filter(s -> s == NumberForm.Sign.MINUS).isPresent()) {
            numerator = numerator.negate();
        }
        BigInteger denominator = new BigInteger(form.denominator().replace("_", ""));
        Rational value = new Rational(numerator, denominator);
        validate(value, text);
        return value;
    }

    /** {@link Rational#toString()} already gives exactly {@code numerator/denominator}. */
    @Override
    public String write(Rational value) {
        return value.toString();
    }

    private void validate(Rational value, String text) {
        constraints.min().ifPresent(m -> {
            if (value.compareTo(m) < 0) {
                throw new AtomValidationException(Quote.of(text) + " is less than the minimum " + m, ">= " + m);
            }
        });
        constraints.exclusiveMin().ifPresent(m -> {
            if (value.compareTo(m) <= 0) {
                throw new AtomValidationException(Quote.of(text) + " must be strictly greater than " + m, "> " + m);
            }
        });
        constraints.max().ifPresent(m -> {
            if (value.compareTo(m) > 0) {
                throw new AtomValidationException(Quote.of(text) + " is greater than the maximum " + m, "<= " + m);
            }
        });
        constraints.exclusiveMax().ifPresent(m -> {
            if (value.compareTo(m) >= 0) {
                throw new AtomValidationException(Quote.of(text) + " must be strictly less than " + m, "< " + m);
            }
        });
        constraints.multipleOf().ifPresent(m -> {
            // value / m = (a/b) / (c/d) = (a*d) / (b*c) -- an integer iff (a*d) mod (b*c) == 0
            // (b*c is always positive, both denominators being positive by construction).
            BigInteger lhs = value.numerator().multiply(m.denominator());
            BigInteger rhs = value.denominator().multiply(m.numerator());
            if (rhs.signum() == 0 || lhs.remainder(rhs).signum() != 0) {
                throw new AtomValidationException(Quote.of(text) + " is not a multiple of " + m, "a multiple of " + m);
            }
        });
    }

    /**
     * Its own value, or the text form -- this family's wire form is text, so a component keeping the
     * spelling it validated loses nothing. The value is read first either way: a text target chooses the
     * representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(Rational.class, target);
    }

}
