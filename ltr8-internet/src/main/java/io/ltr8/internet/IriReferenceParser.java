package io.ltr8.internet;

import io.ltr8.internet.IriConstraintException.Constraint;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads a reference under one grammar and judges it against the options: from {@link Iri#uriParser()} or
 * {@link Iri#iriParser()}. Immutable, and safe to share between threads.
 *
 * <p>A reference is judged in the order {@link Constraint} declares: it must have a scheme where
 * {@code allowRelative} is false; its scheme must be one of {@code schemes} where that list is not empty, so a
 * reference with no scheme is outside every list; and it must have no fragment where {@code allowFragment} is false,
 * an empty one included. A scheme is compared without ASCII case, as RFC 3986 §3.1 compares one.
 *
 * <p>Text is any {@link CharSequence}, read as {@link Iri} reads it: a {@code String} is not copied, and any other
 * sequence once. It must not change during a call, and only that {@code String}, which the value holds, outlives the
 * call.
 */
public final class IriReferenceParser {

    /** The parser of every URI-reference: no option set. */
    public static final IriReferenceParser URI_REFERENCE = Iri.uriParser().build();

    /** The parser of every IRI-reference: no option set. */
    public static final IriReferenceParser IRI_REFERENCE = Iri.iriParser().build();

    private final Iri.Grammar grammar;
    private final List<String> schemes;
    private final List<String> foldedSchemes;
    private final boolean allowRelative;
    private final boolean allowFragment;

    private IriReferenceParser(Builder builder) {
        this.grammar = builder.grammar;
        this.schemes = builder.schemes;
        this.foldedSchemes = builder.schemes.stream().map(IriReferenceParser::asciiLowercase).toList();
        this.allowRelative = builder.allowRelative;
        this.allowFragment = builder.allowFragment;
    }

    /**
     * The reference {@code text} is, if the options admit it.
     *
     * @throws IriSyntaxException if the text is not a reference under the grammar
     * @throws IriConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public Iri parse(CharSequence text) {
        Iri value = Iri.parse(text, grammar);
        Constraint broken = judge(value);
        if (broken != null) {
            throw new IriConstraintException(broken, value);
        }
        return value;
    }

    /** The reference {@code text} is, or empty where it is not one or an option refuses it. */
    public Optional<Iri> tryParse(CharSequence text) {
        Optional<Iri> value = Iri.tryParse(text, grammar);
        return value.isEmpty() || judge(value.get()) == null ? value : Optional.empty();
    }

    /** Whether {@link #parse} would return a reference. */
    public boolean isValid(CharSequence text) {
        return tryParse(text).isPresent();
    }

    /** The first option {@code value} breaks, or empty where every one admits it; the grammar is not judged. */
    public Optional<Constraint> violation(Iri value) {
        return Optional.ofNullable(judge(Objects.requireNonNull(value, "value")));
    }

    public Iri.Grammar grammar() {
        return grammar;
    }

    /** The schemes admitted, as given; empty where every scheme is. */
    public List<String> schemes() {
        return schemes;
    }

    public boolean allowRelative() {
        return allowRelative;
    }

    public boolean allowFragment() {
        return allowFragment;
    }

    private Constraint judge(Iri value) {
        if (!allowRelative && value.isRelative()) {
            return Constraint.RELATIVE;
        }
        if (!foldedSchemes.isEmpty() && (value.isRelative() || !admitsScheme(value.scheme().orElseThrow()))) {
            return Constraint.SCHEME;
        }
        return !allowFragment && value.fragment().isPresent() ? Constraint.FRAGMENT : null;
    }

    private boolean admitsScheme(String scheme) {
        for (int i = 0; i < foldedSchemes.size(); i++) {
            if (foldsTo(scheme, foldedSchemes.get(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether {@code text} folds as {@link #asciiLowercase} folds to {@code folded}: {@code equalsIgnoreCase} would
     * also fold beyond ASCII, and admit the scheme {@code s} where {@code ſ} is given.
     */
    private static boolean foldsTo(String text, String folded) {
        if (text.length() != folded.length()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c) != folded.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static String asciiLowercase(String text) {
        StringBuilder folded = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            folded.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return folded.toString();
    }

    /** The options of an {@link IriReferenceParser}, each at its default until given; one given twice is the second. */
    public static final class Builder {

        private final Iri.Grammar grammar;
        private List<String> schemes = List.of();
        private boolean allowRelative = true;
        private boolean allowFragment = true;

        Builder(Iri.Grammar grammar) {
            this.grammar = grammar;
        }

        /** The schemes a reference must have one of; empty, the default, admits every reference. */
        public Builder schemes(Collection<String> schemes) {
            this.schemes = List.copyOf(schemes);
            return this;
        }

        /** Whether a relative reference (RFC 3986 §4.2), one with no scheme, is admitted; true by default. */
        public Builder allowRelative(boolean allow) {
            allowRelative = allow;
            return this;
        }

        /** Whether a reference with a fragment is admitted; true by default. */
        public Builder allowFragment(boolean allow) {
            allowFragment = allow;
            return this;
        }

        /** The parser of these options, which no combination of makes incoherent. */
        public IriReferenceParser build() {
            return new IriReferenceParser(this);
        }
    }
}
