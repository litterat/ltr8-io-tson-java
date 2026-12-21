package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.number.ComplexForm;
import io.ltr8.number.NumberForm;
import io.ltr8.number.NumberForms;
import io.ltr8.tson.atom.DataNumbers;
import io.ltr8.tson.atom.NumberNarrowing;
import io.ltr8.number.Complex;
import io.ltr8.unicode.units.Quote;
import java.math.BigDecimal;
import java.util.Optional;

/**
 * Parses and validates against the kernel's {@code complex_type} constructor (§5.6's {@code
 * complex} atom), {@code component} fixed at its default ({@code NUMBER}, exact {@link
 * BigDecimal}). {@code complex_type.component} (numeric.tn) selects the type of both parts from a closed
 * vocabulary ({@code INTEGER}/{@code RATIONAL}/{@code FLOAT32}/{@code FLOAT64} are the other members); only the
 * default is modeled, since {@code complex}'s built-in instance (§5.6's {@code !complex}) is always the
 * unconstrained {@code complex_type} instance and never refines {@code component}, and a schema narrowing it to a
 * different component type is separate work. No fields to configure as a result (unlike every other atom type
 * here): {@code complex_type} itself has none besides {@code component}, and {@code complex} has no
 * useful total order to bound (numeric.tn: "{@code @atom.ordering:NONE}"), so this is a stateless singleton
 * with no separate {@code schema.numeric.ComplexType} values class to hold -- there's nothing to split
 * out.
 *
 * <p>Accepts {@code complex}/{@code float}/{@code integer} forms (§7.6, §5.6) -- not {@code
 * based-integer}, not hex-float, not the special values. A bare {@code integer}/{@code float} token
 * (no {@code imag-unit}) is a real-only complex number, imaginary part zero.
 *
 * <p>Has exactly one legitimate host representation ({@link Complex} itself), so like {@link
 * RationalParser} its {@link #boundTo} offers that and the text it was written as -- which is what a
 * {@code TsonObjectReader} {@code DataBridge} registration binds through. As with {@code Rational}, the reader
 * cannot bind directly to {@link Complex}, a record {@code ltr8-bind} claims structurally; a {@code
 * DataBridge<Complex, TheirType>} registered via {@code DataBindContext.registerAtom(TheirType.class, bridge)} is
 * the supported (and currently only) way to bind {@code !complex} to a Java field -- the natural fit for an
 * application that already has a richer complex type (e.g. Apache Commons Math's {@code Complex}).
 */
public record ComplexParser() implements AtomTypeParser<Complex> {

    /** §5.6's built-in annotation name -- {@code !complex}. */
    public static final String TYPENAME = "complex";

    public static final ComplexParser UNCONSTRAINED = new ComplexParser();

    @Override
    public Complex read(String text) {
        LengthRefusal.number(text);
        Optional<ComplexForm> complexForm = DataNumbers.GRAMMAR.tryParseComplex(text);
        if (complexForm.isPresent()) {
            ComplexForm f = complexForm.get();
            BigDecimal real = f.realMagnitude()
                    .map(mag -> applySign(f.realSign(), toBigDecimal(reparseMagnitude(mag), text)))
                    .orElse(BigDecimal.ZERO);
            BigDecimal imaginary = applySign(f.imaginarySign(),
                    toBigDecimal(reparseMagnitude(f.imaginaryMagnitude()), text));
            return new Complex(real, imaginary);
        }

        NumberForm form = DataNumbers.GRAMMAR.tryParse(text)
                .filter(f -> f instanceof NumberForm.IntegerForm || f instanceof NumberForm.FloatForm)
                .orElseThrow(() -> new AtomParseException(Quote.of(text) + " is not a valid complex number -- "
                        + "only complex, integer, and float forms are accepted (§5.6)",
                        "a complex, integer or float form"));
        return new Complex(toBigDecimal(form, text), BigDecimal.ZERO);
    }

    /**
     * {@code [sign] magnitude sign magnitude i} -- the middle sign is always written explicitly
     * (§7.6 requires it on read too), the real part's own leading sign only when negative ({@link
     * BigDecimal#toPlainString()} already supplies it). {@code toPlainString()}, not {@code
     * toString()}, to avoid landing an {@code E}-notation form inside a grammar that permits it but
     * doesn't need it here.
     */
    @Override
    public String write(Complex value) {
        String sign = value.imaginary().signum() < 0 ? "-" : "+";
        return value.real().toPlainString() + sign + value.imaginary().abs().toPlainString() + "i";
    }

    /**
     * {@link ComplexForm}'s magnitude substrings are unsigned integer/float text, re-parsed by the grammar that read
     * them rather than duplicating digit extraction (see {@code ComplexForm}'s Javadoc).
     */
    private static NumberForm reparseMagnitude(String magnitude) {
        return DataNumbers.GRAMMAR.tryParse(magnitude)
                .orElseThrow(() -> new IllegalStateException("magnitude substring failed to re-parse: " + magnitude));
    }

    private static BigDecimal toBigDecimal(NumberForm form, String text) {
        return (form instanceof NumberForm.IntegerForm intForm)
                ? new BigDecimal(NumberForms.toBigInteger(intForm))
                : NumberNarrowing.exact((NumberForm.FloatForm) form);
    }

    private static BigDecimal applySign(Optional<NumberForm.Sign> sign, BigDecimal magnitude) {
        return sign.filter(s -> s == NumberForm.Sign.MINUS).isPresent() ? magnitude.negate() : magnitude;
    }

    /**
     * Its own value, or the text form -- this family's wire form is text, so a component keeping the
     * spelling it validated loses nothing. The value is read first either way: a text target chooses the
     * representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(Complex.class, target);
    }

}
